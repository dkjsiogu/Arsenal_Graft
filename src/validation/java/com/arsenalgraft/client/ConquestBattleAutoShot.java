package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 受控建场与付费构筑；挑战通过正式 C2S、真实移动、攻击与守核胜利完成。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestBattleAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestBattleShot");
    private static final String PREFIX = "conquestBattleShot";
    private static final int MAX_STAGE = Integer.getInteger("arsenalgraft.conquestBattleMaxStage", 6);
    private static final int FIRST_STAGE = Integer.getInteger("arsenalgraft.conquestBattleMinStage", 1);
    private static final List<String> DIMENSIONS = Arrays.asList(System.getProperty("arsenalgraft.conquestBattleDimensions",
            "overworld,the_nether,the_end").split(","));
    private static final boolean STANDALONE = Boolean.getBoolean("arsenalgraft.standaloneMods");
    private static final String EXPECT_OUTPUT_WARNING = System.getProperty("arsenalgraft.conquestBattleExpectOutputWarning", "");
    private static final String WARNING_ONLY = System.getProperty("arsenalgraft.conquestBattleWarningOnly", "");
    private static final int MIN_INTEGRITY = Integer.getInteger("arsenalgraft.conquestBattleMinIntegrity", 0);
    private static final int BUILD_STAGE = Integer.getInteger("arsenalgraft.conquestBattleBuildStage", 0);
    private static final JsonArray RESULTS = new JsonArray();
    private static boolean requested, done, teleportChecked;
    private static int ticks, phase, next, dimensionIndex, stage = FIRST_STAGE;
    private static volatile CoreLayout layout;
    private static volatile int front = 1, prelude;
    private static ConquestBattle battle;
    private static ConquestPlayerPilot pilot = new ConquestPlayerPilot();
    private static CompletableFuture<String> pending;
    private static double damageTaken, damageDealt, lowestHealth = 1;
    private static int attacks, maxUnits, heavyHits, ordinaryHits, rescues;
    private static String lastUnits = "";
    private static volatile boolean outputWarned, outputUnmeasured, outputChecked, midShot;
    private static volatile ConquestRuntime.OutputCheck output = new ConquestRuntime.OutputCheck(0, 0, false);
    private static volatile String outputParts = "";
    private static int lastIntegrity = 100;
    private static final StringBuilder integrityLog = new StringBuilder();
    private static double ordinaryTaken, heavyTaken, maxOrdinaryTaken, maxHeavyTaken, peakWindow;
    private static final java.util.ArrayDeque<double[]> RECENT_DAMAGE = new java.util.ArrayDeque<>();

    private ConquestBattleAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 480000) throw new IllegalStateException("挑战总超时");
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, "conquest-battles");
                }
                return;
            }
            if (phase == 4) attacks += pilot.play(mc, layout, front, prelude); else ConquestPlayerPilot.release(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String error = pending.join(); pending = null;
                if ("WAIT".equals(error)) { next = ticks + 5; return; }
                if (error != null) throw new IllegalStateException(error);
                phase++; next = ticks + 10;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(8); mc.options.simulationDistance().set(5);
                    mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                    mc.options.broadcastOptions(); AutoShotSupport.configureGuiScale(mc);
                    var mods = net.neoforged.fml.ModList.get().getMods().stream().map(info -> info.getModId()).toList();
                    AutoShotSupport.check(PREFIX, STANDALONE ? "standalone" : "mod_list", !STANDALONE || mods.size() == 3, mods.toString());
                    pending = AutoShotSupport.runOnServer(mc, ConquestBattleAutoShot::prepare);
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    var core = ConquestRuntime.core(player);
                    if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                    if (!core.ready()) return "WAIT";
                    layout = core.layout();
                    player.teleportTo(player.serverLevel(), layout.arrival(0).x, layout.arrival(0).y, layout.arrival(0).z, 180, 0);
                    player.setGameMode(GameType.SURVIVAL);
                    player.setHealth(player.getMaxHealth());
                    player.getFoodData().setFoodLevel(20); player.getFoodData().setSaturation(20);
                    return null;
                });
                case 2 -> {
                    outputWarned = outputUnmeasured = outputChecked = midShot = false;
                    send(ConquestActionPacket.Action.CHALLENGE, stage);
                    phase++; next = ticks + 15;
                }
                case 3 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    battle = ConquestRuntime.battle(player.getUUID());
                    if (battle == null) return "正式挑战请求未建立战斗";
                    damageTaken = 0; damageDealt = 0; lowestHealth = 1; attacks = 0; maxUnits = 0; heavyHits = ordinaryHits = 0; rescues = 0;
                    ordinaryTaken = heavyTaken = maxOrdinaryTaken = maxHeavyTaken = peakWindow = 0;
                    RECENT_DAMAGE.clear(); lastIntegrity = 100; integrityLog.setLength(0);
                    front = battle.priorityFront(); prelude = battle.prelude();
                    output = ConquestRuntime.outputCheck(player, battle.budget(), battle.difficulty());
                    outputParts = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) + " × "
                            + player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED) + " × (1 + "
                            + com.arsenalgraft.combat.MechanicalArmWeaponCache.getWeapons(player).size() + ")";
                    AutoShotSupport.check(PREFIX, "started", battle.stage() == stage && battle.fronts().length == 1,
                            dimension() + " " + route() + " S" + stage + "，实际核心 " + layout.width());
                    return null;
                });
                case 4 -> {
                    if (!outputChecked) { checkOutputWarning(); outputChecked = true; }
                    if (WARNING_ONLY.equals("true") || WARNING_ONLY.equals(String.valueOf(stage))) {
                        send(ConquestActionPacket.Action.ABORT, 0);
                        AutoShotSupport.complete(mc, PREFIX, "只验开战前输出提示，提示后放弃本场，不代表守核胜负");
                        done = true; mc.stop();
                        return;
                    }
                    if (!midShot && battle != null && battle.elapsed() >= 600) {
                        midShot = true;
                        AutoShotSupport.grab(mc, PREFIX, dimension() + "_s" + stage + "_mid");
                    }
                    pending = AutoShotSupport.runOnServer(mc, ConquestBattleAutoShot::observe);
                }
                case 5 -> {
                    AutoShotSupport.grab(mc, PREFIX, dimension() + "_s" + stage + "_won");
                    if (++stage > MAX_STAGE) { stage = 1; dimensionIndex++; }
                    if (dimensionIndex < DIMENSIONS.size()) { phase = 0; next = ticks + 20; }
                    else {
                        saveResults();
                        AutoShotSupport.complete(mc, PREFIX, (STANDALONE ? "单模组" : "完整模组") + "真实客户端守核胜利；原料和空中场地为夹具，未直接改敌人血量或结算胜利，不代表自然资源采集");
                        done = true; mc.stop();
                    }
                }
                default -> throw new IllegalStateException("未知挑战阶段 " + phase);
            }
        } catch (Throwable error) {
            done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "failure_context");
            try { saveResults(); }
            catch (java.io.IOException writeError) { error.addSuppressed(writeError); }
            AutoShotSupport.fail(mc, PREFIX, dimension() + " S" + stage + " " + error, mc::stop);
        }
    }

    private static String dimension() { return DIMENSIONS.get(Math.min(dimensionIndex, DIMENSIONS.size() - 1)); }
    private static String route() {
        return System.getProperty("arsenalgraft.conquestBattleBuild", switch (dimension()) {
            case "the_nether" -> "flesh"; case "the_end" -> "hybrid"; default -> "mechanical";
        });
    }

    /** 期望写成 true／false／unmeasured，或按档写成 3:unmeasured,5:true。 */
    private static void checkOutputWarning() {
        String expected = EXPECT_OUTPUT_WARNING.contains(":") ? Arrays.stream(EXPECT_OUTPUT_WARNING.split(","))
                .filter(entry -> entry.startsWith(stage + ":")).map(entry -> entry.substring(entry.indexOf(':') + 1))
                .findFirst().orElse("") : EXPECT_OUTPUT_WARNING;
        if (expected.isBlank()) return;
        String actual = outputWarned ? "true" : outputUnmeasured ? "unmeasured" : "false";
        String computed = output.lacking() ? "true" : output.known() ? "false" : "unmeasured";
        AutoShotSupport.check(PREFIX, "output_warning_s" + stage, actual.equals(expected) && computed.equals(expected),
                dimension() + " S" + stage + (output.measured() ? " 实测峰值 " : " 近战估算 ") + output.value() + "/秒，门槛 " + output.floor()
                        + (output.measured() ? "" : "（" + outputParts + "）") + "，聊天提示 " + actual + "，期望 " + expected);
    }

    @SubscribeEvent
    public static void chat(net.neoforged.neoforge.client.event.ClientChatReceivedEvent event) {
        if (ENABLED && event.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().startsWith("message.arsenalgraft.conquest.output_")) {
            if (text.getKey().endsWith("_warning")) outputWarned = true;
            if (text.getKey().endsWith("output_unmeasured")) outputUnmeasured = true;
        }
    }

    private static int buildStage() {
        if (BUILD_STAGE > 0) return BUILD_STAGE;
        // 跨维度沿用主世界已经成型的身体；进入新维度不会重新退回裸装开荒。
        return Math.max(stage, switch (dimension()) { case "the_nether" -> 3; case "the_end" -> 4; default -> 1; });
    }

    /** 经原版瞬移方法与真实事件总线回归，镇守末影人只在挑战边界内保留瞬移。 */
    private static void verifyEnderTeleport(ServerPlayer player) {
        var mob = net.minecraft.world.entity.EntityType.ENDERMAN.create(player.serverLevel());
        Vec3 from = layout.arrival(1);
        Vec3 to = from.add(1.5, 0, 0);
        mob.moveTo(from.x, from.y, from.z, 0, 0);
        try {
            var teleport = net.minecraft.world.entity.monster.EnderMan.class.getDeclaredMethod("teleport",
                    double.class, double.class, double.class);
            teleport.setAccessible(true);
            AutoShotSupport.check(PREFIX, "ordinary_ender_teleport",
                    (boolean) teleport.invoke(mob, to.x, to.y, to.z), "普通末影人仍能通过原版方法瞬移");
            mob.addTag(ConquestBattle.ENTITY_TAG);
            mob.getPersistentData().putUUID("ConquestBattle", battle.id());
            mob.moveTo(from.x, from.y, from.z, 0, 0);
            AutoShotSupport.check(PREFIX, "conquest_ender_teleports_inside",
                    (boolean) teleport.invoke(mob, to.x, to.y, to.z),
                    "镇守末影人在挑战边界内仍可瞬移");
            mob.moveTo(from.x, from.y, from.z, 0, 0);
            Vec3 outside = Vec3.atCenterOf(layout.center()).add(1000, 0, 0);
            Vec3 before = mob.position();
            AutoShotSupport.check(PREFIX, "conquest_ender_blocked_outside",
                    !(boolean) teleport.invoke(mob, outside.x, outside.y, outside.z) && mob.position().equals(before),
                    "越出挑战边界的瞬移被拦截，位置保持");
            mob.getPersistentData().remove("ConquestBattle");
            mob.removeTag(ConquestBattle.ENTITY_TAG);
            AutoShotSupport.check(PREFIX, "ordinary_ender_restored",
                    (boolean) teleport.invoke(mob, from.x, from.y, from.z), "移除镇守标记后原版瞬移恢复");
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("原版末影人瞬移回归失败", error);
        } finally {
            mob.discard();
        }
    }

    private static void saveResults() throws java.io.IOException {
        Files.createDirectories(Path.of("validation"));
        Files.writeString(Path.of("validation/conquest-battles.json"), RESULTS.toString(), StandardCharsets.UTF_8);
    }

    private static String prepare(ServerPlayer player) {
        pilot = new ConquestPlayerPilot();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        var level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace(dimension())));
        if (level == null) return "维度不存在 " + dimension();
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, 8.5, 163, 8.5, 180, 0);
        if (dimensionIndex == 0 && stage == FIRST_STAGE && FIRST_STAGE > 1) {
            var data = ConquestSavedData.get(player.server);
            for (int previous = 1; previous < FIRST_STAGE; previous++) data.victory(level.dimension().location(), previous, List.of(player.getUUID()));
            AutoShotSupport.check(PREFIX, "stage_fixture", true, "前 " + (FIRST_STAGE - 1) + " 档为续测资格夹具，本次实际战斗从 S" + FIRST_STAGE + " 开始");
        }
        ConquestLoadouts.equip(player, route(), buildStage());
        var core = ConquestRuntime.core(player);
        if (core == null) {
            BlockPos seed = new BlockPos(8, 160, 8);
            level.setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
            ConquestRuntime.selectSeed(player, seed);
            RiftRitualRoute coreRoute = switch (dimension()) {
                case "the_nether" -> RiftRitualRoute.FLESH; case "the_end" -> RiftRitualRoute.MAGIC; default -> RiftRitualRoute.MECHANICAL;
            };
            ConquestRuntime.preview(player, coreRoute);
            ConquestConstructionFixture.build(player);
        }
        return null;
    }

    /**
     * 验收平台悬在地面、下界基岩顶或末地虚空上方,击退会把机器人打下去并拖到判负。
     * 掉下平台就送回最近的节点并记次数,相当于玩家爬回来;不改变任何战斗数值。
     */
    private static void rescueFallen(ServerPlayer player) {
        var layout = battle.core().layout();
        if (player.getY() >= layout.center().getY() - 0.5) return;
        var nearest = layout.arrival(0);
        for (int node = 1; node < 5; node++) {
            if (player.position().distanceToSqr(layout.arrival(node)) < player.position().distanceToSqr(nearest)) nearest = layout.arrival(node);
        }
        player.teleportTo(player.serverLevel(), nearest.x, nearest.y, nearest.z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
        rescues++;
    }

    private static String observe(ServerPlayer player) {
        rescueFallen(player);
        if (dimension().equals("the_end") && !teleportChecked) {
            verifyEnderTeleport(player);
            teleportChecked = true;
        }
        front = battle.priorityFront(); prelude = battle.prelude();
        maxUnits = Math.max(maxUnits, battle.unitIds().size());
        lowestHealth = Math.min(lowestHealth, player.getHealth() / player.getMaxHealth());
        if (!battle.unitIds().isEmpty()) lastUnits = describeUnits(player);
        if (battle.integrity() != lastIntegrity) {
            lastIntegrity = battle.integrity();
            integrityLog.append(battle.elapsed()).append(':').append(lastIntegrity).append(' ');
        }
        if (!battle.done()) return "WAIT";
        JsonObject row = new JsonObject();
        row.addProperty("dimension", dimension()); row.addProperty("build", route()); row.addProperty("stage", stage);
        row.addProperty("build_stage", buildStage());
        row.addProperty("won", battle.won()); row.addProperty("ticks", battle.elapsed());
        row.addProperty("raw_damage_dealt_including_overkill", damageDealt); row.addProperty("damage_taken", damageTaken);
        row.addProperty("heavy_hits_taken", heavyHits); row.addProperty("ordinary_hits_taken", ordinaryHits);
        row.addProperty("ordinary_damage_taken", ordinaryTaken); row.addProperty("heavy_damage_taken", heavyTaken);
        row.addProperty("max_ordinary_hit_taken", maxOrdinaryTaken); row.addProperty("max_heavy_hit_taken", maxHeavyTaken);
        row.addProperty("peak_damage_taken_5s", peakWindow);
        row.addProperty("food_eaten", 32 - player.getOffhandItem().getCount());
        row.addProperty("min_health_ratio", lowestHealth); row.addProperty("health", player.getMaxHealth());
        row.addProperty("integrity", battle.integrity()); row.addProperty("max_units", maxUnits);
        row.addProperty("client_attacks", attacks); row.addProperty("result", battle.result());
        row.addProperty("last_units", lastUnits);
        row.addProperty("integrity_log", integrityLog.toString().trim());
        row.addProperty("recalled_units", battle.recalledUnits());
        row.addProperty("fixture_rescues", rescues);
        row.addProperty("output_measured", output.measured()); row.addProperty("output_value_at_start", output.value());
        row.addProperty("melee_output_estimate", ConquestRuntime.meleeOutput(player)); row.addProperty("melee_output_parts", outputParts);
        row.addProperty("output_floor", output.floor()); row.addProperty("measured_peak_in_battle", ConquestOutputMeter.peak(player));
        row.addProperty("output_warned", outputWarned);
        row.addProperty("health_floor", battle.budget().healthFloor());
        RESULTS.add(row); ArsenalGraft.LOGGER.info("[{}] actual_battle {}", PREFIX, row);
        if (!battle.won()) return battle.result();
        float ordinaryCap = battle.budget().incomingHit(false, battle.difficulty());
        AutoShotSupport.check(PREFIX, "ordinary_hit_scaled", maxOrdinaryTaken <= ordinaryCap * 1.001 && (maxOrdinaryTaken > 0 || !dimension().equals("overworld")),
                dimension() + " 单次普通命中最大 " + maxOrdinaryTaken + "，上限 " + ordinaryCap + "；主世界 S1 构筑必须实际挨过打，否则断言空过");
        AutoShotSupport.check(PREFIX, "won", maxUnits <= ConquestCombat.MAX_ADDS && attacks > 0,
                row.toString());
        if (MIN_INTEGRITY > 0) AutoShotSupport.check(PREFIX, "integrity_s" + stage, battle.integrity() >= MIN_INTEGRITY,
                dimension() + " S" + stage + " 完整度 " + battle.integrity() + "，要求至少 " + MIN_INTEGRITY);
        return null;
    }

    private static String describeUnits(ServerPlayer player) {
        StringBuilder text = new StringBuilder(player.position().toString());
        for (var id : battle.unitIds()) {
            var unit = battle.level().getEntity(id);
            if (unit != null) text.append(' ').append(unit.getType().getDescriptionId()).append('@').append(unit.blockPosition().toShortString());
        }
        return text.toString();
    }

    private static void send(ConquestActionPacket.Action action, int value) {
        PacketDistributor.sendToServer(ConquestActionPacket.of(action, value));
    }

    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post event) {
        if (!ENABLED || battle == null || battle.done()) return;
        if (event.getEntity() instanceof ServerPlayer player && battle.party().contains(player.getUUID())) {
            double hit = event.getNewDamage();
            damageTaken += hit;
            if (battle.heavyHit(player)) {
                heavyHits++; heavyTaken += hit; maxHeavyTaken = Math.max(maxHeavyTaken, hit);
            } else {
                ordinaryHits++; ordinaryTaken += hit;
                if (event.getSource().getEntity() != null) maxOrdinaryTaken = Math.max(maxOrdinaryTaken, hit);
            }
            int now = battle.elapsed();
            RECENT_DAMAGE.addLast(new double[]{now, hit});
            while (RECENT_DAMAGE.peekFirst()[0] <= now - 100) RECENT_DAMAGE.removeFirst();
            peakWindow = Math.max(peakWindow, RECENT_DAMAGE.stream().mapToDouble(entry -> entry[1]).sum());
        }
        var attacker = ConquestPvP.attacker(event.getSource().getEntity());
        if (attacker != null && battle.party().contains(attacker) && battle.unitIds().contains(event.getEntity().getUUID())) {
            damageDealt += event.getNewDamage();
        }
    }
}
