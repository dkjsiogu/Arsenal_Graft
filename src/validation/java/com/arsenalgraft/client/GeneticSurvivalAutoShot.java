package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 原样自然 S2 存档回投基因身体、真实飞回核心并重放镇守，不注入库存、伤害、位置或进度。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GeneticSurvivalAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.geneticSurvivalShot");
    private static final String PREFIX = "geneticSurvivalShot", WORLD = "conquest-natural-survival";
    private enum Step { BASELINE, SUPPLIES, STOW, BUY, PAID, UPGRADE, UPGRADED, FLY, ARRIVED, CHALLENGE, BATTLE, SAVE, REOPEN, FINISH }
    private static final Set<UUID> ORIGINAL = new LinkedHashSet<>();
    private static final Map<String, UUID> GENES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Long> RECEIPT = new LinkedHashMap<>();
    private static final ConquestPlayerPilot FIGHTER = new ConquestPlayerPilot();
    private static Step step = Step.BASELINE, following;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout layout;
    private static volatile ConquestBattle battle;
    private static boolean requested, done, reopening;
    private static int ticks, next, began, selected, jumpTick, readyFrames, attacks;
    private static float worstHealth = 1;
    private static double geneDamage;
    private static ResourceLocation receiptChip;
    private static long chipsBefore, savedChips;
    private static int chipCost;

    private GeneticSurvivalAutoShot() {}

    @SubscribeEvent public static void damage(LivingDamageEvent.Post event) {
        if (ENABLED && step == Step.BATTLE && event.getSource().getEntity() instanceof ServerPlayer
                && event.getSource().is(ArsenalDamageTypes.FLESH)) geneDamage += event.getNewDamage();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 30000 || ticks - began > 12000) throw new IllegalStateException("自然基因步骤超时 " + step);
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
            if (!mc.player.isAlive()) throw new IllegalStateException("自然基因身体死亡 " + step);
            worstHealth = Math.min(worstHealth, mc.player.getHealth() / mc.player.getMaxHealth());
            if (!eat(mc)) {
                if (step == Step.FLY || step == Step.ARRIVED) fly(mc);
                else if (step == Step.BATTLE && battle != null && !battle.done())
                    attacks += FIGHTER.play(mc, layout, battle.fronts()[0], battle.prelude());
                else ConquestPlayerPilot.release(mc);
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 4; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, 4);
            }
            if (ticks < next) return;
            switch (step) {
                case BASELINE -> server(mc, GeneticSurvivalAutoShot::baseline, Step.SUPPLIES);
                case SUPPLIES -> server(mc, GeneticSurvivalAutoShot::supplies, Step.STOW);
                case STOW -> server(mc, GeneticSurvivalAutoShot::stow, Step.BUY);
                case BUY -> server(mc, player -> buy(player, GeneticScenario.INSTALL[selected], 1), Step.PAID);
                case PAID -> server(mc, player -> paid(player, GeneticScenario.INSTALL[selected], 1), Step.BUY);
                case UPGRADE -> server(mc, player -> buy(player, GeneticScenario.UPGRADE[selected], 2), Step.UPGRADED);
                case UPGRADED -> server(mc, player -> paid(player, GeneticScenario.UPGRADE[selected], 2), Step.UPGRADE);
                case FLY -> { shot(mc, "natural_genetic_reinvested"); jumpTick = ticks; go(Step.ARRIVED, 4); }
                case ARRIVED -> server(mc, player -> {
                    if (!player.onGround() || player.position().distanceToSqr(layout.arrival(0)) > 9) return "WAIT";
                    check("natural_flight", player.gameMode.isSurvival() && !player.getAbilities().mayfly
                            && gene(player, GeneticScenario.INERTIA).debt() > 0, "用付费二级器官真实飞回原核心，没有设置玩家位置");
                    return null;
                }, Step.CHALLENGE);
                case CHALLENGE -> server(mc, player -> {
                    battle = ConquestRuntime.battle(player.getUUID());
                    if (battle == null) { action(ConquestActionPacket.Action.CHALLENGE, "", 0, 2); return "WAIT"; }
                    check("natural_challenge", battle.stage() == 2, "沿用真实 S2 资格重放镇守，不再次领取首胜奖");
                    return null;
                }, Step.BATTLE);
                case BATTLE -> server(mc, player -> {
                    if (!battle.done()) return "WAIT";
                    check("natural_gene_victory", battle.won() && attacks > 0 && geneDamage > 0,
                            "纯基因四件组合守住原核心，普通攻击 " + attacks + " 次，真实基因伤害 " + geneDamage
                                    + "，用时 " + battle.elapsed() + " tick，核心 " + battle.integrity() + "，最低生命比例 " + worstHealth);
                    check("natural_no_legacy_dependency", ModificationRegistry.getPlayerModifications(player).size() == 4,
                            "机械臂、疤骨和原动力链均入库，本轮不依赖旧身体输出或防御");
                    savedChips = available(player, "arsenalgraft:graft");
                    return null;
                }, Step.SAVE);
                case SAVE -> {
                    shot(mc, "natural_genetic_victory"); go(Step.REOPEN, 20); reopening = true;
                    mc.level.disconnect(); mc.disconnect(new TitleScreen());
                }
                case REOPEN -> server(mc, player -> {
                    var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                    check("natural_saved_originals", ORIGINAL.stream().allMatch(id -> data.getOwnedModification(id) != null)
                                    && data.getStoredModifications().size() == ORIGINAL.size(), "原七件身体仍各自唯一保存在仓库");
                    check("natural_saved_genes", GENES.entrySet().stream().allMatch(entry -> {
                        var mod = installed(player, entry.getKey());
                        return mod != null && mod.getSlotId().equals(entry.getValue())
                                && mod.getLevel() == (entry.getKey().equals("adaptive_epidermis") ? 1 : 2);
                    }), "基因原实例及升级均在真实关闭重开后保留");
                    check("natural_saved_payment", available(player, "arsenalgraft:graft") == savedChips,
                            "无自动产出的芯片余额保存正确，重开不退款或重扣");
                    return null;
                }, Step.FINISH);
                case FINISH -> {
                    if (++readyFrames < 20) return;
                    shot(mc, "natural_genetic_restored");
                    AutoShotSupport.complete(mc, PREFIX, "从原样自然 S2 首胜存档续接，以既有合法材料加工芯片和补给，"
                            + "原七件身体入库、四件基因正式制造及三件升二级、真实飞回核心、纯基因 S2 重放获胜和保存重开。"
                            + "本轮不单独证明空背包起步或 S3–S6，需与原始来源链和后续总验收联合解读。");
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
                "续接原样自然 S2 获胜存档；不添加资格、资源、实体或方块夹具");
        ModificationRegistry.getPlayerModifications(player).forEach(mod -> ORIGINAL.add(mod.getSlotId()));
        check("natural_original_build", ORIGINAL.size() == 7, "来源仍是七件自然付费的机械开荒身体");
        layout = core.layout();
        return null;
    }

    private static String supplies(ServerPlayer player) {
        if (!craft(player, "oak_planks", "oak_planks", 32) || !craft(player, "stick", "stick", 16)
                || !craft(player, "arsenalgraft:graft", "arsenalgraft:graft", 24)
                || !craft(player, "iron_sword", "iron_sword", 3)
                || !craft(player, "cooked_beef", "cooked_beef", 16)) return "WAIT";
        if (ConquestSurvivalAutoShot.inventory(player, Items.COOKED_BEEF) < 16) {
            action(ConquestActionPacket.Action.WITHDRAW, "minecraft:cooked_beef", 16 - ConquestSurvivalAutoShot.inventory(player, Items.COOKED_BEEF), 0);
            return "WAIT";
        }
        if (ConquestSurvivalAutoShot.inventory(player, Items.IRON_SWORD) < 3) {
            action(ConquestActionPacket.Action.WITHDRAW, "minecraft:iron_sword", 3 - ConquestSurvivalAutoShot.inventory(player, Items.IRON_SWORD), 0);
            return "WAIT";
        }
        check("natural_supplies", true, "以已有木材、铁锭、生肉和燃料正常加工并提取芯片、铁剑与熟牛肉");
        return null;
    }

    private static String stow(ServerPlayer player) {
        var mods = ModificationRegistry.getPlayerModifications(player);
        if (!mods.isEmpty()) {
            UUID id = mods.iterator().next().getSlotId();
            Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(ModificationActionPacket.uninstall(id.toString())));
            return "WAIT";
        }
        check("natural_stow", ORIGINAL.stream().allMatch(id -> player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(id) != null),
                "正常卸载七件原身体，保留原实例和其中的武器");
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
        check("chip_source_" + name + "_" + level, chipsBefore >= chipCost, "芯片来自正常加工，余额 " + chipsBefore + "，成本 " + chipCost);
        UUID original = GENES.get(name);
        Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(level == 1
                ? ModificationActionPacket.install(id(name)) : ModificationActionPacket.upgrade(original.toString())));
        return null;
    }

    private static String paid(ServerPlayer player, String name, int level) {
        var mod = installed(player, name);
        if (mod == null || mod.getLevel() != level) return "WAIT";
        UUID original = GENES.putIfAbsent(name, mod.getSlotId());
        check("paid_" + name + "_" + level, (original == null || original.equals(mod.getSlotId()))
                        && chipsBefore - ConquestCrafting.available(player, receiptChip) == chipCost,
                "正式付款扣除芯片 " + chipCost + "，升级沿用原实例");
        RECEIPT.forEach((resource, before) -> check("debit_" + name + "_" + level + "_" + resource,
                ConquestCrafting.available(player, resource) < before,
                "材料余额 " + before + " → " + ConquestCrafting.available(player, resource) + "；扫荡在付款期间正常继续"));
        selected++;
        if (selected == (level == 1 ? GeneticScenario.INSTALL.length : GeneticScenario.UPGRADE.length)) {
            selected = 0; following = level == 1 ? Step.UPGRADE : Step.FLY;
        }
        return null;
    }

    private static boolean craft(ServerPlayer player, String recipe, String item, long count) {
        long current = available(player, item);
        if (current >= count) return true;
        var value = ConquestCrafting.recipe(vanilla(recipe));
        if (value == null) throw new IllegalStateException("加工目录缺失 " + recipe);
        long batches = (count - current + value.count() - 1) / value.count();
        if (value.costs(player, batches) == null) throw new IllegalStateException("真实原料不足以加工 " + recipe);
        action(ConquestActionPacket.Action.CRAFT, vanilla(recipe).toString(), batches, 0);
        return false;
    }

    private static void fly(Minecraft mc) {
        ConquestPlayerPilot.release(mc); mc.mouseHandler.grabMouse();
        if (mc.player.onGround() && mc.player.position().distanceToSqr(layout.arrival(0)) < 9) return;
        if (!mc.player.getAbilities().flying) {
            int pulse = (ticks - jumpTick) % 30;
            mc.options.keyJump.setDown(pulse >= 2 && pulse < 4 || pulse >= 6 && pulse < 8);
            return;
        }
        Vec3 arrival = layout.arrival(0), offset = arrival.subtract(mc.player.position());
        if (offset.horizontalDistance() > 2.5) {
            ConquestSurvivalPilot.look(mc, arrival.add(0, 5 + mc.player.getEyeHeight(), 0));
            mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true);
            mc.options.keyJump.setDown(mc.player.horizontalCollision);
        } else {
            mc.options.keyShift.setDown(true);
            mc.options.keyJump.setDown(mc.player.getY() < arrival.y + 0.5);
        }
    }

    private static boolean eat(Minecraft mc) {
        if (mc.player.isUsingItem()) return true;
        mc.options.keyUse.setDown(false);
        if (mc.player.getFoodData().getFoodLevel() >= 16 || !ConquestSurvivalPilot.select(mc, Items.COOKED_BEEF)) return false;
        ConquestPlayerPilot.release(mc); mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.options.keyUse.setDown(true); return true;
    }

    private static InstalledModification installed(ServerPlayer player, String name) {
        return ModificationRegistry.getPlayerModifications(player).stream().filter(mod -> mod.getTemplateId().equals(id(name))).findFirst().orElse(null);
    }
    private static GeneticComponent gene(ServerPlayer player, String name) { return (GeneticComponent) installed(player, name).getComponent(GeneticComponent.TYPE); }
    private static long available(ServerPlayer player, String item) { return ConquestCrafting.available(player, vanilla(item)); }
    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name); }
    private static ResourceLocation vanilla(String name) { return ResourceLocation.parse(name.contains(":") ? name : "minecraft:" + name); }
    private static void action(ConquestActionPacket.Action action, String item, long amount, int value) {
        Minecraft.getInstance().execute(() -> PacketDistributor.sendToServer(new ConquestActionPacket(action, value, new UUID(0, 0), item, amount, UUID.randomUUID())));
    }
    private static void check(String name, boolean value, String detail) { AutoShotSupport.check(PREFIX, name, value, detail); if (!value) throw new IllegalStateException(name + ": " + detail); }
    private static void shot(Minecraft mc, String name) { mc.gui.getChat().clearMessages(false); AutoShotSupport.grab(mc, PREFIX, name); }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, Step after) { following = after; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(Step nextStep, int delay) { step = nextStep; began = ticks; next = ticks + delay; }
    private static void fail(Minecraft mc, String reason) { done = true; ConquestPlayerPilot.release(mc); shot(mc, "natural_genetic_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop); }
}
