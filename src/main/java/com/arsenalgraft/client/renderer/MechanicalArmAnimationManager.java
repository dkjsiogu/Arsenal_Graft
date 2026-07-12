package com.arsenalgraft.client.renderer;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class MechanicalArmAnimationManager {

    // 视觉挥击时长,仅驱动动画,不参与伤害结算。
    public static final int ANIMATION_DURATION_TICKS = 14;
    public static final int STOW_DELAY_TICKS = 10;

    private static final Map<Integer, SwingAnimationState> activeAnimations = new ConcurrentHashMap<>();
    private static final Map<Integer, DeployState> deployStates = new ConcurrentHashMap<>();

    private static final float DEPLOY_STEP = 0.34f;
    private static final float RETRACT_STEP = 0.16f;
    private static final float FIRST_ATTACK_DEPLOY = 0.28f;

    private static volatile long currentGameTick = 0;

    public static void updateTick(long gameTick) {
        currentGameTick = gameTick;
    }

    public static void playSwingAnimation(int playerId, int targetId, Vec3 targetPosition, List<ItemStack> weapons) {
        List<SwingEntry> mergedEntries = new ArrayList<>();
        SwingAnimationState current = activeAnimations.get(playerId);
        if (current != null && !current.isExpired(currentGameTick) && current.startTick == currentGameTick) {
            mergedEntries.addAll(current.entries);
        }
        for (ItemStack weapon : weapons) {
            mergedEntries.add(new SwingEntry(weapon, targetId, targetPosition));
        }

        SwingAnimationState state = new SwingAnimationState(
                targetId,
                List.copyOf(mergedEntries),
                currentGameTick,
                ANIMATION_DURATION_TICKS
        );
        activeAnimations.put(playerId, state);

        DeployState deployState = deployStates.computeIfAbsent(playerId, id -> new DeployState());
        deployState.lastAttackTick = currentGameTick;
        deployState.deployProgress = Math.max(deployState.deployProgress, FIRST_ATTACK_DEPLOY);
        if (deployState.deployLerp != null) {
            deployState.deployLerp.setTarget(deployState.deployProgress);
        }
    }

    public static void playSwingAnimation(int playerId, int targetId, List<ItemStack> weapons) {
        playSwingAnimation(playerId, targetId, Vec3.ZERO, weapons);
    }

    public static SwingAnimationState getAnimationState(int playerId) {
        SwingAnimationState state = activeAnimations.get(playerId);
        if (state == null) {
            return null;
        }
        if (state.isExpired(currentGameTick)) {
            activeAnimations.remove(playerId);
            return null;
        }
        return state;
    }

    public static void clearAnimation(int playerId) {
        activeAnimations.remove(playerId);
        deployStates.remove(playerId);
    }

    /** 断线/换世界时清空两张 entity-id 键控表,避免跨会话残留旧动画与部署状态。 */
    public static void clearAll() {
        activeAnimations.clear();
        deployStates.clear();
    }

    public static void tick() {
        activeAnimations.entrySet().removeIf(entry -> entry.getValue().isExpired(currentGameTick));
        deployStates.entrySet().removeIf(entry -> {
            DeployState state = entry.getValue();
            boolean active = isPlayerActive(entry.getKey(), state);
            float target = active ? 1.0f : 0.0f;
            float step = active ? DEPLOY_STEP : RETRACT_STEP;
            state.deployProgress = approach(state.deployProgress, target, step);

            // 推进部署平滑器
            if (state.deployLerp != null) {
                state.deployLerp.setTarget(state.deployProgress);
                state.deployLerp.tick();
            }

            return !active && state.deployProgress <= 0.0001f
                    && currentGameTick - state.lastAttackTick > STOW_DELAY_TICKS + 200L;
        });
    }

    private static boolean isPlayerActive(int playerId, DeployState state) {
        SwingAnimationState animation = activeAnimations.get(playerId);
        if (animation != null && !animation.isExpired(currentGameTick)) {
            return true;
        }
        return currentGameTick - state.lastAttackTick <= STOW_DELAY_TICKS;
    }

    private static float approach(float value, float target, float step) {
        if (value < target) {
            return Math.min(target, value + step);
        }
        return Math.max(target, value - step);
    }

    public static class SwingAnimationState {
        private final int targetId;
        private final List<SwingEntry> entries;
        private final long startTick;
        private final int durationTicks;

        public SwingAnimationState(int targetId, List<SwingEntry> entries, long startTick, int durationTicks) {
            this.targetId = targetId;
            this.entries = entries;
            this.startTick = startTick;
            this.durationTicks = durationTicks;
        }

        public int getTargetId() {
            return targetId;
        }

        public List<ItemStack> getWeapons() {
            return entries.stream().map(SwingEntry::weapon).toList();
        }

        public List<SwingEntry> getEntries() {
            return entries;
        }

        public float getProgress(long currentTick) {
            long elapsed = currentTick - startTick;
            return Math.min(1.0f, (float) elapsed / durationTicks);
        }

        /**
         * 带 partialTick 的逐帧插值进度。
         */
        public float getInterpolatedProgress(float partialTick) {
            float elapsed = (currentGameTick - startTick) + partialTick;
            return Math.min(1.0f, Math.max(0.0f, elapsed / durationTicks));
        }

        public boolean isExpired(long currentTick) {
            return currentTick - startTick > durationTicks;
        }

        public float getWeaponSwingOffset(int weaponIndex, int totalWeapons) {
            if (totalWeapons <= 1) {
                return 0.0f;
            }
            return (float) weaponIndex / totalWeapons * 0.3f;
        }
    }

    public record SwingEntry(ItemStack weapon, int targetId, Vec3 targetPosition) {
    }

    /** 取帧间平滑的部署进度。 */
    public static float getDeployProgressSmooth(int playerId, float partialTick) {
        DeployState ds = deployStates.get(playerId);
        if (ds == null) {
            return 0.0f;
        }
        if (ds.deployLerp == null) {
            ds.deployLerp = new LerpedAngle(LerpedAngle.CHASE_RATE_ATTACK);
            ds.deployLerp.reset(ds.deployProgress);
        }
        return ds.deployLerp.getValue(partialTick);
    }

    private static class DeployState {
        private long lastAttackTick = Long.MIN_VALUE / 4L;
        private float deployProgress = 0.0f;
        private LerpedAngle deployLerp;
    }
}
