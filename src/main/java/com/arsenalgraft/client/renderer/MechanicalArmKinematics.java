package com.arsenalgraft.client.renderer;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 机械臂运动学 —— <b>关节角度真源</b>(复刻 Create 动力臂)。
 *
 * <p>姿态真源是一组关节角 {@link ArmAngles}(baseYaw / shoulderPitch / elbowBend /
 * wristPitch / gripRoll),而非"3D 目标点 + pole 向量反解"。由前向运动学(FK)从角度
 * 链出 root→elbow→wrist→end 的刚性点链(段长写死 = 配置值,永不拉伸/翻转),再交给
 * {@link MechanicalArmModel} 绘制。</p>
 *
 * <p>四支柱(对照 Create {@code ArmRenderer}/{@code ArmAngleTarget}):</p>
 * <ol>
 *   <li><b>角度真源</b>:{@link ArmAngles} 五个标量角。</li>
 *   <li><b>刚性链</b>:{@link #fk} 在矢状面用 shoulderPitch/elbowBend/wristPitch 链出连杆,
 *       整体绕 +Y 旋转 baseYaw —— 段长恒为 upper/forearm/wristLength。</li>
 *   <li><b>瞄准</b>:{@link #aimAngles} 用 atan2 + 余弦定理把目标点解成角度;与 FK 严格互逆,
 *       可达目标 end 精确命中(fkError≈0)。</li>
 *   <li><b>攻击</b>:{@link #attackAngles} 在瞄准角上叠加"蓄力→打击→跟随→收回"的角度关键帧
 *       (劈 = shoulderPitch / 砍 = baseYaw / 刺 = elbowBend 为主轴),取代旧的 5 点位置偏移。</li>
 * </ol>
 *
 * <p>对外 API({@code solve}/{@code solveIk}/{@code rootState}/{@code targetWorkPoint})
 * 与 {@link ArmSolution} 字段保持不变,故 {@link MechanicalArmLayer}/
 * {@link MechanicalArmModel} 无需改动。</p>
 */
public final class MechanicalArmKinematics {

    private static final float EPSILON = 0.0001f;
    private static final float PI = (float) Math.PI;

    private MechanicalArmKinematics() {}

    // ==================== 对外入口(签名保持不变) ====================

    public static ArmSolution solve(int armIndex, int totalArms, float swingProgress, float ageInTicks) {
        return solve(armIndex, totalArms, swingProgress, ageInTicks, null, 1.0f);
    }

    public static ArmSolution solve(int armIndex, int totalArms, float swingProgress,
                                    float ageInTicks, Vector3f targetLocal) {
        return solve(armIndex, totalArms, swingProgress, ageInTicks, targetLocal, 1.0f);
    }

    public static ArmSolution solve(int armIndex, int totalArms, float swingProgress,
                                    float ageInTicks, float deployProgress) {
        return solve(armIndex, totalArms, swingProgress, ageInTicks, null, deployProgress);
    }

    /** 全参入口:角度真源主流程(idle ↔ active 按 deployProgress 角度插值,再 FK 出解)。 */
    public static ArmSolution solve(int armIndex, int totalArms, float swingProgress,
                                    float ageInTicks, Vector3f targetLocal, float deployProgress) {
        RootState rs = rootState(armIndex, totalArms);
        float progress = Mth.clamp(swingProgress, 0.0f, 1.0f);
        float dp = smoothStep(Mth.clamp(deployProgress, 0.0f, 1.0f));

        ArmAngles active = targetLocal == null
                ? freeSwingAngles(rs, progress)
                : attackAngles(rs, aimAngles(rs.root(), rs.side(), strikeLaneTarget(rs, targetLocal)),
                        attackStyle(rs), progress);
        ArmAngles idle = idleAngles(rs, armIndex, ageInTicks);
        ArmAngles finalAngles = dp >= 0.999f ? active : blendAngles(idle, active, dp);

        FkResult fk = fk(rs.root(), rs.side(), finalAngles);
        float slash = Mth.sin(progress * PI);
        // 角度真源下 end 就是末端实际到达点 → target = end,FK 自洽 fkError = 0。
        return new ArmSolution(new Vector3f(rs.root()), fk.elbow(), fk.wrist(), fk.end(),
                new Vector3f(fk.end()), fk.bladeForward(), fk.gripUp(),
                rs.side() < 0.0f, rs.sideIndex(), rs.side(), slash, 0.0f, true);
    }

    /** 直接对一个世界目标点求解(测试 / 工具用):点 → 角 → FK,target 填传入点、fkError = |end - target|。 */
    public static ArmSolution solveIk(Vector3f root, Vector3f targetPos, float side) {
        ArmAngles aim = aimAngles(root, side, targetPos);
        FkResult fk = fk(root, side, aim);
        float upper = MechanicalArmRenderConfig.upperLength();
        float forearm = MechanicalArmRenderConfig.forearmLength();
        float dist = new Vector3f(targetPos).sub(root).length();
        float maxReach = upper + forearm;
        float minReach = Math.abs(upper - forearm);
        boolean reachable = dist <= maxReach + EPSILON && dist >= minReach - EPSILON;
        float fkError = new Vector3f(fk.end()).sub(targetPos).length();
        return new ArmSolution(new Vector3f(root), fk.elbow(), fk.wrist(), fk.end(),
                new Vector3f(targetPos), fk.bladeForward(), fk.gripUp(),
                side < 0.0f, 0, side, 0.0f, fkError, reachable);
    }

    /*
     * Work space is the readable gameplay/IK space:
     * +X = player right, +Y = up, -Z = forward.
     *
     * Vanilla Humanoid ModelPart space is the authored model space used after
     * LivingEntityRenderer has applied scale(-1, -1, 1):
     * +X = player left, +Y = down, -Z = forward.
     *
     * Evidence in Minecraft/NeoForm 1.21.1 sources:
     * - LivingEntityRenderer.render: poseStack.scale(-1.0F, -1.0F, 1.0F)
     * - HumanoidModel.createMesh: left_arm is x=+5, right_arm is x=-5
     * - ItemInHandLayer.renderArmWithItem: hand-local items extend along -Z
     */
    static ArmSolution toVanillaBodyModelLocal(ArmSolution solution) {
        return new ArmSolution(
                workToVanillaBodyModel(solution.root()),
                workToVanillaBodyModel(solution.elbow()),
                workToVanillaBodyModel(solution.wrist()),
                workToVanillaBodyModel(solution.end()),
                workToVanillaBodyModel(solution.target()),
                workToVanillaBodyModel(solution.bladeForward()),
                workToVanillaBodyModel(solution.gripUp()),
                solution.isLeft(),
                solution.sideIndex(),
                solution.side(),
                solution.slash(),
                solution.fkError(),
                solution.reachable());
    }

    static Vector3f workToVanillaBodyModel(Vector3f value) {
        return new Vector3f(-value.x, -value.y, value.z);
    }

    // ==================== 前向运动学:角度 → 刚性点链 ====================

    /*
     * 渲染线程单线程,FK 链的中间向量复用静态 scratch(P4),消除每帧 ~50+ Vector3f 分配。
     * 各 scratch 生命周期不跨出所在方法;对外输出(FkResult / ArmSolution 各字段)仍每次新建,
     * 防御拷贝语义不变。
     */
    private static final Vector3f FK_UPPER_DIR = new Vector3f();
    private static final Vector3f FK_FORE_DIR = new Vector3f();
    private static final Vector3f FK_END_DIR = new Vector3f();
    private static final Vector3f FK_CHAIN = new Vector3f();
    private static final Vector3f FK_GRIP_HINT = new Vector3f();
    /** freeSwing / strikeLane 的名义目标点(在 aimAngles 读取完之前有效)。 */
    private static final Vector3f AIM_TARGET_SCRATCH = new Vector3f();

    /**
     * 从一组关节角链出 elbow/wrist/end 与末端朝向。矢状面(局部 X=0,-Z 为前)内:
     * 上臂沿 shoulderPitch 方向、前臂绕局部 X 偏 elbowBend、末端再偏 wristPitch;
     * 整体绕 +Y 旋转 baseYaw 后平移到 root。段长恒为配置值。
     */
    private static FkResult fk(Vector3f root, float side, ArmAngles a) {
        float upper = MechanicalArmRenderConfig.upperLength();
        float forearm = MechanicalArmRenderConfig.forearmLength();
        float wristLen = MechanicalArmRenderConfig.wristLength();

        Vector3f upperDir = FK_UPPER_DIR.set(0.0f, Mth.sin(a.shoulderPitch()), -Mth.cos(a.shoulderPitch()));
        Vector3f foreDir = rotateX(upperDir, a.elbowBend(), FK_FORE_DIR);
        Vector3f endDir = rotateX(foreDir, a.wristPitch(), FK_END_DIR);

        // 链点依次累加:elbow0 → wrist0 → end0,每步转 baseYaw + 平移 root 输出新向量。
        Vector3f chain = FK_CHAIN.set(upperDir).mul(upper);
        Vector3f elbow = rotateY(chain, a.baseYaw(), new Vector3f()).add(root);
        chain.add(foreDir.x * forearm, foreDir.y * forearm, foreDir.z * forearm);
        Vector3f wrist = rotateY(chain, a.baseYaw(), new Vector3f()).add(root);
        chain.add(endDir.x * wristLen, endDir.y * wristLen, endDir.z * wristLen);
        Vector3f end = rotateY(chain, a.baseYaw(), new Vector3f()).add(root);

        Vector3f bladeForward = safeNormalize(rotateY(endDir, a.baseYaw(), FK_END_DIR),
                0.0f, 0.0f, -1.0f);
        // 握持"上"方向:臂侧向(经 baseYaw 旋转)绕末端轴正交化,gripRoll 额外滚转。
        Vector3f gripHint = rotateAroundAxis(
                rotateY(FK_GRIP_HINT.set(side, 0.0f, 0.0f), a.baseYaw(), FK_GRIP_HINT),
                bladeForward, a.gripRoll(), FK_GRIP_HINT);
        Vector3f gripUp = orthogonalGripUp(gripHint, bladeForward, side);
        return new FkResult(elbow, wrist, end, bladeForward, gripUp);
    }

    // ==================== 逆解:目标点 → 关节角(与 FK 互逆) ====================

    /**
     * 把世界目标点解成关节角,使 FK 的 end 精确落在 target 上(可达时):
     * baseYaw = atan2(-dx,-dz);余弦定理解 shoulderPitch/elbowBend 把 wrist 放到
     * wristTarget = target - wristLen·dir;wristPitch 把末端方向对齐 dir。
     * 纯 float 展开,零分配(P4)。
     */
    private static ArmAngles aimAngles(Vector3f root, float side, Vector3f target) {
        float upper = MechanicalArmRenderConfig.upperLength();
        float forearm = MechanicalArmRenderConfig.forearmLength();
        float wristLen = MechanicalArmRenderConfig.wristLength();

        // dir = safeNormalize(target - root, fallback = (side*0.2, 0.1, -1))
        float rawX = target.x - root.x;
        float rawY = target.y - root.y;
        float rawZ = target.z - root.z;
        float dirX;
        float dirY;
        float dirZ;
        float rawLenSq = rawX * rawX + rawY * rawY + rawZ * rawZ;
        if (rawLenSq < EPSILON * EPSILON) {
            float fx = side * 0.2f;
            float inv = 1.0f / (float) Math.sqrt(fx * fx + 0.1f * 0.1f + 1.0f);
            dirX = fx * inv;
            dirY = 0.1f * inv;
            dirZ = -inv;
        } else {
            float inv = 1.0f / (float) Math.sqrt(rawLenSq);
            dirX = rawX * inv;
            dirY = rawY * inv;
            dirZ = rawZ * inv;
        }
        // diff = wristTarget - root = (target - root) - dir * wristLen
        float diffX = rawX - dirX * wristLen;
        float diffY = rawY - dirY * wristLen;
        float diffZ = rawZ - dirZ * wristLen;

        float baseYaw = (float) Math.atan2(-diffX, -diffZ);
        float horiz = (float) Math.sqrt(diffX * diffX + diffZ * diffZ);
        float vert = diffY;

        float minReach = Math.abs(upper - forearm) + EPSILON;
        float maxReach = upper + forearm - EPSILON;
        float r = Mth.clamp((float) Math.sqrt(horiz * horiz + vert * vert), minReach, maxReach);
        float alphaOffset = (float) Math.atan2(vert, horiz);

        float cosShoulder = Mth.clamp((upper * upper + r * r - forearm * forearm) / (2.0f * upper * r), -1.0f, 1.0f);
        float shoulderPitch = alphaOffset + (float) Math.acos(cosShoulder);
        float cosInterior = Mth.clamp((upper * upper + forearm * forearm - r * r) / (2.0f * upper * forearm), -1.0f, 1.0f);
        float elbowBend = (float) Math.acos(cosInterior) - PI;   // 负角:前臂朝目标回折(肘在上方)

        // wristPitch:把末端方向(局部)从前臂方向旋到 dir 方向(YZ 平面角,同 rotateX 约定)。
        float upperY = Mth.sin(shoulderPitch);
        float upperZ = -Mth.cos(shoulderPitch);
        float bendCos = Mth.cos(elbowBend);
        float bendSin = Mth.sin(elbowBend);
        float foreY = upperY * bendCos - upperZ * bendSin;
        float foreZ = upperY * bendSin + upperZ * bendCos;
        // dirLocal = rotateY(dir, -baseYaw);YZ 平面角只需 y/z 分量。
        float yawCos = Mth.cos(-baseYaw);
        float yawSin = Mth.sin(-baseYaw);
        float dirLocalZ = -dirX * yawSin + dirZ * yawCos;
        float wristPitch = (float) Math.atan2(dirLocalZ, dirY) - (float) Math.atan2(foreZ, foreY);

        return new ArmAngles(baseYaw, shoulderPitch, elbowBend, wristPitch, 0.0f);
    }

    // ==================== 攻击角度关键帧(劈 / 砍 / 刺) ====================

    /**
     * 在瞄准角 {@code aim} 上叠加挥击扰动。四段节奏:蓄力 0→0.40、打击 →0.50(命中点)、
     * 跟随 →0.72、收回 →1.0。打击段陡峭以制造"骤停"力度感。
     */
    private static ArmAngles attackAngles(RootState rs, ArmAngles aim,
                                          MechanicalArmAttackStyle style, float progress) {
        float dYaw = style.yawOffset(progress, rs.side());
        float dShoulder = style.shoulderOffset(progress);
        float dElbow = style.elbowOffset(progress);
        float dWrist = style.wristOffset(progress);
        float baseYaw = aim.baseYaw() + dYaw;
        float shoulderPitch = aim.shoulderPitch() + dShoulder;
        float elbowBend = aim.elbowBend() + dElbow;
        float wristPitch = aim.wristPitch() + dWrist;
        return new ArmAngles(baseYaw, shoulderPitch, elbowBend, wristPitch,
                aim.gripRoll() + configuredGripRoll(rs)
                        + attackGripRoll(rs, style, progress, baseYaw, shoulderPitch, elbowBend, wristPitch));
    }

    private static float attackGripRoll(RootState rs, MechanicalArmAttackStyle style, float progress,
                                        float baseYaw, float shoulderPitch,
                                        float elbowBend, float wristPitch) {
        if (!style.rollsGrip()) {
            return 0.0f;
        }
        Vector3f bladeForward = bladeForward(baseYaw, shoulderPitch, elbowBend, wristPitch);
        Vector3f preferredJaw = style.preferredJaw(rs.side());
        Vector3f fallbackJaw = style.fallbackJaw(rs.side());
        Vector3f desiredJaw = orthogonalAxis(preferredJaw, bladeForward, fallbackJaw);
        Vector3f desiredGripUp = style.derivesGripUpFromJawAndBlade()
                ? safeNormalize(new Vector3f(desiredJaw).cross(bladeForward),
                        perpendicularFallback(rs.side(), bladeForward))
                : new Vector3f(desiredJaw);
        Vector3f baseGripUp = orthogonalGripUp(rotateY(new Vector3f(rs.side(), 0.0f, 0.0f), baseYaw),
                bladeForward, rs.side());

        float roll = signedAngleAroundAxis(baseGripUp, desiredGripUp, bladeForward);
        if (style.allowOppositeGripAxis()) {
            float opposite = signedAngleAroundAxis(baseGripUp, desiredGripUp.negate(new Vector3f()), bladeForward);
            if (Math.abs(opposite) < Math.abs(roll)) {
                roll = opposite;
            }
        }
        return roll * attackGripWeight(progress);
    }

    private static Vector3f bladeForward(float baseYaw, float shoulderPitch,
                                         float elbowBend, float wristPitch) {
        Vector3f upperDir = new Vector3f(0.0f, Mth.sin(shoulderPitch), -Mth.cos(shoulderPitch));
        Vector3f foreDir = rotateX(upperDir, elbowBend);
        Vector3f endDir = rotateX(foreDir, wristPitch);
        return safeNormalize(rotateY(endDir, baseYaw), new Vector3f(0.0f, 0.0f, -1.0f));
    }

    private static float attackGripWeight(float progress) {
        if (progress < 0.34f) {
            return smoothStep(progress / 0.34f);
        }
        if (progress < 0.74f) {
            return 1.0f;
        }
        return 1.0f - smoothStep((progress - 0.74f) / 0.26f);
    }

    // ==================== 无目标自由挥击 / 待机 / 展开 ====================

    /** 无锁定目标:朝身体前方略上一个名义目标做攻击动作(目标点用 scratch,aimAngles 即取即用)。 */
    private static ArmAngles freeSwingAngles(RootState rs, float progress) {
        Vector3f nominal = AIM_TARGET_SCRATCH.set(rs.root()).add(
                rs.side() * (0.45f + rs.sideIndex() * 0.06f),
                0.15f,
                -MechanicalArmRenderConfig.targetReach() * 0.78f);
        return attackAngles(rs, aimAngles(rs.root(), rs.side(), nominal), attackStyle(rs), progress);
    }

    private static Vector3f strikeLaneTarget(RootState rs, Vector3f target) {
        float lane = rs.sideIndex();
        return AIM_TARGET_SCRATCH.set(target).add(
                rs.side() * (MechanicalArmRenderConfig.strikeSideOffset()
                        + lane * MechanicalArmRenderConfig.strikeSideLane()),
                lane * MechanicalArmRenderConfig.strikeVerticalLane(),
                -lane * MechanicalArmRenderConfig.strikeDepthLane());
    }

    /** 待机(收纳):臂折叠收拢于背侧肩线外侧（低于头顶轮廓）+ 微小机械抖动(随 age 与臂序异相)。 */
    private static ArmAngles idleAngles(RootState rs, int armIndex, float ageInTicks) {
        float lane = rs.sideIndex();
        float tremble = Mth.sin(ageInTicks * 0.05f + armIndex * 1.7f);
        return new ArmAngles(
                configuredYawSpread(rs) + tremble * 0.015f,
                3.05f + lane * 0.04f + tremble * 0.020f,
                -2.88f - lane * 0.03f,
                -0.35f,
                configuredGripRoll(rs));
    }

    /** 角度插值(展开 idle→active);baseYaw 走最短弧避免跨 ±π 抽搐。 */
    private static ArmAngles blendAngles(ArmAngles a, ArmAngles b, float t) {
        return new ArmAngles(
                lerpAngle(a.baseYaw(), b.baseYaw(), t),
                Mth.lerp(t, a.shoulderPitch(), b.shoulderPitch()),
                Mth.lerp(t, a.elbowBend(), b.elbowBend()),
                Mth.lerp(t, a.wristPitch(), b.wristPitch()),
                Mth.lerp(t, a.gripRoll(), b.gripRoll()));
    }

    // ==================== 根点布局 / 攻击风格分配(保持不变) ====================

    public static RootState rootState(int armIndex, int totalArms) {
        if (totalArms <= 1) {
            return new RootState(new Vector3f(
                    MechanicalArmRenderConfig.anchorX() * 0.92f,
                    MechanicalArmRenderConfig.anchorY(),
                    MechanicalArmRenderConfig.anchorZ()), false, 0, 1.0f);
        }
        boolean isLeft = armIndex % 2 == 0;
        int sideIndex = armIndex / 2;
        float side = isLeft ? -1.0f : 1.0f;
        Vector3f root = new Vector3f(
                side * (MechanicalArmRenderConfig.anchorX()
                        + sideIndex * MechanicalArmRenderConfig.sideSpacing()),
                MechanicalArmRenderConfig.anchorY()
                        + sideIndex * MechanicalArmRenderConfig.verticalSpacing(),
                MechanicalArmRenderConfig.anchorZ()
                        + sideIndex * MechanicalArmRenderConfig.depthSpacing()
        );
        return new RootState(root, isLeft, sideIndex, side);
    }

    private static MechanicalArmAttackStyle attackStyle(RootState rs) {
        return MechanicalArmAttackStyle.forRoot(rs);
    }

    private static float configuredYawSpread(RootState rs) {
        float degrees = MechanicalArmRenderConfig.yawSpread()
                + rs.sideIndex() * MechanicalArmRenderConfig.outerYawStep();
        return rs.side() * degrees * PI / 180.0f;
    }

    private static float configuredGripRoll(RootState rs) {
        float degrees = MechanicalArmRenderConfig.roll()
                + rs.sideIndex() * MechanicalArmRenderConfig.outerRollStep();
        return rs.side() * degrees * PI / 180.0f;
    }

    /** 屏幕/身体相对偏移 → 身体局部目标点(保持不变,供 Layer 与测试)。 */
    public static Vector3f targetWorkPoint(float localRight, float localForward,
                                            float verticalFromBody) {
        float side = Mth.clamp(localRight,
                -MechanicalArmRenderConfig.targetSideLimit(),
                MechanicalArmRenderConfig.targetSideLimit());
        float height = Mth.clamp(0.42f + verticalFromBody * 0.35f, 0.06f, 0.74f);
        if (localForward < -0.35f) {
            float rear = Mth.clamp(-localForward - 0.25f, 0.550f,
                    MechanicalArmRenderConfig.targetReach() * 0.740f);
            return new Vector3f(side, height, rear);
        }
        float forward = Mth.clamp(localForward - 0.45f, 0.75f,
                MechanicalArmRenderConfig.targetReach() * 0.94f);
        return new Vector3f(side, height, -forward);
    }

    // ==================== 几何工具 ====================

    /** 绕 +X 轴旋转(在 YZ 平面;atan2(z,y) 随角增大),写入 dest;dest 可与 v 同一实例。 */
    private static Vector3f rotateX(Vector3f v, float angle, Vector3f dest) {
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        float y = v.y * c - v.z * s;
        float z = v.y * s + v.z * c;
        return dest.set(v.x, y, z);
    }

    /** 绕 +X 轴旋转(分配新向量的兼容变体)。 */
    private static Vector3f rotateX(Vector3f v, float angle) {
        return rotateX(v, angle, new Vector3f());
    }

    /** 绕 +Y 轴旋转,写入 dest;dest 可与 v 同一实例。 */
    private static Vector3f rotateY(Vector3f v, float angle, Vector3f dest) {
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        float x = v.x * c + v.z * s;
        float z = -v.x * s + v.z * c;
        return dest.set(x, v.y, z);
    }

    /** 绕 +Y 轴旋转(分配新向量的兼容变体)。 */
    private static Vector3f rotateY(Vector3f v, float angle) {
        return rotateY(v, angle, new Vector3f());
    }

    /** 绕任意单位轴旋转(Rodrigues),用于 gripRoll 滚转;写入 dest,dest 可与 v 同一实例。 */
    private static Vector3f rotateAroundAxis(Vector3f v, Vector3f axis, float angle, Vector3f dest) {
        if (Math.abs(angle) < EPSILON) {
            return dest.set(v);
        }
        float kx = axis.x;
        float ky = axis.y;
        float kz = axis.z;
        float kLenSq = kx * kx + ky * ky + kz * kz;
        if (kLenSq < EPSILON * EPSILON) {
            return dest.set(v);
        }
        float invLen = 1.0f / (float) Math.sqrt(kLenSq);
        kx *= invLen;
        ky *= invLen;
        kz *= invLen;
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        float crossX = ky * v.z - kz * v.y;
        float crossY = kz * v.x - kx * v.z;
        float crossZ = kx * v.y - ky * v.x;
        float m = (kx * v.x + ky * v.y + kz * v.z) * (1.0f - c);
        return dest.set(
                v.x * c + crossX * s + kx * m,
                v.y * c + crossY * s + ky * m,
                v.z * c + crossZ * s + kz * m);
    }

    private static Vector3f safeNormalize(Vector3f v, Vector3f fallback) {
        if (v.lengthSquared() < EPSILON * EPSILON) {
            return fallback.normalize(new Vector3f());
        }
        return v.normalize(new Vector3f());
    }

    /** 退化回退方向以分量给出的变体:非退化路径不为 fallback 分配向量。 */
    private static Vector3f safeNormalize(Vector3f v, float fx, float fy, float fz) {
        if (v.lengthSquared() < EPSILON * EPSILON) {
            return new Vector3f(fx, fy, fz).normalize();
        }
        return v.normalize(new Vector3f());
    }

    private static Vector3f perpendicularFallback(float side, Vector3f dir) {
        Vector3f f = new Vector3f(side, 0.0f, 0.0f);
        f.sub(new Vector3f(dir).mul(f.dot(dir)));
        return safeNormalize(f, new Vector3f(0.0f, 1.0f, 0.0f));
    }

    /** 把 gripUp 提示向量正交化到垂直 bladeForward,保证单位且与刃方向正交。 */
    private static Vector3f orthogonalAxis(Vector3f axis, Vector3f bladeForward, Vector3f fallback) {
        Vector3f adjusted = new Vector3f(axis).sub(new Vector3f(bladeForward).mul(axis.dot(bladeForward)));
        if (adjusted.lengthSquared() < EPSILON * EPSILON) {
            adjusted.set(fallback).sub(new Vector3f(bladeForward).mul(fallback.dot(bladeForward)));
        }
        return safeNormalize(adjusted, perpendicularFallback(1.0f, bladeForward));
    }

    private static float signedAngleAroundAxis(Vector3f from, Vector3f to, Vector3f axis) {
        Vector3f f = safeNormalize(from, new Vector3f(1.0f, 0.0f, 0.0f));
        Vector3f t = safeNormalize(to, new Vector3f(1.0f, 0.0f, 0.0f));
        Vector3f cross = new Vector3f(f).cross(t);
        return (float) Math.atan2(axis.dot(cross), f.dot(t));
    }

    private static Vector3f orthogonalGripUp(Vector3f gripUp, Vector3f bladeForward, float side) {
        Vector3f adjusted = safeNormalize(gripUp, side, 0.0f, 0.0f);
        float dot = adjusted.dot(bladeForward);
        adjusted.sub(bladeForward.x * dot, bladeForward.y * dot, bladeForward.z * dot);
        if (adjusted.lengthSquared() < EPSILON * EPSILON) {
            return perpendicularFallback(side, bladeForward).normalize(new Vector3f());
        }
        return adjusted.normalize(new Vector3f());
    }

    private static float smoothStep(float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        return clamped * clamped * (3.0f - 2.0f * clamped);
    }

    /** 角度最短弧插值(处理 ±π 环绕)。 */
    private static float lerpAngle(float a, float b, float t) {
        float d = b - a;
        while (d > PI) {
            d -= 2.0f * PI;
        }
        while (d < -PI) {
            d += 2.0f * PI;
        }
        return a + d * Mth.clamp(t, 0.0f, 1.0f);
    }

    // ==================== 数据记录 ====================

    public record RootState(Vector3f root, boolean isLeft, int sideIndex, float side) {}

    /** 关节角姿态(弧度):基座偏航、肩俯仰、肘弯曲、腕俯仰、握持滚转。 */
    private record ArmAngles(float baseYaw, float shoulderPitch, float elbowBend,
                             float wristPitch, float gripRoll) {}

    /** FK 输出的刚性点链与末端朝向。 */
    private record FkResult(Vector3f elbow, Vector3f wrist, Vector3f end,
                            Vector3f bladeForward, Vector3f gripUp) {}

    public record ArmSolution(Vector3f root, Vector3f elbow, Vector3f wrist, Vector3f end,
                              Vector3f target, Vector3f bladeForward,
                              Vector3f gripUp, boolean isLeft, int sideIndex, float side,
                              float slash, float fkError, boolean reachable) {}
}
