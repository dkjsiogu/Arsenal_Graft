package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.TargetScope;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.panel.OverviewPanel;
import com.arsenalgraft.combat.CombatIntelligenceController;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.item.SealedGraftPodItem;
import com.arsenalgraft.network.AutoAttackPacket;
import com.arsenalgraft.network.CombatModePacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.ModificationDataSync;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 手术台整件拆装与索敌范围的实机闭环:正式包、真实方块右键、终端按钮和真实生物掉血。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GraftSafetyAutoShot {
    static final String PREFIX = "graftSafetyShot", WORLD = "graft-safety";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.graftSafetyShot");
    private static final BlockPos FLOOR = new BlockPos(0, 100, 0);
    private static final BlockPos TABLE = FLOOR.offset(2, 1, 0);
    private static final int ATTACK_TICKS = 80;
    private static final float DUMMY_HEALTH = 200.0F;

    private static boolean requested, done;
    private static int ticks, phase, began, next;
    private static CompletableFuture<String> pending;
    private static volatile UUID instance;
    private static final List<UUID> DUMMIES = new ArrayList<>();

    private GraftSafetyAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > 12000 || ticks - began > 900) throw new IllegalStateException("拆装与索敌验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    mc.options.pauseOnLostFocus = false;
                    AutoShotSupport.configureGuiScale(mc);
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join();
                pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if (result != null) throw new IllegalStateException(result);
                advance(20);
            }
            if (ticks < next) return;
            step(mc);
        } catch (Throwable error) {
            fail(mc, error.toString());
        }
    }

    private static void step(Minecraft mc) {
        switch (phase) {
            case 0 -> server(mc, GraftSafetyAutoShot::prepare);
            case 1 -> { PacketDistributor.sendToServer(ModificationActionPacket.extractPod(instance.toString())); advance(20); }
            case 2 -> server(mc, player -> inPod(player, "pod_keeps_whole_instance", "正式拆舱包后实例整件在手上的培养舱里，身上与工坊都不再保留"));
            case 3 -> { PacketDistributor.sendToServer(ModificationActionPacket.extractPod(instance.toString())); advance(20); }
            case 4 -> server(mc, player -> inPod(player, "repeat_request_adds_nothing", "对同一实例重复发拆舱包，仍只有一枚装有它的舱"));
            case 5 -> { useTable(mc); advance(20); }
            case 6 -> server(mc, GraftSafetyAutoShot::implanted);
            case 7 -> server(mc, player -> { stand(player); return null; });
            case 8 -> { mc.options.keyShift.setDown(true); advance(10); }
            case 9 -> { useTable(mc); advance(20); }
            case 10 -> {
                mc.options.keyShift.setDown(false);
                require("sneak_opens_overview", mc.screen instanceof ArsenalTerminalScreen terminal
                        && terminal.activePanel() instanceof OverviewPanel, "潜行空手右键手术台打开概览页挑选要拆的件");
                advance(5);
            }
            case 11 -> server(mc, player -> {
                require("sneak_creates_no_pod", pods(player).isEmpty() && owned(player).getModification(instance) != null,
                        "只打开页面：没有凭空生成培养舱，改造仍在身上");
                player.getInventory().setItem(1, new ItemStack(ArsenalGraft.SEALED_GRAFT_POD.get()));
                return null;
            });
            case 12 -> {
                if (!(mc.screen instanceof ArsenalTerminalScreen terminal)
                        || !(terminal.activePanel() instanceof OverviewPanel panel)) return;
                panel.selectFirstInstalledForValidation();
                advance(30);
            }
            case 13 -> {
                AutoShotSupport.grab(mc, PREFIX, "graft_overview_pod_button");
                if (!click(mc, Component.translatable("gui.arsenalgraft.overview.to_pod").getString())) return;
                advance(20);
            }
            case 14 -> server(mc, player -> inPod(player, "overview_button_extracts", "概览页「拆入培养舱」按钮把选中件整件搬进舱"));
            case 15 -> { mc.setScreen(null); server(mc, GraftSafetyAutoShot::armForCombat); }
            case 16 -> attack(mc);
            case 17 -> server(mc, player -> {
                require("conquest_units_always_hostile", hurt(player, 3),
                        "带镇守标记、没来找玩家的僵尸猪灵在默认范围下照样被打");
                if (player.serverLevel().getEntity(DUMMIES.get(3)) instanceof Mob conquest) conquest.discard();
                return scope(player, TargetScope.HOSTILE, true, false, "hostiles_only_by_default",
                        "默认范围下按住攻击：僵尸掉血，村民与没激怒的末影人毫发无伤");
            });
            case 18 -> { PacketDistributor.sendToServer(new CombatModePacket(CombatModePacket.Change.SCOPE)); advance(20); }
            case 19 -> server(mc, player -> { heal(player); return null; });
            case 20 -> attack(mc);
            case 21 -> server(mc, player -> scope(player, TargetScope.NEUTRAL, true, true, "neutrals_after_opt_in",
                    "切到包含中立后同样的攻击才打到村民和末影人"));
            default -> {
                AutoShotSupport.complete(mc, PREFIX, "隔离生存平台：正式拆舱包、真实右键手术台植入与潜行打开、概览按钮拆舱、"
                        + "正式索敌包与范围切换对三种生物的真实掉血。生物关闭 AI，不覆盖玩家间 PvP。");
                done = true;
                mc.stop();
            }
        }
    }

    private static String prepare(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.setDayTime(18000);
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                level.setBlockAndUpdate(FLOOR.offset(x, 0, z), Blocks.SMOOTH_STONE.defaultBlockState());
                for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(FLOOR.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(TABLE, ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get().defaultBlockState());
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
        player.getInventory().setItem(0, new ItemStack(ArsenalGraft.SEALED_GRAFT_POD.get()));
        owned(player).clearAllModifications(player);
        instance = arm(player, new ItemStack(Items.DIAMOND_SWORD)).getSlotId();
        stand(player);
        ModificationDataSync.sync(player, "拆装验收夹具");
        return null;
    }

    private static void stand(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), FLOOR.getX() + 0.5, FLOOR.getY() + 1, FLOOR.getZ() + 0.5, -90.0F, 30.0F);
        player.setDeltaMovement(Vec3.ZERO);
        player.setHealth(player.getMaxHealth());
    }

    private static InstalledModification arm(ServerPlayer player, ItemStack weapon) {
        InstalledModification mod = ModificationRegistry.grantModification(player, id("reinforced_arm"));
        if (mod == null) throw new IllegalStateException("强化手臂安装失败");
        for (var component : mod.getComponents().values()) {
            if (component instanceof InventoryComponent inventory) inventory.setItem(0, weapon.copy());
        }
        ModificationDataSync.sync(player, "拆装验收配武器");
        return mod;
    }

    private static String inPod(ServerPlayer player, String name, String detail) {
        PlayerModificationData data = owned(player);
        List<ItemStack> filled = pods(player).stream().filter(SealedGraftPodItem::isFilled).toList();
        if (filled.isEmpty()) return "WAIT";
        InstalledModification carried = SealedGraftPodItem.instance(filled.getFirst(), player.registryAccess());
        require(name, filled.size() == 1 && carried != null && carried.getSlotId().equals(instance)
                && hasSword(carried) && data.getOwnedModification(instance) == null, detail);
        return null;
    }

    private static String implanted(ServerPlayer player) {
        InstalledModification mod = owned(player).getModification(instance);
        if (mod == null) return "WAIT";
        require("pod_implant_same_instance", hasSword(mod) && pods(player).isEmpty()
                        && owned(player).getStoredModifications().isEmpty() && owned(player).getAllModifications().size() == 1,
                "持舱右键手术台装回的是同一实例，武器还在，舱被消耗，没有第二份");
        return null;
    }

    private static String armForCombat(ServerPlayer player) {
        PlayerModificationData data = owned(player);
        data.clearAllModifications(player);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        arm(player, new ItemStack(Items.DIAMOND_SWORD));
        arm(player, new ItemStack(Items.DIAMOND_SWORD));
        if (ModificationRegistry.grantModification(player, id("combat_intelligence")) == null) return "战斗直觉安装失败";
        ModificationDataSync.sync(player, "索敌验收夹具");
        player.serverLevel().setBlockAndUpdate(TABLE, Blocks.AIR.defaultBlockState());
        stand(player);
        DUMMIES.clear();
        dummy(player, EntityType.ZOMBIE, 0.5, 3.0);
        dummy(player, EntityType.VILLAGER, -2.0, 1.5);
        dummy(player, EntityType.ENDERMAN, 0.5, -2.5);
        dummy(player, EntityType.ZOMBIFIED_PIGLIN, 2.5, 1.0).addTag(ConquestBattle.ENTITY_TAG);
        return null;
    }

    private static Mob dummy(ServerPlayer player, EntityType<? extends Mob> type, double dx, double dz) {
        Mob mob = type.create(player.serverLevel());
        if (mob == null) throw new IllegalStateException("靶子生成失败 " + type);
        mob.setPos(FLOOR.getX() + 0.5 + dx, FLOOR.getY() + 1, FLOOR.getZ() + 0.5 + dz);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(DUMMY_HEALTH);
        mob.setHealth(DUMMY_HEALTH);
        player.serverLevel().addFreshEntity(mob);
        DUMMIES.add(mob.getUUID());
        return mob;
    }

    private static void heal(ServerPlayer player) {
        for (UUID uuid : DUMMIES.subList(0, 3)) {
            if (player.serverLevel().getEntity(uuid) instanceof Mob mob) mob.setHealth(DUMMY_HEALTH);
        }
    }

    private static boolean hurt(ServerPlayer player, int index) {
        return !(player.serverLevel().getEntity(DUMMIES.get(index)) instanceof Mob mob) || mob.getHealth() < DUMMY_HEALTH;
    }

    private static String scope(ServerPlayer player, TargetScope expected, boolean zombie, boolean others, String name, String detail) {
        var chip = CombatIntelligenceController.findAutoAttackComponent(player);
        require(name, chip != null && chip.getTargetScope() == expected && hurt(player, 0) == zombie
                        && hurt(player, 1) == others && hurt(player, 2) == others,
                detail + "（范围 " + (chip == null ? "无" : chip.getTargetScope())
                        + "，僵尸/村民/末影人受伤 " + hurt(player, 0) + "/" + hurt(player, 1) + "/" + hurt(player, 2) + "）");
        return null;
    }

    private static void attack(Minecraft mc) {
        int elapsed = ticks - began;
        if (elapsed < ATTACK_TICKS) {
            PacketDistributor.sendToServer(AutoAttackPacket.create(-1, true, false, false));
            return;
        }
        PacketDistributor.sendToServer(AutoAttackPacket.createRelease());
        advance(20);
    }

    private static void useTable(Minecraft mc) {
        mc.setScreen(null);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(TABLE), Direction.UP, TABLE, false));
    }

    private static boolean click(Minecraft mc, String label) {
        if (mc.screen == null) return false;
        for (var child : mc.screen.children()) {
            if (child instanceof Button button && button.visible && button.active && button.getMessage().getString().equals(label)) {
                mc.screen.mouseClicked(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, 0);
                return true;
            }
        }
        return false;
    }

    private static PlayerModificationData owned(ServerPlayer player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
    }

    private static List<ItemStack> pods(ServerPlayer player) {
        return player.getInventory().items.stream().filter(stack -> stack.getItem() instanceof SealedGraftPodItem).toList();
    }

    private static boolean hasSword(InstalledModification mod) {
        return mod.getComponents().values().stream().anyMatch(component -> component instanceof InventoryComponent inventory
                && inventory.getItem(0).is(Items.DIAMOND_SWORD));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action) {
        pending = AutoShotSupport.runOnServer(mc, action);
    }

    private static void advance(int delay) {
        phase++;
        next = ticks + delay;
        began = next;
    }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        mc.options.keyShift.setDown(false);
        AutoShotSupport.grab(mc, PREFIX, "graft_safety_failure");
        AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
