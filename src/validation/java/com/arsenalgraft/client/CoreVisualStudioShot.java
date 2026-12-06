package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.rift.ConquestCoreRenderer;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 三座镇守核心多视角棚拍验收：白昼英雄三四分、正面、特写、俯视与午夜自发光对比。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class CoreVisualStudioShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.coreStudioShot");
    private static final String PREFIX = "coreStudioShot";
    private static final int STAGE = Integer.getInteger("arsenalgraft.coreStudioStage", 1);
    private static final String TAG = System.getProperty("arsenalgraft.coreStudioTag", "studio");
    private static final List<RiftRitualRoute> ROUTES = parseRoutes(
            System.getProperty("arsenalgraft.coreStudioRoutes", "mechanical,magic,flesh"));

    private static final List<ShotSpec> SHOTS = List.of(
            new ShotSpec("hero_day", 6000L, 1.08, 0.62, -1.22, 0.48),
            new ShotSpec("ground_day", 6000L, 0.56, 0.04, -0.78, 0.54),
            new ShotSpec("front_day", 6000L, 0.22, 0.52, -1.32, 0.50),
            new ShotSpec("top_day", 6000L, 0.80, 1.48, -0.92, 0.42),
            new ShotSpec("hero_night", 18000L, 1.08, 0.62, -1.22, 0.48)
    );

    private static int ticks;
    private static int routeIndex;
    private static int shotIndex;
    private static int state; // 0=init, 1=build, 2=waitReady, 3=positionShot, 4=waitShot, 5=grabShot
    private static int nextTick;
    private static int readyWaits;
    private static boolean worldRequested;
    private static boolean done;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout activeLayout;
    private static volatile UUID activeCoreId;
    private static volatile Vec3 lookTarget;

    private CoreVisualStudioShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks > 24000) {
            fail(mc, "棚拍超时 state=" + state + " route=" + routeIndex + " shot=" + shotIndex);
            return;
        }
        if (mc.player == null || mc.level == null) {
            if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
            if (!worldRequested && mc.screen instanceof TitleScreen) {
                worldRequested = true;
                AutoShotSupport.createFreshWorld(mc, "core-visual-studio");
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
            if ("WAIT".equals(err)) {
                nextTick = ticks + 8;
                return;
            }
            if (err != null) {
                fail(mc, err);
                return;
            }
            state++;
            nextTick = ticks + (state == 4 ? 14 : 6);
        }
        if (ticks < nextTick || mc.getOverlay() != null) return;

        switch (state) {
            case 0 -> {
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.renderDistance().set(STAGE >= 4 ? 16 : 12);
                mc.options.simulationDistance().set(5);
                mc.options.cloudStatus().set(CloudStatus.OFF);
                mc.options.fov().set(62);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.broadcastOptions();
                AutoShotSupport.configureGuiScale(mc);
                pending = AutoShotSupport.runOnServer(mc, CoreVisualStudioShot::configureWorld);
            }
            case 1 -> {
                RiftRitualRoute route = ROUTES.get(routeIndex);
                shotIndex = 0;
                readyWaits = 0;
                pending = AutoShotSupport.runOnServer(mc, player -> buildRoute(player, route));
            }
            case 2 -> pending = AutoShotSupport.runOnServer(mc, CoreVisualStudioShot::awaitBuilt);
            case 3 -> {
                ShotSpec spec = SHOTS.get(shotIndex);
                pending = AutoShotSupport.runOnServer(mc, player -> moveCamera(player, spec));
            }
            case 4 -> {
                var frame = activeCoreId == null ? null : ConquestCoreRenderer.lastFrame(activeCoreId);
                boolean fresh = frame != null && activeLayout != null
                        && frame.stage() == activeLayout.stage()
                        && mc.level.getGameTime() - frame.gameTime() <= 4;
                if (!fresh || !mc.level.isLightUpdateQueueEmpty()) {
                    if (++readyWaits > 120) {
                        fail(mc, "核心渲染帧未就绪 route=" + ROUTES.get(routeIndex).id()
                                + " shot=" + SHOTS.get(shotIndex).name);
                        return;
                    }
                    nextTick = ticks + 6;
                    return;
                }
                readyWaits = 0;
                state = 5;
                nextTick = ticks + 8;
            }
            case 5 -> {
                RiftRitualRoute route = ROUTES.get(routeIndex);
                ShotSpec spec = SHOTS.get(shotIndex);
                mc.gui.getChat().clearMessages(false);
                String name = "studio_" + TAG + "_" + route.id() + "_s" + STAGE + "_" + spec.name;
                AutoShotSupport.grab(mc, PREFIX, name);
                shotIndex++;
                if (shotIndex < SHOTS.size()) {
                    state = 3;
                    nextTick = ticks + 4;
                } else {
                    var frame = ConquestCoreRenderer.lastFrame(activeCoreId);
                    AutoShotSupport.check(PREFIX, "rendered_" + route.id(), frame != null,
                            route.id() + " S" + STAGE + " 5视角完成，部件="
                                    + (frame == null ? 0 : frame.originalParts() + "+" + frame.addedParts()));
                    routeIndex++;
                    if (routeIndex < ROUTES.size()) {
                        state = 1;
                        nextTick = ticks + 8;
                    } else {
                        AutoShotSupport.complete(mc, PREFIX,
                                "三核棚拍完成 tag=" + TAG + " stage=" + STAGE + " routes=" + ROUTES.size());
                        done = true;
                        mc.stop();
                    }
                }
            }
            default -> fail(mc, "未知棚拍状态 " + state);
        }
    }

    private static String configureWorld(ServerPlayer player) {
        var level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.setWeatherParameters(100000, 0, false, false);
        level.setDayTime(6000L);
        player.setGameMode(GameType.SPECTATOR);
        return null;
    }

    private static String buildRoute(ServerPlayer player, RiftRitualRoute route) {
        player.setGameMode(GameType.SPECTATOR);
        BlockPos seed = new BlockPos(8, 92, 8);
        BlockPos legacySeed = new BlockPos(8, 100, 8);
        if (player.serverLevel().getBlockState(legacySeed).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            player.serverLevel().removeBlock(legacySeed, false);
        }
        player.teleportTo(player.serverLevel(), 8.5, 100, 8.5, 0, 0);
        player.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        ConquestRuntime.selectSeed(player, seed);
        ConquestRuntime.preview(player, route);
        CoreRecord core = ConquestRuntime.core(player);
        if (core == null) return "无法创建核心记录 " + route.id();
        core.preview(new CoreLayout(CoreLayout.align(seed), route, STAGE, false, 0), seed);
        ConquestConstructionFixture.build(player);
        return null;
    }

    private static String awaitBuilt(ServerPlayer player) {
        CoreRecord core = ConquestRuntime.core(player);
        if (core == null) return "核心记录丢失";
        if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
        if (!core.ready()) return "WAIT";
        activeLayout = core.layout();
        activeCoreId = core.id();
        ConquestRuntime.sync(player);
        return null;
    }

    private static String moveCamera(ServerPlayer player, ShotSpec spec) {
        CoreLayout layout = activeLayout;
        if (layout == null) return "布局为空";
        player.serverLevel().setDayTime(spec.dayTime);
        double w = spec.name.equals("ground_day")
                ? layout.width()
                : layout.bodyWidth() * (layout.route() == RiftRitualRoute.MAGIC ? 1.48 : 1.0);
        double h = layout.height();
        double cx = layout.center().getX() + 0.5;
        double cy = layout.center().getY();
        double cz = layout.center().getZ() + 0.5;
        double camX = cx + w * spec.xMul;
        double camY = spec.name.equals("ground_day") ? cy + 3.0 : cy + h * spec.yMul;
        double camZ = cz + w * spec.zMul;
        Vec3 target = new Vec3(cx, cy + h * spec.targetYMul, cz);
        lookTarget = target;
        double dx = target.x - camX;
        double dy = target.y - camY;
        double dz = target.z - camZ;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        player.teleportTo(player.serverLevel(), camX, camY, camZ, yaw, pitch);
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

    private static List<RiftRitualRoute> parseRoutes(String raw) {
        List<RiftRitualRoute> out = new ArrayList<>();
        for (String token : raw.split(",")) {
            String clean = token.trim().toLowerCase(Locale.ROOT);
            if (!clean.isEmpty()) {
                out.add(RiftRitualRoute.fromId(clean));
            }
        }
        return out.isEmpty() ? List.of(RiftRitualRoute.values()) : List.copyOf(out);
    }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        if (mc.player != null) {
            AutoShotSupport.grab(mc, PREFIX, "studio_" + TAG + "_failure");
        }
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }

    private record ShotSpec(String name, long dayTime, double xMul, double yMul, double zMul, double targetYMul) {}
}
