package com.arsenalgraft.client.renderer;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 机械臂运动惯性 —— 让机械臂随玩家运动被"甩"、再阻尼回稳,赋予一丝灵性。
 *
 * <p>模型 = 二阶阻尼弹簧,但<b>目标非 0</b>而是速度依赖偏移(PID 调稳手感):
 * 匀速前跑 → 臂持续后仰(像空气阻力);起步/急停/转身的<b>加速度</b>叠加冲量,
 * 弹簧朝速度依赖目标回拉,略欠阻尼 → 过冲后自然回摆。</p>
 *
 * <p>两轴:</p>
 * <ul>
 *   <li>{@code pitch} 绕臂根 X 轴 —— 前后冲刺(前冲→臂后仰)与跳跃/坠落。</li>
 *   <li>{@code yaw} 绕臂根 Y 轴 —— 左右平移与转身角速度(转身→臂滞后侧甩)。</li>
 * </ul>
 *
 * <p>纯客户端视觉,不改运动学真源({@link MechanicalArmKinematics});由
 * {@link MechanicalArmLayer} 在第一/第三人称渲染时绕各臂 root 叠加旋转。
 * 状态按 tick 积分(20Hz),渲染帧用 partialTick 在 prev↔current 间插值。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class MechanicalArmInertia {

    // —— 弹簧参数(可见但克制;手感最终进游戏微调)——
    /** 回中刚度:越大回正越快、整体越"硬"。 */
    private static final float STIFFNESS = 0.12f;
    /** 速度阻尼保留率:<1 衰减角速度;略欠临界阻尼以保留可见回弹。 */
    private static final float DAMPING = 0.80f;
    /** 匀速 → 持续偏移系数(速度→目标角;sprint≈0.28b/tick → 目标≈13°)。 */
    private static final float VELOCITY_TILT = 0.80f;
    /** 平移加速度 → 角冲量系数(起步/急停的动态甩动)。 */
    private static final float MOVE_DRIVE = 3.5f;
    /** 竖直加速度(跳/落)→ pitch 冲量系数。 */
    private static final float VERTICAL_DRIVE = 2.0f;
    /** 转身角速度(度/tick)→ yaw 冲量系数。 */
    private static final float TURN_DRIVE = 0.015f;
    /** 偏移角上限(弧度),约 ±26°。 */
    private static final float MAX_OFFSET = 0.45f;
    /** 角速度上限,避免瞬时大冲量炸开。 */
    private static final float MAX_VEL = 0.35f;

    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    private MechanicalArmInertia() {}

    private static final class State {
        float pitch, pitchVel, prevPitch;
        float yaw, yawVel, prevYaw;
        double lastX, lastY, lastZ;
        float lastVForward, lastVRight, lastVUp;
        float lastYRot;
        boolean init;
    }

    /**
     * 每 client tick 调用一次:采样该玩家本 tick 运动,推进弹簧一步。
     */
    public static void tick(AbstractClientPlayer player) {
        State s = STATES.computeIfAbsent(player.getId(), id -> new State());

        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        float yRot = player.getYRot();

        if (!s.init) {
            s.lastX = x;
            s.lastY = y;
            s.lastZ = z;
            s.lastYRot = yRot;
            s.init = true;
            return;
        }

        // 本 tick 世界位移即速度(block/tick)。
        double vWorldX = x - s.lastX;
        double vWorldY = y - s.lastY;
        double vWorldZ = z - s.lastZ;
        s.lastX = x;
        s.lastY = y;
        s.lastZ = z;

        // 投影到玩家朝向局部:forward(+前)/right(+右)。
        double yawRad = Math.toRadians(yRot);
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        float vForward = (float) (vWorldX * fx + vWorldZ * fz);
        float vRight = (float) (vWorldX * (-fz) + vWorldZ * fx);
        float vUp = (float) vWorldY;

        // 加速度 = 本 tick 速度 - 上 tick 速度。
        float aForward = vForward - s.lastVForward;
        float aRight = vRight - s.lastVRight;
        float aUp = vUp - s.lastVUp;
        s.lastVForward = vForward;
        s.lastVRight = vRight;
        s.lastVUp = vUp;

        // 转身角速度(最短弧,度/tick)。
        float dYaw = Mth.degreesDifference(s.lastYRot, yRot);
        s.lastYRot = yRot;

        // 速度依赖目标:匀速跑→臂持续后仰(PID 调稳,非仅加速度瞬间)。
        float targetPitch = vForward * VELOCITY_TILT;
        float targetYaw = -vRight * VELOCITY_TILT;

        // 加速度冲量:起步/急停/转身 → 在速度目标上叠加动态甩动。
        s.pitchVel += aForward * MOVE_DRIVE + aUp * VERTICAL_DRIVE;
        s.yawVel += (-aRight) * MOVE_DRIVE + (-dYaw) * TURN_DRIVE;

        // 二阶弹簧:朝速度依赖目标回拉 + 阻尼。
        s.prevPitch = s.pitch;
        s.prevYaw = s.yaw;
        s.pitchVel += (targetPitch - s.pitch) * STIFFNESS;
        s.yawVel += (targetYaw - s.yaw) * STIFFNESS;
        s.pitchVel = Mth.clamp(s.pitchVel * DAMPING, -MAX_VEL, MAX_VEL);
        s.yawVel = Mth.clamp(s.yawVel * DAMPING, -MAX_VEL, MAX_VEL);
        s.pitch = Mth.clamp(s.pitch + s.pitchVel, -MAX_OFFSET, MAX_OFFSET);
        s.yaw = Mth.clamp(s.yaw + s.yawVel, -MAX_OFFSET, MAX_OFFSET);
    }

    /** 帧间插值的 pitch 偏移(弧度)。 */
    public static float pitch(int playerId, float partialTick) {
        State s = STATES.get(playerId);
        return s == null ? 0.0f : Mth.lerp(partialTick, s.prevPitch, s.pitch);
    }

    /** 帧间插值的 yaw 偏移(弧度)。 */
    public static float yaw(int playerId, float partialTick) {
        State s = STATES.get(playerId);
        return s == null ? 0.0f : Mth.lerp(partialTick, s.prevYaw, s.yaw);
    }

    public static void retainOnly(Collection<Integer> playerIds) {
        STATES.keySet().retainAll(playerIds);
    }

    /** 断线/换世界时清空全部 entity-id 键控状态,避免跨会话残留。 */
    public static void clearAll() {
        STATES.clear();
    }
}
