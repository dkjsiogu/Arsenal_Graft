package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 通用方块实机多视角棚拍（支持 JSON 体素模型与 Blender neoforge:obj 模型）：
 *
 * <p>通过 `-Darsenalgraft.blockStudioShot=true` 启用，`-Darsenalgraft.blockStudioBlocks=...`
 * 指定逗号分隔的方块 ID（默认同时拍摄临床手术台与裂隙宿主部署点）。每个目标在空中无遮挡中性灰棚台面
 * 自动拍摄 5 张真机图：白昼 3/4 主视角、白昼 3/4 背面、白昼正立面、白昼俯视、午夜 3/4 自发光验证。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class BlockStudioShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.blockStudioShot");
    private static final String PREFIX = "blockStudioShot";
    private static final String TAG = System.getProperty("arsenalgraft.blockStudioTag", "studio");
    private static final List<ResourceLocation> TARGETS = parseTargets(System.getProperty(
            "arsenalgraft.blockStudioBlocks",
            "arsenalgraft:clinical_surgical_table,arsenalgraft:rift_host_deployment_node"));

    private static final BlockPos STAGE_POS = new BlockPos(8, 128, 8);
    private static final List<ShotSpec> SHOTS = List.of(
            new ShotSpec("hero_day", 6000L, 1.38, 1.02, -1.38, 0.36),
            new ShotSpec("rear_day", 6000L, -1.38, 1.02, 1.38, 0.36),
            new ShotSpec("front_day", 6000L, 0.0, 0.44, -1.78, 0.36),
            new ShotSpec("top_day", 6000L, 0.0, 2.08, -0.32, 0.36),
            new ShotSpec("hero_night", 18000L, 1.38, 1.02, -1.38, 0.36)
    );

    private static int ticks;
    private static int targetIndex;
    private static int shotIndex;
    private static int state; // 0=init, 1=placeTarget, 2=positionCam, 3=waitLight, 4=grabShot
    private static int nextTick;
    private static int lightWaits;
    private static boolean worldRequested;
    private static boolean done;
    private static CompletableFuture<String> pending;
    private static volatile Vec3 lookTarget;

    private BlockStudioShot() {
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks > 12000) {
            fail(mc, "方块棚拍超时 state=" + state + " target=" + targetIndex + " shot=" + shotIndex);
            return;
        }
        if (mc.player == null || mc.level == null) {
            if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
            if (!worldRequested && mc.screen instanceof TitleScreen) {
                worldRequested = true;
                AutoShotSupport.createFreshWorld(mc, "block-visual-studio");
            }
            return;
        }
        if (lookTarget != null) {
            aim(mc, lookTarget);
        }
        if (pending != null) {
            if (!pending.isDone()) return;
            String err = pending.join();
            pending = null;
            if (err != null) {
                fail(mc, err);
                return;
            }
            state++;
            nextTick = ticks + (state == 3 ? 10 : 6);
        }
        if (ticks < nextTick || mc.getOverlay() != null) return;

        switch (state) {
            case 0 -> {
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.renderDistance().set(8);
                mc.options.simulationDistance().set(5);
                mc.options.cloudStatus().set(CloudStatus.OFF);
                mc.options.fov().set(48);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.broadcastOptions();
                AutoShotSupport.configureGuiScale(mc);
                pending = AutoShotSupport.runOnServer(mc, BlockStudioShot::buildStudioStage);
            }
            case 1 -> {
                ResourceLocation id = TARGETS.get(targetIndex);
                shotIndex = 0;
                lightWaits = 0;
                pending = AutoShotSupport.runOnServer(mc, player -> placeTarget(player, id));
            }
            case 2 -> {
                ShotSpec spec = SHOTS.get(shotIndex);
                pending = AutoShotSupport.runOnServer(mc, player -> moveCamera(player, spec));
            }
            case 3 -> {
                ResourceLocation id = TARGETS.get(targetIndex);
                ShotSpec spec = SHOTS.get(shotIndex);
                BlockState clientState = mc.level.getBlockState(STAGE_POS);
                boolean synced = BuiltInRegistries.BLOCK.getKey(clientState.getBlock()).equals(id);
                boolean timeSynced = Math.floorMod(mc.level.getDayTime(), 24000L) == spec.dayTime;
                if (!synced || !timeSynced || !mc.level.isLightUpdateQueueEmpty()) {
                    if (++lightWaits > 80) {
                        fail(mc, "目标方块或昼夜时间未同步 target=" + id + " synced=" + synced + " timeSynced=" + timeSynced);
                        return;
                    }
                    nextTick = ticks + 4;
                    return;
                }
                lightWaits = 0;
                state = 4;
                nextTick = ticks + 6;
            }
            case 4 -> {
                ResourceLocation id = TARGETS.get(targetIndex);
                ShotSpec spec = SHOTS.get(shotIndex);
                mc.gui.getChat().clearMessages(false);
                String shotName = "block_" + TAG + "_" + id.getPath() + "_" + spec.name;
                AutoShotSupport.grab(mc, PREFIX, shotName);

                shotIndex++;
                if (shotIndex < SHOTS.size()) {
                    state = 2;
                    nextTick = ticks + 4;
                } else {
                    BlockState stateAtStage = mc.level.getBlockState(STAGE_POS);
                    BakedModel baked = mc.getBlockRenderer().getBlockModel(stateAtStage);
                    boolean validModel = baked != null && baked != mc.getModelManager().getMissingModel();
                    AutoShotSupport.check(PREFIX, "model_loaded_" + id.getPath(), validModel,
                            id + " 5视角实机棚拍完成，bakedModel="
                                    + (baked == null ? "null" : baked.getClass().getSimpleName()));
                    targetIndex++;
                    if (targetIndex < TARGETS.size()) {
                        state = 1;
                        nextTick = ticks + 6;
                    } else {
                        AutoShotSupport.complete(mc, PREFIX,
                                "通用方块棚拍完成 tag=" + TAG + " targets=" + TARGETS.size());
                        done = true;
                        mc.stop();
                    }
                }
            }
            default -> fail(mc, "未知棚拍状态 " + state);
        }
    }

    /** 在高空铺设无遮挡中性灰棚台面，彻底避开地形与草木干扰。 */
    private static String buildStudioStage(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.setWeatherParameters(100000, 0, false, false);
        level.setDayTime(6000L);
        player.setGameMode(GameType.SPECTATOR);

        int cx = STAGE_POS.getX();
        int cy = STAGE_POS.getY();
        int cz = STAGE_POS.getZ();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                boolean border = Math.abs(dx) == 6 || Math.abs(dz) == 6;
                BlockState floor = border
                        ? Blocks.DEEPSLATE_TILES.defaultBlockState()
                        : Blocks.GRAY_CONCRETE.defaultBlockState();
                level.setBlock(new BlockPos(cx + dx, cy - 1, cz + dz), floor, Block.UPDATE_CLIENTS);
                for (int dy = 0; dy <= 5; dy++) {
                    level.setBlock(new BlockPos(cx + dx, cy + dy, cz + dz),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        player.teleportTo(level, cx + 1.5, cy + 2.0, cz - 1.5, 45.0F, 30.0F);
        return null;
    }

    private static String placeTarget(ServerPlayer player, ResourceLocation id) {
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            return "注册表中找不到方块 " + id;
        }
        Block block = BuiltInRegistries.BLOCK.get(id);
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000L);
        level.setBlockAndUpdate(STAGE_POS, block.defaultBlockState());
        return null;
    }

    private static String moveCamera(ServerPlayer player, ShotSpec spec) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(spec.dayTime);
        double cx = STAGE_POS.getX() + 0.5;
        double cy = STAGE_POS.getY();
        double cz = STAGE_POS.getZ() + 0.5;
        double camX = cx + spec.dx;
        double camY = cy + spec.dy;
        double camZ = cz + spec.dz;
        Vec3 target = new Vec3(cx, cy + spec.targetY, cz);
        lookTarget = target;
        double vx = target.x - camX;
        double vy = target.y - camY;
        double vz = target.z - camZ;
        float yaw = (float) (Math.toDegrees(Math.atan2(vz, vx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(vy, Math.hypot(vx, vz)));
        // Spectator 视角眼睛位于脚底 +1.62 处，这里把实体位置往下扣掉眼高使镜头精确落在 (camX, camY, camZ)。
        player.teleportTo(level, camX, camY - player.getEyeHeight(), camZ, yaw, pitch);
        return null;
    }

    private static void aim(Minecraft mc, Vec3 target) {
        double dx = target.x - mc.player.getX();
        double dy = target.y - mc.player.getEyeY();
        double dz = target.z - mc.player.getZ();
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setXRot(pitch);
        mc.player.xRotO = pitch;
    }

    private static List<ResourceLocation> parseTargets(String raw) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String token : raw.split(",")) {
            String clean = token.trim();
            if (!clean.isEmpty()) {
                out.add(ResourceLocation.parse(clean));
            }
        }
        if (out.isEmpty()) {
            out.add(ResourceLocation.parse("arsenalgraft:clinical_surgical_table"));
        }
        return out;
    }

    private static void fail(Minecraft mc, String reason) {
        AutoShotSupport.fail(mc, PREFIX, reason, () -> {
            done = true;
            mc.stop();
        });
    }

    private record ShotSpec(String name, long dayTime, double dx, double dy, double dz, double targetY) {
    }
}
