package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.rift.conquest.ConquestCombat;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 单真实客户端逐项测量；敌人和材料是隔离夹具，伤害来自玩家实际攻击及正式被动链。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestBalanceAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestBalanceShot");
    private static final String PREFIX = "conquestBalanceShot";
    private static final List<String> ROUTES = List.of("mechanical", "flesh", "hybrid");
    private static final JsonArray RESULTS = new JsonArray();
    private static boolean requested, done;
    private static int ticks, phase, next, scenario;
    private static volatile int targetId = -1;
    private static Mob dummy;
    private static long began;
    private static double damageTotal;
    private static int hits;
    private static boolean measuring;
    private static CompletableFuture<String> pending;
    private ConquestBalanceAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000) throw new IllegalStateException("测量超时");
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, "conquest-balance");
                }
                return;
            }
            var target = mc.level.getEntity(targetId);
            if (phase == 2 && target != null) {
                double dx = target.getX() - mc.player.getX(), dz = target.getZ() - mc.player.getZ();
                mc.player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
                mc.player.setXRot(0);
                mc.options.keyAttack.setDown(true);
                if (mc.player.getAttackStrengthScale(0.5F) >= 0.95F) {
                    mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND);
                }
            } else mc.options.keyAttack.setDown(false);
            if (pending != null) {
                if (!pending.isDone()) return;
                String error = pending.join(); pending = null;
                if ("WAIT".equals(error)) { next = ticks + 10; return; }
                if (error != null) throw new IllegalStateException(error);
                phase++; next = ticks + 10;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5); mc.options.broadcastOptions();
                    AutoShotSupport.configureGuiScale(mc);
                    AutoShotSupport.check(PREFIX, "standalone", net.neoforged.fml.ModList.get().getMods().size() == 3,
                            net.neoforged.fml.ModList.get().getMods().stream().map(info -> info.getModId()).toList().toString());
                    pending = AutoShotSupport.runOnServer(mc, ConquestBalanceAutoShot::prepare);
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    if (player.level().getGameTime() - began < 60) return "WAIT";
                    began = player.level().getGameTime(); damageTotal = 0; hits = 0; measuring = true; return null;
                });
                case 2 -> pending = AutoShotSupport.runOnServer(mc, ConquestBalanceAutoShot::measure);
                case 3 -> {
                    AutoShotSupport.grab(mc, PREFIX, "build_" + ROUTES.get(scenario / 6) + "_s" + (scenario % 6 + 1));
                    if (++scenario < 18) { phase = 0; next = ticks + 10; }
                    else {
                        Files.createDirectories(Path.of("validation"));
                        Files.writeString(Path.of("validation/conquest-balance.json"), RESULTS.toString(), StandardCharsets.UTF_8);
                        AutoShotSupport.complete(mc, PREFIX, "三构筑六档实际付款、合法安装、原版客户端攻击和 20 秒服务端 DPS；受控材料／静态靶场，不作为通关或自然生存证明");
                        done = true; mc.stop();
                    }
                }
                default -> throw new IllegalStateException("未知阶段 " + phase);
            }
        } catch (Throwable error) { done = true; mc.options.keyAttack.setDown(false); AutoShotSupport.fail(mc, PREFIX, error.toString(), mc::stop); }
    }

    private static String prepare(ServerPlayer player) {
        player.server.setDifficulty(Difficulty.NORMAL, true);
        player.setGameMode(GameType.SURVIVAL);
        if (dummy != null) dummy.discard();
        for (BlockPos pos : BlockPos.betweenClosed(0, 139, 0, 15, 139, 15)) player.serverLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        player.teleportTo(player.serverLevel(), 7.5, 140, 7.5, -90, 0);
        int stage = scenario % 6 + 1; String route = ROUTES.get(scenario / 6);
        ConquestLoadouts.equip(player, route, stage);
        dummy = EntityType.HUSK.create(player.serverLevel());
        dummy.setNoAi(true); dummy.setPersistenceRequired();
        dummy.moveTo(10.3, 140, 7.5, 90, 0);
        dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(ConquestCombat.budget(stage).bossHealth());
        dummy.getAttribute(Attributes.ARMOR).setBaseValue(0);
        dummy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        player.serverLevel().addFreshEntity(dummy); dummy.setHealth(dummy.getMaxHealth());
        targetId = dummy.getId(); began = player.level().getGameTime(); measuring = false;
        AutoShotSupport.check(PREFIX, "loadout", true, route + " S" + stage + " " + ConquestLoadouts.templates(route, stage));
        return null;
    }

    private static String measure(ServerPlayer player) {
        long elapsed = player.level().getGameTime() - began;
        if (elapsed < 400) return "WAIT";
        int stage = scenario % 6 + 1; String route = ROUTES.get(scenario / 6);
        measuring = false;
        double damage = damageTotal, dps = damage * 20 / elapsed;
        JsonObject row = new JsonObject();
        row.addProperty("route", route); row.addProperty("stage", stage); row.addProperty("ticks", elapsed);
        row.addProperty("damage", damage); row.addProperty("dps", dps); row.addProperty("health", player.getMaxHealth());
        row.addProperty("armor", player.getArmorValue()); row.addProperty("alive", player.isAlive());
        row.addProperty("hits", hits); row.addProperty("target_max_health", dummy.getMaxHealth());
        row.addProperty("installed", player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().size());
        double total = ConquestCombat.budget(stage).bossHealth() + ConquestCombat.budget(stage).adds() * ConquestCombat.budget(stage).addHealth();
        row.addProperty("current_budget_seconds", total / Math.max(0.01, dps));
        RESULTS.add(row);
        AutoShotSupport.check(PREFIX, "actual_damage", dps > 0, row.toString());
        if (dps <= 0) return "实际攻击没有伤害：" + route + " S" + stage;
        return null;
    }

    /** 每次真实结算后恢复靶生命，避免提前击杀截断样本；过量伤害按靶的生命封顶。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent.Post event) {
        if (!ENABLED || event.getEntity() != dummy) return;
        if (measuring) {
            damageTotal += Math.min(dummy.getMaxHealth(), event.getNewDamage());
            hits++;
        }
        dummy.setHealth(dummy.getMaxHealth());
    }
}
