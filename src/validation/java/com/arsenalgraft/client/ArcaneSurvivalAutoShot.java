package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Stream;

/** 原样自然存档回投法衣与三术式，正常魔能、按键和 AI 共同守核并验证原实例保存。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArcaneSurvivalAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arcaneSurvivalShot");
    private static final String PREFIX = "arcaneSurvivalShot", WORLD = "conquest-natural-survival";
    private enum Step { BASELINE, SUPPLIES, STOW, BUY, PAID, UPGRADE, UPGRADED, READY, CHALLENGE, BATTLE, SAVE, REOPEN, FINISH }
    private static final Map<UUID, Integer> ORIGINAL = new LinkedHashMap<>();
    private static final Map<UUID, CompoundTag> ITEMS = new LinkedHashMap<>();
    private static final Map<String, UUID> ARTS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Long> RECEIPT = new LinkedHashMap<>();
    private static final Map<String, Integer> CASTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Set<UUID> OBSERVED = new HashSet<>();
    private static final Set<String> SHOTS = new HashSet<>();
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static Step step = Step.BASELINE, following;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout layout;
    private static volatile ConquestBattle battle;
    private static boolean requested, done, reopening;
    private static int ticks, next, began, selected, attacks, castAt, readyFrames, peakProjection;
    private static float worstHealth = 1;
    private static double arcaneDamage, minimumMana = Double.MAX_VALUE;
    private static ResourceLocation receiptChip;
    private static long chipsBefore, savedChips;
    private static int chipCost;
    private static String selection = "";

    private ArcaneSurvivalAutoShot() {}

    @SubscribeEvent public static void damage(LivingDamageEvent.Post event) {
        if (ENABLED && step == Step.BATTLE && event.getSource().getEntity() instanceof ServerPlayer
                && event.getEntity().getPersistentData().hasUUID("ConquestBattle")
                && event.getSource().is(ArsenalDamageTypes.ARCANE)) arcaneDamage += event.getNewDamage();
    }

    @SubscribeEvent public static void sample(PlayerTickEvent.Post event) {
        if (!ENABLED || step != Step.BATTLE || !(event.getEntity() instanceof ServerPlayer player)) return;
        minimumMana = Math.min(minimumMana, ArcaneEnergy.current(player));
        peakProjection = Math.max(peakProjection, player.serverLevel().getEntitiesOfClass(ArcaneIncarnationEntity.class,
                player.getBoundingBox().inflate(128), entity -> entity.ownerId().equals(player.getUUID())).size());
        for (var spell : player.serverLevel().getEntitiesOfClass(ArcaneSpellEntity.class, player.getBoundingBox().inflate(128))) {
            if (!spell.ownerId().equals(player.getUUID()) || !OBSERVED.add(spell.getUUID())) continue;
            String caster = spell.casterId().equals(player.getUUID()) ? "body_" : "projection_";
            CASTS.merge(caster + spell.spell().name(), 1, Integer::sum);
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 30000 || ticks - began > 12000) throw new IllegalStateException("自然魔法步骤超时 " + step);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false; mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; mc.options.pauseOnLostFocus = false;
                    mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
                    AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "缺少原样自然来源存档"));
                }
                return;
            }
            if (mc.getOverlay() != null || mc.screen != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("自然魔法身体死亡 " + step);
            if (step == Step.BATTLE) worstHealth = Math.min(worstHealth, mc.player.getHealth() / mc.player.getMaxHealth());
            if (!eat(mc)) {
                if (step == Step.BATTLE && battle != null && !battle.done()) {
                    attacks += FIGHTER.play(mc, layout, battle.fronts()[0], battle.prelude());
                    cast(mc);
                    battlePhotos(mc);
                } else ConquestPlayerPilot.release(mc);
            }
            if (ticks % 400 == 0) ArsenalGraft.LOGGER.info("[{}] step={} health={} manaMin={} casts={} position={}",
                    PREFIX, step, mc.player.getHealth(), minimumMana, CASTS, mc.player.position());
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 4; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 4);
            }
            if (ticks < next) return;
            switch (step) {
                case BASELINE -> server(mc, ArcaneSurvivalAutoShot::baseline, Step.SUPPLIES);
                case SUPPLIES -> server(mc, ArcaneSurvivalAutoShot::supplies, Step.STOW);
                case STOW -> server(mc, ArcaneSurvivalAutoShot::stow, Step.BUY);
                case BUY -> server(mc, player -> buy(player, ArcaneArtsScenario.INSTALL[selected], 1), Step.PAID);
                case PAID -> server(mc, player -> paid(player, ArcaneArtsScenario.INSTALL[selected], 1), Step.BUY);
                case UPGRADE -> server(mc, player -> buy(player, ArcaneArtsScenario.UPGRADE[selected], 2), Step.UPGRADED);
                case UPGRADED -> server(mc, player -> paid(player, ArcaneArtsScenario.UPGRADE[selected], 2), Step.UPGRADE);
                case READY -> server(mc, player -> {
                    if (player.getHealth() < player.getMaxHealth() * 0.95 || player.getFoodData().getFoodLevel() < 18) return "WAIT";
                    check("natural_mana", ArcaneEnergy.max(player) == 150 && player.getAttributeValue(ArcaneEnergy.ENERGY_REGEN) == 1,
                            "原生 100 魔能加法衣 50，默认回能；没有靶场容量或能量注入");
                    return null;
                }, Step.CHALLENGE);
                case CHALLENGE -> server(mc, player -> {
                    battle = ConquestRuntime.battle(player.getUUID());
                    if (battle == null) { action(ConquestActionPacket.Action.CHALLENGE, "", 0, 2); return "WAIT"; }
                    check("natural_challenge", battle.stage() == 2, "正常资格重放 S2，不再次领取首胜奖");
                    return null;
                }, Step.BATTLE);
                case BATTLE -> server(mc, player -> {
                    if (!battle.done()) return "WAIT";
                    check("natural_arcane_victory", battle.won() && arcaneDamage > 0,
                            "四件魔法身体重放 S2，用时 " + battle.elapsed() + " tick，核心 " + battle.integrity()
                                    + "，最低生命比例 " + worstHealth + "，实际术式总伤害 " + arcaneDamage + "，普通攻击 " + attacks);
                    check("natural_cast_contribution", CASTS.getOrDefault("body_CATACLYSM", 0) > 0
                                    && CASTS.keySet().stream().anyMatch(key -> key.endsWith("GRAVITY"))
                                    && CASTS.keySet().stream().anyMatch(key -> key.startsWith("projection_")),
                            "本体与法身实际生成术式 " + CASTS + "；伤害统计为共享归属的合计，不伪称逐施法者伤害");
                    check("natural_shared_pool", peakProjection == 1 && minimumMana < 100 && ArcaneEnergy.max(player) == 150,
                            "法身同时活动峰值 " + peakProjection + "，正常魔能池最低 " + minimumMana);
                    checkOriginals(player, "victory"); savedChips = available(player, "arsenalgraft:graft");
                    return null;
                }, Step.SAVE);
                case SAVE -> {
                    shot(mc, "natural_arcane_victory"); go(Step.REOPEN, 20); reopening = true;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case REOPEN -> server(mc, player -> {
                    checkOriginals(player, "reopened");
                    check("natural_saved_arts", ARTS.entrySet().stream().allMatch(entry -> {
                        var mod = installed(player, entry.getKey());
                        return mod != null && mod.getSlotId().equals(entry.getValue())
                                && mod.getLevel() == (entry.getKey().equals("arcane_mantle") ? 1 : 2);
                    }), "四件魔法原 UUID 与升级在真实关闭重开后保留");
                    check("natural_saved_payment", available(player, "arsenalgraft:graft") == savedChips,
                            "芯片余额重开不退款、不重扣");
                    check("natural_no_projection_copy", ArcaneRuntime.projection(player.getUUID()) == null
                            && ArcaneRuntime.activeSpells(player.getUUID()) == 0, "法身和活动术式不跨重开复制");
                    return null;
                }, Step.FINISH);
                case FINISH -> {
                    if (++readyFrames < 20) return;
                    shot(mc, "natural_arcane_restored");
                    AutoShotSupport.complete(mc, PREFIX, "从原样基因自然 S2 存档续接，保留原十一件身体和内部物品，"
                            + "法衣与三术式正式制造、术式二级付费升级，正常 150 魔能及回能下本体按键与 AI 法身共同守核，"
                            + "真实关闭重开保留原实例与余额。本轮证明 S2 回投，不替代空背包魔法开荒、S3–S6 或三路线总平衡。");
                    done = true; mc.stop();
                }
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static String baseline(ServerPlayer player) {
        if (player.tickCount < 80) return "WAIT";
        var dimension = ConquestSavedData.get(player.server).dimension(player.level().dimension().location());
        var core = ConquestRuntime.core(player);
        check("natural_source", player.gameMode.isSurvival() && !player.getAbilities().instabuild
                        && dimension.stage() == 2 && dimension.qualified(player.getUUID()) && core != null && core.ready(),
                "原样自然 S2 保存；没有注入资源、资格、生命、位置或地形");
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Stream.concat(data.getAllModifications().stream(), data.getStoredModifications().stream()).forEach(mod -> {
            ORIGINAL.put(mod.getSlotId(), mod.getLevel());
            var inventory = mod.getComponent("inventory");
            if (inventory != null) ITEMS.put(mod.getSlotId(), inventory.serializeNBT(player.registryAccess()).copy());
        });
        check("natural_original_build", ORIGINAL.size() == 11, "原七件机械与四件基因均存在，保留全部原实例");
        layout = core.layout();
        return null;
    }

    private static String supplies(ServerPlayer player) {
        if (!craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 24)
                || !craft(player, "iron_sword", "iron_sword", 3)
                || !craft(player, "cooked_beef", "cooked_beef", 32)) return "WAIT";
        for (var item : new net.minecraft.world.item.Item[]{Items.COOKED_BEEF, Items.IRON_SWORD}) {
            int required = item == Items.COOKED_BEEF ? 32 : 3;
            long current = ConquestSurvivalAutoShot.inventory(player, item);
            if (current >= required) continue;
            action(ConquestActionPacket.Action.WITHDRAW, BuiltInRegistries.ITEM.getKey(item).toString(), required - current, 0);
            return "WAIT";
        }
        check("natural_supplies", true, "已有原料正常加工与提取芯片、铁剑和熟牛肉");
        return null;
    }

    private static String stow(ServerPlayer player) {
        var mods = ModificationRegistry.getPlayerModifications(player);
        if (!mods.isEmpty()) {
            UUID id = mods.iterator().next().getSlotId();
            Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(ModificationActionPacket.uninstall(id.toString())));
            return "WAIT";
        }
        check("natural_stow", player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getStoredModifications().size() == 11,
                "正常卸载四件基因，原十一件全部入库");
        return null;
    }

    private static String buy(ServerPlayer player, String name, int level) {
        var template = ModificationRegistry.getTemplate(id(name));
        var price = level == 1 ? template.getRequirements() : template.getLevelable().requirementsFor(level);
        RECEIPT.clear();
        for (var cost : price) {
            long available = ConquestCrafting.available(player, cost.itemId());
            check("source_" + name + "_" + level + "_" + cost.itemId(), available >= cost.count(),
                    "自然余额 " + available + "，报价 " + cost.count());
            RECEIPT.put(cost.itemId(), available);
        }
        receiptChip = BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, level).item());
        chipsBefore = ConquestCrafting.available(player, receiptChip);
        chipCost = level == 1 ? template.getChipCost() : template.getLevelable().upgradeChipCost(template.getChipCost(), level);
        check("chip_source_" + name + "_" + level, chipsBefore >= chipCost, "正常加工芯片余额 " + chipsBefore + "，成本 " + chipCost);
        Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(level == 1
                ? ModificationActionPacket.install(id(name)) : ModificationActionPacket.upgrade(ARTS.get(name).toString())));
        return null;
    }

    private static String paid(ServerPlayer player, String name, int level) {
        var mod = installed(player, name);
        if (mod == null || mod.getLevel() != level) return "WAIT";
        UUID original = ARTS.putIfAbsent(name, mod.getSlotId());
        check("paid_" + name + "_" + level, (original == null || original.equals(mod.getSlotId()))
                        && chipsBefore - ConquestCrafting.available(player, receiptChip) == chipCost,
                "正式付款扣除芯片 " + chipCost + "，升级沿用原实例");
        RECEIPT.forEach((resource, before) -> check("debit_" + name + "_" + level + "_" + resource,
                ConquestCrafting.available(player, resource) < before,
                "材料余额 " + before + " → " + ConquestCrafting.available(player, resource) + "；付款期间正常扫荡"));
        if (++selected == (level == 1 ? ArcaneArtsScenario.INSTALL.length : ArcaneArtsScenario.UPGRADE.length)) {
            selected = 0; following = level == 1 ? Step.UPGRADE : Step.READY;
        }
        return null;
    }

    private static void checkOriginals(ServerPlayer player, String phase) {
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        check("original_instances_" + phase, data.getStoredModifications().size() == 11 && data.getAllModifications().size() == 4
                && ORIGINAL.entrySet().stream().allMatch(entry -> data.getOwnedModification(entry.getKey()) != null
                && data.getOwnedModification(entry.getKey()).getLevel() == entry.getValue()), "原十一件仓库实例、等级及四件新身体保持唯一");
        check("original_items_" + phase, ITEMS.entrySet().stream().allMatch(entry -> entry.getValue().equals(
                data.getOwnedModification(entry.getKey()).getComponent("inventory").serializeNBT(player.registryAccess()))),
                "原机械身体内的真实物品及数据组件保持");
    }

    private static void cast(Minecraft mc) {
        var projection = mc.level.getEntitiesOfClass(ArcaneIncarnationEntity.class, mc.player.getBoundingBox().inflate(128),
                entity -> entity.ownerId().equals(mc.player.getUUID()));
        ArcaneArtComponent.Kind kind = projection.isEmpty() ? ArcaneArtComponent.Kind.INCARNATION
                : ticks % 320 < 160 ? ArcaneArtComponent.Kind.CATACLYSM : ArcaneArtComponent.Kind.GRAVITY;
        LivingEntity target = null;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || !living.hasCustomName()
                    || !mc.player.hasLineOfSight(living) || mc.player.distanceToSqr(living) > 40 * 40) continue;
            String name = living.getCustomName().getString();
            if (!name.startsWith("维度反抗") && !name.startsWith("反抗精英") && !name.startsWith("维度首领")
                    && !name.startsWith("Dimension ") && !name.startsWith("Resistance ")) continue;
            if (target == null || mc.player.distanceToSqr(living) < mc.player.distanceToSqr(target)) target = living;
        }
        if (target == null && kind != ArcaneArtComponent.Kind.INCARNATION) return;
        var entry = ArcaneArts.entries(mc.player).stream().filter(value -> value.art().kind() == kind).findFirst().orElse(null);
        if (entry == null) return;
        if (!selection.equals(entry.key())) {
            selection = entry.key(); PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, selection));
            castAt = ticks + 6; return;
        }
        if (target != null) ConquestSurvivalPilot.look(mc, target.getBoundingBox().getCenter());
        if (ticks < castAt || !entry.art().ready()) return;
        mc.options.keyShift.setDown(false); KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey()); castAt = ticks + 20;
    }

    private static void battlePhotos(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof ArcaneSpellEntity spell
                && spell.age() >= spell.spell().windup() + 2 && spell.age() < spell.spell().lifetime() - 4) {
            String name = "natural_arcane_" + spell.spell().name().toLowerCase(java.util.Locale.ROOT);
            if (SHOTS.add(name)) shot(mc, name);
        }
    }

    private static boolean eat(Minecraft mc) {
        if (mc.player.isUsingItem()) return true;
        mc.options.keyUse.setDown(false);
        if (mc.player.getFoodData().getFoodLevel() >= 18 || !ConquestSurvivalPilot.select(mc, Items.COOKED_BEEF)) return false;
        ConquestPlayerPilot.release(mc); mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.options.keyUse.setDown(true); return true;
    }

    private static boolean craft(ServerPlayer player, String recipe, String item, long count) {
        long current = available(player, item);
        if (current >= count) return true;
        var value = ConquestCrafting.recipe(vanilla(recipe));
        if (value == null) throw new IllegalStateException("加工目录缺失 " + recipe);
        long batches = (count - current + value.count() - 1) / value.count();
        if (value.costs(player, batches) == null) throw new IllegalStateException("真实原料不足以加工 " + recipe);
        action(ConquestActionPacket.Action.CRAFT, vanilla(recipe).toString(), batches, 0); return false;
    }

    private static InstalledModification installed(ServerPlayer player, String name) { return ModificationRegistry.getPlayerModifications(player).stream().filter(mod -> mod.getTemplateId().equals(id(name))).findFirst().orElse(null); }
    private static long available(ServerPlayer player, String item) { return ConquestCrafting.available(player, vanilla(item)); }
    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name); }
    private static ResourceLocation vanilla(String name) { return ResourceLocation.parse(name.contains(":") ? name : "minecraft:" + name); }
    private static void action(ConquestActionPacket.Action action, String item, long amount, int value) { Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ConquestActionPacket(action, value, new UUID(0, 0), item, amount, UUID.randomUUID()))); }
    private static void check(String name, boolean value, String detail) { AutoShotSupport.check(PREFIX, name, value, detail); if (!value) throw new IllegalStateException(name + ": " + detail); }
    private static void shot(Minecraft mc, String name) { mc.gui.getChat().clearMessages(false); AutoShotSupport.grab(mc, PREFIX, name); }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, Step after) { following = after; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(Step value, int delay) { step = value; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String reason) { done = true; ConquestPlayerPilot.release(mc); shot(mc, "natural_arcane_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop); }
}
