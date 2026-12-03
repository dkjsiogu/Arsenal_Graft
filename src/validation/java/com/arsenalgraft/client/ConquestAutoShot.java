package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ConquestSacrificeScreen;
import com.arsenalgraft.client.gui.ConquestStorageScreen;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.concurrent.CompletableFuture;

/** 新世界中的实际施工、碰撞、交通与界面检查；明确是创造场地夹具，不冒充自然生存。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestShot");
    private static final String PREFIX = "conquestShot";
    private static final int STAGE = Integer.getInteger("arsenalgraft.conquestStage", 1);
    private static final RiftRitualRoute ROUTE = RiftRitualRoute.fromId(System.getProperty("arsenalgraft.conquestRoute", "mechanical"));
    private static int ticks, phase, next, waits, meshWaits;
    private static boolean requested, done;
    private static CompletableFuture<String> pending;
    private static volatile java.util.List<BlockPos> viewSamples = java.util.List.of();

    private ConquestAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        if (ticks > 18000) { fail(mc, "超时，阶段 " + phase); return; }
        if (mc.player == null || mc.level == null) {
            if (mc.getOverlay() != null) return;
            if (AutoShotSupport.confirmProceedButton(mc)) return;
            if (!requested && mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
                requested = true;
                AutoShotSupport.createFreshWorld(mc, "conquest-validation");
            }
            return;
        }
        if (phase == 2 || phase == 3) {
            double dx = 8 - mc.player.getX(), dz = 8 - mc.player.getZ();
            double dy = 140 + new CoreLayout(new BlockPos(8, 140, 8), ROUTE, STAGE, false, 0).height() * 0.4 - mc.player.getEyeY();
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
            mc.player.setYRot(yaw); mc.player.yRotO = yaw;
            mc.player.setXRot(pitch); mc.player.xRotO = pitch;
        }
        if (pending != null) {
            if (!pending.isDone()) return;
            String failure = pending.join(); pending = null;
            if ("WAIT".equals(failure)) { waits++; next = ticks + 10; return; }
            if (failure != null) { fail(mc, failure); return; }
            phase++; next = ticks + (phase == 2 || phase == 3 ? 100 : 20);
        }
        if (ticks < next) return;
        switch (phase) {
            case 0 -> {
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.renderDistance().set(STAGE >= 5 ? 18 : 12);
                mc.options.simulationDistance().set(5);
                mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                mc.options.broadcastOptions();
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                AutoShotSupport.configureGuiScale(mc);
                AutoShotSupport.check(PREFIX, "standalone_mods", !net.neoforged.fml.ModList.get().isLoaded("axiomcore")
                        && !net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks") && !net.neoforged.fml.ModList.get().isLoaded("curios"),
                        net.neoforged.fml.ModList.get().getMods().stream().map(info -> info.getModId()).toList().toString());
                pending = AutoShotSupport.runOnServer(mc, ConquestAutoShot::build);
            }
            case 1 -> pending = AutoShotSupport.runOnServer(mc, ConquestAutoShot::verifyConstruction);
            case 2 -> {
                long received = viewSamples.stream().filter(pos -> !mc.level.getBlockState(pos).isAir()).count();
                long compiled = compiledCoreSections(mc);
                if (received < viewSamples.size() || mc.levelRenderer.countRenderedSections() == 0
                        || compiled < viewSamples.size()) {
                    if (++meshWaits > 240) { fail(mc, "核心网格未就绪：" + compiled + "/" + viewSamples.size()); return; }
                    if (meshWaits % 10 == 0) ArsenalGraft.LOGGER.info("[{}] 等待核心网格 {}/{}，已收到 {}/{} 构件样本", PREFIX,
                            compiled, viewSamples.size(), received, viewSamples.size());
                    next = ticks + 20; return;
                }
                mc.gui.getChat().clearMessages(false);
                var camera = mc.gameRenderer.getMainCamera();
                ArsenalGraft.LOGGER.info("[{}] camera {} {} pitch={} yaw={} mesh={} received={}/{}", PREFIX,
                        mc.options.getCameraType(), camera.getPosition(), camera.getXRot(), camera.getYRot(),
                        mc.levelRenderer.getSectionStatistics(), received, viewSamples.size());
                AutoShotSupport.check(PREFIX, "client_geometry", mc.levelRenderer.countRenderedSections() > 0,
                        "已收到并编译全部 " + compiled + " 个核心区段；" + mc.levelRenderer.getSectionStatistics());
                AutoShotSupport.grab(mc, PREFIX, "conquest_" + ROUTE.id() + "_s" + STAGE + "_wide");
                pending = AutoShotSupport.runOnServer(mc, player -> { camera(player, true); return null; });
            }
            case 3 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_" + ROUTE.id() + "_s" + STAGE + "_near");
                pending = AutoShotSupport.runOnServer(mc, player -> {
                    var core = ConquestRuntime.core(player); var at = core.layout().arrival(0);
                    player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 180, 0);
                    ConquestRuntime.travel(player, 1); return null;
                });
            }
            case 4 -> {
                pending = AutoShotSupport.runOnServer(mc, player -> {
                    var core = ConquestRuntime.core(player);
                    if (player.position().distanceToSqr(core.layout().arrival(1)) > 2) return "WAIT";
                    AutoShotSupport.check(PREFIX, "actual_transit", true, "中枢至北前线抵达 " + player.blockPosition());
                    return null;
                });
            }
            case 5 -> {
                mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.RIFT));
                phase++; next = ticks + 20;
            }
            case 6 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_terminal");
                mc.setScreen(new ConquestStorageScreen(mc.screen)); phase++; next = ticks + 40;
                AutoShotSupport.runOnServer(mc, player -> {
                    var data = com.arsenalgraft.rift.conquest.ConquestSavedData.get(player.server);
                    for (String id : new String[] {"iron_ingot", "copper_ingot", "coal", "oak_log", "cobblestone", "sand"}) {
                        data.account(player.getUUID()).credit(
                                net.minecraft.resources.ResourceLocation.withDefaultNamespace(id), 12_345);
                    }
                    data.setDirty();
                    ConquestRuntime.sync(player);
                    return null;
                });
            }
            case 7 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_storage");
                previewShared(mc);
                mc.setScreen(new ConquestSacrificeScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.RIFT)));
                phase++; next = ticks + 4;
            }
            case 8 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_sacrifice");
                previewShared(mc);
                mc.setScreen(new com.arsenalgraft.client.gui.ConquestOwnershipScreen(null));
                phase++; next = ticks + 4;
            }
            case 9 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_ownership");
                mc.setScreen(new com.arsenalgraft.client.gui.ConquestBuildScreen(null));
                phase++; next = ticks + 20;
            }
            case 10 -> {
                AutoShotSupport.grab(mc, PREFIX, "conquest_build_confirm");
                mc.setScreen(new com.arsenalgraft.client.gui.ModificationOrderScreen(null,
                        ClientModificationCatalog.get(net.minecraft.resources.ResourceLocation
                                .fromNamespaceAndPath(ArsenalGraft.MODID, "mechanical_arm")), null));
                phase++; next = ticks + 20;
            }
            case 11 -> {
                AutoShotSupport.grab(mc, PREFIX, "modification_order");
                AutoShotSupport.complete(mc, PREFIX, "仅本模组新世界、创造场地：" + ROUTE.id() + " S" + STAGE
                        + " 实际展开、5 节点碰撞、一次真实交通、6 个界面截图；不包含自然生存／战斗／献祭执行");
                done = true; mc.stop();
            }
            default -> fail(mc, "未知阶段 " + phase);
        }
    }

    /** 只改客户端快照:给献祭与产权界面喂一份提案、另一名玩家和一场争夺,用来目检有数据时的排版。 */
    private static void previewShared(Minecraft mc) {
        var state = com.arsenalgraft.client.rift.ClientConquestState.snapshot().copy();
        java.util.UUID me = mc.player.getUUID(), other = new java.util.UUID(7, 7);
        var part = com.arsenalgraft.rift.conquest.WorldPart.ALL.values().stream()
                .filter(value -> value.dimension().toString().equals(state.getString("Dimension"))).findFirst().orElseThrow();
        var owners = new net.minecraft.nbt.ListTag();
        owners.add(person("Owner", me, "Dev", true));
        owners.add(person("Owner", other, "二号守夜人", false));
        var proposal = new net.minecraft.nbt.CompoundTag();
        proposal.putUUID("Id", new java.util.UUID(1, 2));
        proposal.putUUID("Beneficiary", me);
        proposal.putString("Part", part.id());
        proposal.putBoolean("Valid", true);
        proposal.put("Owners", owners);
        proposal.put("Pledges", new net.minecraft.nbt.CompoundTag());
        state.put("Sacrifices", list(proposal));
        var players = new net.minecraft.nbt.ListTag();
        players.add(person("Id", me, "Dev", false));
        players.add(person("Id", other, "二号守夜人", false));
        state.put("Players", players);
        var contest = new net.minecraft.nbt.CompoundTag();
        contest.putString("Dimension", state.getString("Dimension"));
        contest.putUUID("Opponent", other);
        contest.putString("OpponentName", "二号守夜人");
        contest.putLong("Until", state.getLong("Clock") + 2400);
        contest.putBoolean("Issued", true);
        state.put("Contentions", list(contest));
        com.arsenalgraft.client.rift.ClientConquestState.accept(state);
    }

    private static net.minecraft.nbt.CompoundTag person(String key, java.util.UUID id, String name, boolean approved) {
        var row = new net.minecraft.nbt.CompoundTag();
        row.putUUID(key, id);
        row.putString("Name", name);
        row.putBoolean("Approved", approved);
        return row;
    }

    private static net.minecraft.nbt.ListTag list(net.minecraft.nbt.CompoundTag row) {
        var rows = new net.minecraft.nbt.ListTag();
        rows.add(row);
        return rows;
    }

    private static String build(ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        BlockPos seed = new BlockPos(8, 140, 8);
        player.teleportTo(player.serverLevel(), 8.5, 143, 8.5, 0, 0);
        player.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
        ConquestRuntime.selectSeed(player, seed);
        ConquestRuntime.preview(player, ROUTE);
        var core = ConquestRuntime.core(player);
        if (core == null) return "核心预览未创建";
        core.preview(new CoreLayout(CoreLayout.align(seed), ROUTE, STAGE, false, 0), seed);
        ConquestConstructionFixture.build(player);
        return null;
    }

    private static String verifyConstruction(ServerPlayer player) {
        CoreRecord core = ConquestRuntime.core(player);
        if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
        if (!core.ready()) return "WAIT";
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, actual = 0;
        java.util.Map<Long, BlockPos> samples = new java.util.HashMap<>();
        for (Tag value : core.save(true).getList("Blocks", Tag.TAG_COMPOUND)) {
            CompoundTag group = (CompoundTag) value;
            for (long packed : group.getLongArray("Positions")) {
                BlockPos pos = BlockPos.of(packed);
                if (player.serverLevel().getBlockState(pos).isAir()) return "已登记构件实际为空 " + pos;
                minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
                minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ()); actual++;
                samples.putIfAbsent(net.minecraft.core.SectionPos.asLong(pos), pos);
            }
        }
        if (maxX - minX + 1 != core.layout().width() || maxZ - minZ + 1 != core.layout().width()) return "实际水平尺寸不匹配";
        for (int i = 0; i <= 4; i++) {
            BlockPos at = core.layout().node(i);
            if (!player.serverLevel().getBlockState(at).isAir() || !player.serverLevel().getBlockState(at.above()).isAir()
                    || player.serverLevel().getBlockState(at.below()).isAir()) return "交通节点无净空或地板 " + i + " " + at;
        }
        AutoShotSupport.check(PREFIX, "actual_megastructure", true, core.layout().width() + "×" + core.layout().width()
                + "，" + actual + " 实际构件，" + core.layout().chunks() + " 区块；等待 " + waits + " 轮");
        AutoShotSupport.check(PREFIX, "five_nodes", true, "5 个实际节点各有地板与两格净空");
        ConquestSavedData.get(player.server).setDirty();
        viewSamples = java.util.List.copyOf(samples.values());
        camera(player, false); return null;
    }

    private static void camera(ServerPlayer player, boolean near) {
        CoreLayout layout = ConquestRuntime.core(player).layout();
        double x = layout.center().getX() + layout.width() * (near ? 0.32 : 0.95);
        double z = layout.center().getZ() + layout.width() * (near ? 0.36 : 0.95);
        double y = layout.center().getY() + layout.height() * (near ? 0.28 : 0.8);
        double dx = layout.center().getX() - x, dz = layout.center().getZ() - z;
        double dy = layout.center().getY() + layout.height() * 0.4 - y;
        player.teleportTo(player.serverLevel(), x, y, z, (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90),
                (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    private static long compiledCoreSections(Minecraft mc) {
        try {
            var field = net.minecraft.client.renderer.LevelRenderer.class.getDeclaredField("viewArea");
            field.setAccessible(true);
            var view = (net.minecraft.client.renderer.ViewArea) field.get(mc.levelRenderer);
            if (view == null) return 0;
            var wanted = viewSamples.stream().map(net.minecraft.core.SectionPos::asLong).collect(java.util.stream.Collectors.toSet());
            return java.util.Arrays.stream(view.sections).filter(section -> wanted.contains(net.minecraft.core.SectionPos.asLong(section.getOrigin()))
                    && section.getCompiled() != net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection.UNCOMPILED
                    && !section.isDirty()).count();
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        if (mc.player != null) AutoShotSupport.grab(mc, PREFIX, "failure_context");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
