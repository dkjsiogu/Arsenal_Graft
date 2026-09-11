package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import com.arsenalgraft.client.chrono.AetherPhaseClientField;
import com.arsenalgraft.client.chrono.AetherPhaseRenderClock;
import com.arsenalgraft.client.chrono.AetherPhaseViewEffects;
import com.arsenalgraft.events.PlayerDataSyncHandler;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 真实品级安装、逐 tick 频率、动量保护及自然观察者／被影响者的镜头恢复验收。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class AetherPhaseAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.aetherPhaseAutoShot");
    private static final String PREFIX = "aetherPhaseAutoShot", WAIT = "wait";
    private static final ResourceLocation ENGINE = id("aether_phase_engine"), FIELD = id("aether_phase_time_field");
    private static final String[] CHIPS = {"graft", "graft_resonant", "graft_axiom"};
    private static final CountingStand[] MARKERS = new CountingStand[3];
    private static UUID localId, ownerId;
    private static int ticks, step, age, nextStep, trial;
    private static boolean done;
    private static CompletableFuture<String> pending;
    private static Map<String, Long> beforeInventory;
    private static Sampling sampling;

    private AetherPhaseAutoShot() {
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 2400) { fail(mc, "阶段超时 " + step); return; }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            AutoShotSupport.confirmProceedButton(mc); return;
        }
        age++;
        mc.getToasts().clear();
        if (mc.screen != null) mc.setScreen(null);
        try {
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if (WAIT.equals(result)) return;
                if (result != null) { fail(mc, result); return; }
                move(nextStep); return;
            }
            switch (step) {
                case 0 -> {
                    require("natural_reference_frame", System.getProperty("arsenalgraft.aetherPhaseForceFrame", "").isBlank(),
                            "不强制参考系，不补穹顶、钟盘或残影");
                    mc.options.hideGui = true;
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.fov().set(70);
                    schedule(mc, AetherPhaseAutoShot::prepare, 1);
                }
                case 1 -> schedule(mc, player -> finishSampling(false, false), 2);
                case 2 -> {
                    if (trial == 0 && age == 1) AutoShotSupport.grab(mc, PREFIX, "aether_baseline");
                    schedule(mc, AetherPhaseAutoShot::issueMaterials, 3);
                }
                case 3 -> {
                    if (age < 10) return;
                    PacketDistributor.sendToServer(ModificationActionPacket.install(ENGINE));
                    move(4);
                }
                case 4 -> {
                    if (age < 20) return;
                    schedule(mc, AetherPhaseAutoShot::verifyInstallation, trial < 2 ? 2 : 5);
                }
                case 5 -> schedule(mc, player -> {
                    activateChain(player, false);
                    ownerId = player.getUUID();
                    return null;
                }, 6);
                case 6 -> {
                    if (age < 80 || AetherPhaseClientField.localFrame().frame() != AetherPhaseClientField.Frame.OBSERVER) return;
                    require("observer_frame", AetherPhaseClientField.localFrame().active(), AetherPhaseClientField.localFrame().toString());
                    AetherPhasePerceptionProbe.begin(MARKERS[0].getId());
                    schedule(mc, player -> { sampling = new Sampling(); return null; }, 7);
                }
                case 7 -> schedule(mc, player -> finishSampling(true, false), 8);
                case 8 -> {
                    verifyPerception(false);
                    AutoShotSupport.grab(mc, PREFIX, "aether_observer_active");
                    var field = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()
                            .stream().filter(mod -> FIELD.equals(mod.getTemplateId())).findFirst().orElseThrow();
                    PacketDistributor.sendToServer(ModificationActionPacket.toggle(field.getId()));
                    move(9);
                }
                case 9 -> {
                    if (age < 100) return;
                    verifyRecovery(mc, "observer");
                    AutoShotSupport.grab(mc, PREFIX, "aether_observer_recovered");
                    schedule(mc, player -> {
                        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
                        ServerPlayer owner = ValidationDuelFixture.spawn(player, "ReviewTime", """
                                {"id":"review_time", "templates":[], "mainHand":"minecraft:clock", "chipMode":"MANUAL"}
                                """);
                        owner.teleportTo(player.serverLevel(), 0, 240, 2, 180, 0);
                        owner.setNoGravity(true);
                        activateChain(owner, true);
                        ownerId = owner.getUUID();
                        return null;
                    }, 10);
                }
                case 10 -> {
                    if (age < 80 || AetherPhaseClientField.localFrame().frame() != AetherPhaseClientField.Frame.SUBJECT) return;
                    require("subject_frame", AetherPhaseClientField.localFrame().active(), AetherPhaseClientField.localFrame().toString());
                    AetherPhasePerceptionProbe.begin(MARKERS[2].getId());
                    schedule(mc, player -> { sampling = new Sampling(); return null; }, 11);
                }
                case 11 -> schedule(mc, player -> finishSampling(true, true), 12);
                case 12 -> {
                    verifyPerception(true);
                    AutoShotSupport.grab(mc, PREFIX, "aether_subject_active");
                    schedule(mc, player -> {
                        ServerPlayer owner = player.server.getPlayerList().getPlayer(ownerId);
                        owner.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(owner);
                        return null;
                    }, 13);
                }
                case 13 -> {
                    if (age < 100) return;
                    verifyRecovery(mc, "subject");
                    AutoShotSupport.grab(mc, PREFIX, "aether_subject_recovered");
                    AutoShotSupport.complete(mc, PREFIX,
                            "三品级真实 C2S 安装扣料；三次200服务端tick计数与动量保护；自然双参考系、实际动画时钟/FOV/雾距/停用恢复。单真实客户端+集成服bot，动力链Lv4为明确夹具，不代表真实双客户端或所有动画类型");
                    done = true; mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知阶段 " + step);
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static String prepare(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(0, 0, false, false);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        for (BlockPos pos : BlockPos.betweenClosed(-10, 239, -5, 10, 239, 16)) {
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
        player.getInventory().clearContent();
        player.removeAllEffects();
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.teleportTo(level, 0, 240, 0, 0, 0);
        localId = ownerId = player.getUUID();
        double[][] positions = {{1.5, 2}, {-1.5, 6}, {1.5, 11}};
        for (int i = 0; i < 3; i++) {
            CountingStand marker = new CountingStand(level);
            marker.moveTo(positions[i][0], 240, positions[i][1], 180, 0);
            marker.setCustomName(Component.literal(new String[]{"近场计时", "边缘计时", "场外计时"}[i]));
            marker.setCustomNameVisible(true);
            marker.setShowArms(true);
            marker.setNoGravity(true);
            marker.setInvulnerable(true);
            marker.setItemSlot(EquipmentSlot.CHEST, new ItemStack(new net.minecraft.world.item.Item[]{
                    Items.DIAMOND_CHESTPLATE, Items.GOLDEN_CHESTPLATE, Items.IRON_CHESTPLATE}[i]));
            marker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CLOCK));
            marker.setDeltaMovement(0.12, 0.06, 0.03);
            level.addFreshEntity(marker);
            MARKERS[i] = marker;
        }
        sampling = new Sampling();
        return null;
    }

    private static String issueMaterials(ServerPlayer player) {
        var template = ModificationRegistry.getTemplate(ENGINE);
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
        player.getInventory().clearContent();
        var stock = new com.arsenalgraft.rift.conquest.ResourceAccount();
        player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(id(CHIPS[trial])), template.getChipCost() + 2));
        for (var requirement : template.getRequirements()) {
            stock.credit(requirement.itemId(), Math.addExact(requirement.count(), 1));
        }
        com.arsenalgraft.rift.conquest.ConquestSavedData.get(player.server).replaceAccount(player.getUUID(), stock);
        player.inventoryMenu.broadcastChanges();
        beforeInventory = inventory(player);
        return null;
    }

    private static String verifyInstallation(ServerPlayer player) {
        boolean installed = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()
                .stream().anyMatch(mod -> ENGINE.equals(mod.getTemplateId()));
        Map<String, Long> after = inventory(player);
        {
            Map<String, Long> expected = new LinkedHashMap<>(beforeInventory);
            var template = ModificationRegistry.getTemplate(ENGINE);
            expected.compute(id(CHIPS[trial]).toString(), (key, count) -> count - template.getChipCost());
            for (var requirement : template.getRequirements()) {
                expected.compute(requirement.itemId().toString(), (key, count) -> count - requirement.count());
            }
            require(CHIPS[trial] + "_starter_engine_exact_cost", installed && expected.equals(after),
                    "Lv1 接受基础及更高品级，统一库存实际余量 " + after);
        }
        trial++;
        return null;
    }

    private static void activateChain(ServerPlayer player, boolean grantEngine) {
        if (grantEngine) ModificationRegistry.grantModification(player, ENGINE);
        InstalledModification engine = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()
                .stream().filter(mod -> ENGINE.equals(mod.getTemplateId())).findFirst().orElseThrow();
        engine.setLevel(4);
        require("capacitor_fixture", ModificationRegistry.grantModification(player, id("arc_capacitor_bank")) != null,
                "明示夹具：Lv4引擎、电容转化器；场强仍取真实功率输出");
        require("field_fixture", ModificationRegistry.grantModification(player, FIELD) != null, "领域走正常安装生命周期");
        PlayerDataSyncHandler.syncModificationData(player, "以太相隔离验收");
    }

    @SubscribeEvent
    public static void serverPre(ServerTickEvent.Pre event) {
        if (!ENABLED || done || sampling == null || sampling.ticks >= 200) return;
        for (int i = 0; i < MARKERS.length; i++) sampling.expected[i] += AetherPhaseTimeFieldRuntime.timeScaleFor(MARKERS[i]);
        ServerPlayer owner = event.getServer().getPlayerList().getPlayer(ownerId);
        ServerPlayer local = event.getServer().getPlayerList().getPlayer(localId);
        sampling.ownerScale += AetherPhaseTimeFieldRuntime.timeScaleFor(owner);
        sampling.localScale += AetherPhaseTimeFieldRuntime.timeScaleFor(local);
        sampling.ticks++;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void serverPost(ServerTickEvent.Post event) {
        if (!ENABLED || sampling == null || sampling.finished || sampling.ticks < 200) return;
        for (int i = 0; i < MARKERS.length; i++) sampling.actual[i] = MARKERS[i].steps - sampling.started[i];
        sampling.finished = true;
    }

    private static String finishSampling(boolean active, boolean subject) {
        if (sampling == null || !sampling.finished) return WAIT;
        String stage = active ? subject ? "subject" : "observer" : "baseline";
        for (int i = 0; i < MARKERS.length; i++) {
            require(stage + "_ticks_" + i, Math.abs(sampling.actual[i] - sampling.expected[i]) <= 6,
                    "200世界tick：actual=" + sampling.actual[i] + ", expected=" + sampling.expected[i]);
            require(stage + "_momentum_" + i, MARKERS[i].getDeltaMovement().distanceTo(new Vec3(0.12, 0.06, 0.03)) < 1e-10,
                    "跳tick不得再次缩放动量 " + MARKERS[i].getDeltaMovement());
        }
        require(stage + "_owner_exempt", sampling.ownerScale == 200, "领域主人自己的推进倍率=1");
        if (active) require(stage + "_spatial_gradient", sampling.actual[0] < sampling.actual[1]
                        && sampling.actual[1] < sampling.actual[2] && sampling.actual[2] == 200,
                "近场/边缘/外部真实推进=" + Arrays.toString(sampling.actual));
        if (subject) require("subject_server_slowed", sampling.localScale < 160, "本地玩家真实服务端平均倍率=" + sampling.localScale / 200);
        return null;
    }

    private static void verifyPerception(boolean subject) {
        String stage = subject ? "subject" : "observer";
        require(stage + "_animation_clock", AetherPhasePerceptionProbe.clockMatches(subject), AetherPhasePerceptionProbe.describe());
        require(stage + "_fov_fog", AetherPhasePerceptionProbe.fogCanceled
                        && (subject ? AetherPhasePerceptionProbe.fovRatio > 1.02 && AetherPhasePerceptionProbe.fogRatio < 0.96
                        : AetherPhasePerceptionProbe.fovRatio < 0.98 && AetherPhasePerceptionProbe.fogRatio > 1.05),
                AetherPhasePerceptionProbe.describe());
    }

    private static void verifyRecovery(Minecraft mc, String stage) {
        require(stage + "_recovery", AetherPhaseClientField.localFrame().frame() == AetherPhaseClientField.Frame.NONE
                        && Math.abs(AetherPhaseViewEffects.smoothedSigned()) < 0.002
                        && Math.abs(AetherPhasePerceptionProbe.fovRatio - 1) < 0.002
                        && Math.abs(AetherPhasePerceptionProbe.fogRatio - 1) < 0.002
                        && AetherPhaseRenderClock.renderScaleFor(mc.level.getEntity(MARKERS[0].getId())) == 1,
                "停用后场状态、动画倍率、FOV和雾距全部回到基线；" + AetherPhasePerceptionProbe.describe());
    }

    private static Map<String, Long> inventory(ServerPlayer player) {
        Map<String, Long> result = new LinkedHashMap<>();
        com.arsenalgraft.rift.conquest.ConquestSavedData.get(player.server).account(player.getUUID()).balances()
                .forEach((id, balance) -> result.put(id.toString(), balance.whole()));
        for (ItemStack stack : player.getInventory().items) if (!stack.isEmpty()) {
            result.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), (long) stack.getCount(), Long::sum);
        }
        return result;
    }

    private static void schedule(Minecraft mc, Function<ServerPlayer, String> task, int after) {
        nextStep = after;
        pending = AutoShotSupport.runOnServer(mc, task);
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path); }
    private static void move(int target) { step = target; age = 0; }
    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
    private static void fail(Minecraft mc, String reason) {
        done = true;
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }

    private static final class Sampling {
        final long[] started = Arrays.stream(MARKERS).mapToLong(marker -> marker.steps).toArray();
        final long[] actual = new long[3];
        final double[] expected = new double[3];
        double ownerScale, localScale;
        int ticks;
        boolean finished;
    }

    private static final class CountingStand extends ArmorStand {
        long steps;

        CountingStand(ServerLevel level) { super(EntityType.ARMOR_STAND, level); }

        @Override
        public void tick() {
            steps++;
            setYRot((steps * 4) % 360);
            setYBodyRot(getYRot());
            setRightArmPose(new Rotations((float) Math.sin(steps * 0.1) * 65, 0, 0));
        }
    }
}
