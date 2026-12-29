package com.arsenalgraft.client.renderer;

import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.combat.ArrowGrip;
import com.arsenalgraft.client.ArrowGripClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 机械臂玩家渲染层 —— 纯编排。
 *
 * <p>职责:采集 combat 侧状态(武器/挥击/展开进度)、区分第一/第三人称、逐臂调用
 * {@link MechanicalArmKinematics} 求解姿态、施加躯干基准变换,然后把绘制委托给
 * {@link MechanicalArmModel}。手臂"长什么样"完全由 Model 负责;姿态唯一真源是
 * Kinematics 的 {@code ArmSolution}。</p>
 */
@OnlyIn(Dist.CLIENT)
public class MechanicalArmLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    /** 按玩家缓存的武器渲染列表(P3):键随源列表实例失效,底层缓存 ≤10 tick 刷新一次。 */
    private static final Map<Integer, CachedWeaponList> WEAPON_LISTS = new ConcurrentHashMap<>();
    private final boolean firstPersonWorldLayer;

    public MechanicalArmLayer(PlayerRenderer renderer) {
        this(renderer, false);
    }

    MechanicalArmLayer(PlayerRenderer renderer, boolean firstPersonWorldLayer) {
        super(renderer);
        this.firstPersonWorldLayer = firstPersonWorldLayer;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {

        if (player.isInvisible()) {
            return;
        }

        // 第一人称由世界阶段单独绘制；身体显示模组再次渲染本地玩家时不重复叠臂。
        Minecraft mc = Minecraft.getInstance();
        if (!firstPersonWorldLayer && mc.player == player && mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        List<MechanicalArmWeaponCache.RenderArmSlot> renderArms = cachedRenderArms(player);
        // 调试模式始终用样本武器(剑/斧/镐/方块/三叉戟),不受玩家实际装备影响,便于一图验全部持械姿态。
        if (MechanicalArmDebug.enabled()) {
            renderArms = MechanicalArmDebug.previewWeapons().stream()
                    .map(stack -> new MechanicalArmWeaponCache.RenderArmSlot(stack,
                            ArrowGrip.ARM, "debug", 0, com.arsenalgraft.api.GripType.WEAPON_ACTIVE, stack.isEmpty()))
                    .toList();
        }

        // 第一人称世界层仅渲染持械机械臂（空臂由 FirstPersonGraftSleeveRenderer 在第一人称手臂直接展现，避免半透明机械臂横穿准星遮挡视野）。
        if (firstPersonWorldLayer && !MechanicalArmDebug.enabled()) {
            renderArms = renderArms.stream().filter(arm -> !arm.empty()).toList();
        }

        if (renderArms.isEmpty()) {
            MechanicalArmAnimationManager.clearAnimation(player.getId());
            return;
        }

        MechanicalArmAnimationManager.SwingAnimationState animState =
                MechanicalArmAnimationManager.getAnimationState(player.getId());
        float deployProgress = MechanicalArmDebug.deployProgress(
                MechanicalArmAnimationManager.getDeployProgressSmooth(player.getId(), partialTicks));

        // 两种视角共享身体姿态、完整根点阵列和运动惯性。
        float inertiaPitch = MechanicalArmInertia.pitch(player.getId(), partialTicks);
        float inertiaYaw = MechanicalArmInertia.yaw(player.getId(), partialTicks);

        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        MechanicalArmModel.renderBodyHarness(poseStack, buffer, packedLight, renderArms.size());
        poseStack.popPose();

        // 按当前武器缓存渲染全部机械臂,动画状态只提供进度与目标。
        boolean gripPose = ArrowGripClient.isReaching(player) || ArrowGripClient.isHoldingArrow(player);
        float recoil = ArrowGripClient.throwRecoilProgress(player, partialTicks);
        Vector3f gripTarget = gripPose || recoil > 0.0F
                ? worldTargetToBodyLocal(player, ArrowGrip.palm(player)) : null;
        boolean usedGripArm = false;
        for (int i = 0; i < renderArms.size(); i++) {
            MechanicalArmWeaponCache.RenderArmSlot arm = renderArms.get(i);
            ItemStack weapon = arm.weapon();

            float swingProgress = MechanicalArmDebug.swingProgress(0.0f);
            float armDeploy = deployProgress;
            Vector3f targetLocal = null;
            if (animState != null && !animState.getEntries().isEmpty()) {
                List<MechanicalArmAnimationManager.SwingEntry> entries = animState.getEntries();
                float offset = animState.getWeaponSwingOffset(i, renderArms.size());
                swingProgress = MechanicalArmDebug.swingProgress(
                        Mth.clamp(animState.getInterpolatedProgress(partialTicks) + offset, 0.0f, 1.0f));
                // 动画条目少于武器时复用最近目标。
                int entryIdx = Math.min(i, entries.size() - 1);
                targetLocal = resolveTargetLocal(player, entries.get(entryIdx));
            }
            if (!usedGripArm && (gripPose || recoil > 0.0F) && weapon.isEmpty()) {
                usedGripArm = true;
                targetLocal = gripTarget;
                armDeploy = Math.max(armDeploy, gripPose ? 1.0F : recoil);
                if (recoil > 0.0F) {
                    swingProgress = Math.max(swingProgress, recoil * 0.65F);
                }
            }

            poseStack.pushPose();
            renderMechanicalArm(poseStack, buffer, packedLight, i, renderArms.size(),
                    swingProgress, weapon, ageInTicks, targetLocal, armDeploy,
                    inertiaPitch, inertiaYaw);
            poseStack.popPose();
        }
    }

    private void renderMechanicalArm(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                     int armIndex, int totalArms,
                                     float swingProgress, ItemStack weapon, float ageInTicks,
                                     Vector3f targetLocal, float deployProgress,
                                     float inertiaPitch, float inertiaYaw) {
        MechanicalArmKinematics.ArmSolution solution =
                MechanicalArmKinematics.solve(armIndex, totalArms, swingProgress, ageInTicks,
                        targetLocal, deployProgress);
        MechanicalArmKinematics.ArmSolution vanillaSolution =
                MechanicalArmKinematics.toVanillaBodyModelLocal(solution);

        getParentModel().body.translateAndRotate(poseStack);
        // 运动惯性:绕该臂 root 叠加旋转,根部贴身体不动、臂身被甩后阻尼回稳。
        if (inertiaPitch != 0.0f || inertiaYaw != 0.0f) {
            Vector3f r = vanillaSolution.root();
            poseStack.translate(r.x(), r.y(), r.z());
            poseStack.mulPose(Axis.XP.rotation(inertiaPitch));
            poseStack.mulPose(Axis.YP.rotation(inertiaYaw));
            poseStack.translate(-r.x(), -r.y(), -r.z());
        }
        MechanicalArmDebug.renderBodyAxes(poseStack, buffer);
        MechanicalArmModel.render(poseStack, buffer, packedLight,
                vanillaSolution, weapon,
                0.55f * MechanicalArmRenderConfig.armScale());
    }

    private static Vector3f resolveTargetLocal(AbstractClientPlayer player,
                                               MechanicalArmAnimationManager.SwingEntry entry) {
        Vec3 target = entry.targetPosition();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && entry.targetId() >= 0) {
            Entity entity = mc.level.getEntity(entry.targetId());
            if (entity != null) {
                target = entityTargetPoint(entity);
            }
        }
        if (target.lengthSqr() < 0.000001) {
            return null;
        }
        return worldTargetToBodyLocal(player, target);
    }

    private static Vec3 entityTargetPoint(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return new Vec3(
                    living.getX(),
                    living.getBoundingBox().minY + living.getBbHeight() * 0.55,
                    living.getZ()
            );
        }
        return entity.getBoundingBox().getCenter();
    }

    private static Vector3f worldTargetToBodyLocal(Player player, Vec3 target) {
        Vec3 delta = target.subtract(player.position());
        double yaw = Math.toRadians(player.getYRot());
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        double rightX = -forwardZ;
        double rightZ = forwardX;
        double localRight = delta.x * rightX + delta.z * rightZ;
        double localForward = delta.x * forwardX + delta.z * forwardZ;
        double vertical = target.y - (player.getY() + 1.0);
        return MechanicalArmKinematics.targetWorkPoint((float) localRight, (float) localForward, (float) vertical);
    }

    /**
     * 取按玩家缓存的武器渲染列表:直接映射 {@link MechanicalArmWeaponCache} 返回的
     * 不可变 {@code List<WeaponSlotInfo>};仅当底层缓存刷新(源列表实例变化,≤ 每 10 tick)
     * 才重建一次映射,消除逐帧 stream/ArrayList 分配(P3)。返回列表不可变。
     */
    public static List<ItemStack> cachedWeaponList(Player player) {
        List<MechanicalArmWeaponCache.WeaponSlotInfo> source = MechanicalArmWeaponCache.getWeapons(player);
        if (source.isEmpty()) {
            WEAPON_LISTS.remove(player.getId());
            return List.of();
        }
        CachedWeaponList entry = WEAPON_LISTS.get(player.getId());
        if (entry == null || entry.source() != source) {
            List<ItemStack> mapped = new ArrayList<>(source.size());
            for (MechanicalArmWeaponCache.WeaponSlotInfo info : source) {
                mapped.add(info.weapon());
            }
            entry = new CachedWeaponList(source, List.copyOf(mapped));
            WEAPON_LISTS.put(player.getId(), entry);
        }
        return entry.weapons();
    }

    public static List<MechanicalArmWeaponCache.RenderArmSlot> cachedRenderArms(Player player) {
        return MechanicalArmWeaponCache.getRenderArms(player);
    }

    /** 每 client tick 只保留在场玩家的映射,防 entity-id 表膨胀。 */
    public static void retainWeaponLists(Collection<Integer> playerIds) {
        WEAPON_LISTS.keySet().retainAll(playerIds);
    }

    /** 断线/换世界时清空(配合 ClientEventHandler.invalidateLocalCaches)。 */
    public static void clearWeaponListCache() {
        WEAPON_LISTS.clear();
    }

    private record CachedWeaponList(List<MechanicalArmWeaponCache.WeaponSlotInfo> source,
                                    List<ItemStack> weapons) {
    }
}
