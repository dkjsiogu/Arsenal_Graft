package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.OpeningJourneyScreen;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.client.guidance.OpeningCatalog;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 实机首章。夹具只准备原料、穿戴、矿田、施工场地及区间转场。两次手术、施工、战斗和回投均走真实入口。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class OpeningJourneyAutoShot {
    private static final String PREFIX = "openingJourneyShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft." + PREFIX);
    private static final String ROUTE = System.getProperty("arsenalgraft.openingRoute", "flesh").toLowerCase(Locale.ROOT);
    private static final String FIRST = switch (ROUTE) {
        case "flesh" -> "adaptive_epidermis";
        case "magic" -> "arcane_mantle";
        default -> "ironhide_plating";
    };
    private static final String PROTOTYPE = switch (ROUTE) {
        case "flesh" -> "inertial_control";
        case "magic" -> "cataclysm_conduit";
        default -> "mechanical_arm";
    };
    private static final String REWARD = switch (ROUTE) {
        case "flesh" -> PROTOTYPE;
        case "magic" -> "gravitic_lattice";
        default -> "combat_intelligence";
    };
    private static final BlockPos BASE = new BlockPos(8, 164, 88);
    private static final BlockPos SITE = new BlockPos(8, 164, 8);
    private static final UUID PRESS = UUID.randomUUID();
    private static final ConquestPlayerPilot PILOT = new ConquestPlayerPilot();
    private static int tick, phase, since, next, heldAt, attacks, castAt, crouchTicks;
    private static boolean started, done, selecting, shot, sawBlocker;
    private static String rewardedInstance;
    private static CompletableFuture<String> pending;
    private static volatile CoreLayout layout;
    private static volatile UUID coreId;
    private static volatile ConquestBattle battle;
    private static volatile int front, prelude;
    private static volatile long beforeIron;
    private static LivingEntity trainingTarget;
    private static float initialTargetHealth;

    private OpeningJourneyAutoShot() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }

    private static void check(String name, boolean pass, String detail) {
        AutoShotSupport.check(PREFIX, name, pass, ROUTE + " · " + detail);
        if (!pass) throw new IllegalStateException(name + " · " + detail);
    }

    private static void advance(int wait) {
        phase++;
        since = tick;
        next = tick + wait;
        ArsenalGraft.LOGGER.info("[{}] {} phase {} tick {}", PREFIX, ROUTE, phase, tick);
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action) {
        pending = AutoShotSupport.runOnServer(mc, action);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        tick++;
        try {
            if (tick > 26000 || (phase != 0 && tick - since > (phase == 20 ? 8000 : phase == 18 ? 6000 : 1250))) {
                throw new IllegalStateException("timeout " + phase + ", screen=" + mc.screen + ", pos="
                        + (mc.player == null ? "-" : mc.player.position()) + ", " + GuidedObjectives.currentTitle());
            }
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!started && mc.screen instanceof TitleScreen) {
                    if (Boolean.getBoolean("arsenalgraft.openingChinese")
                            && !"zh_cn".equals(mc.getLanguageManager().getSelected())) {
                        mc.getLanguageManager().setSelected("zh_cn");
                        mc.options.languageCode = "zh_cn";
                        mc.reloadResourcePacks();
                        return;
                    }
                    started = true;
                    String world = PREFIX + "-" + ROUTE;
                    mc.options.pauseOnLostFocus = false;
                    mc.options.renderDistance().set(6);
                    mc.options.simulationDistance().set(5);
                    AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                                    false, Difficulty.NORMAL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(0, true, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
                }
                return;
            }
            if (mc.getOverlay() != null || mc.gameMode == null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("Died in phase " + phase + ", "
                    + (battle == null ? "" : battle.result() + " integrity=" + battle.integrity()));
            if (phase == 20 && battle != null && !battle.done()) fight(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String error = pending.join();
                pending = null;
                if ("WAIT".equals(error)) { next = tick + 4; return; }
                if (error != null) throw new IllegalStateException(error);
                advance(8);
                return;
            }
            if (tick < next) return;
            run(mc);
        } catch (Throwable e) {
            done = true;
            ConquestPlayerPilot.release(mc);
            AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_failure_" + phase);
            AutoShotSupport.fail(mc, PREFIX, ROUTE + " phase " + phase + " " + e, mc::stop);
        }
    }

    private static void run(Minecraft mc) {
        var player = mc.player;
        var progress = GuidedObjectives.journey();
        var body = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        switch (phase) {
            case 0 -> {
                if (!GuidedObjectives.ready() || mc.screen != null) return;
                check("empty_start", GuidedObjectives.currentObjective() == 0 && player.getInventory().isEmpty()
                        && body.getInstalledCount() == 0 && !player.isCreative(), "Empty survival start before fixture");
                server(mc, OpeningJourneyAutoShot::prepare);
            }
            case 1 -> {
                if (!player.onGround() || player.position().distanceToSqr(Vec3.atBottomCenterOf(BASE)) > 4
                        || !player.getInventory().contains(new ItemStack(Items.COPPER_INGOT))) return;
                send(Action.CRAFT, "graft", 8);
                advance(12);
            }
            case 2 -> {
                long chips = ClientConquestState.count(id("graft"));
                if (chips == 0 && tick - since < 200) return;
                check("chip_recipe", chips == 8, "8 crafted from ingots and coal, received " + chips);
                send(Action.CRAFT, "clinical_surgical_table", 1);
                send(Action.CRAFT, "rift_mechanical_altar", 1);
                send(Action.WITHDRAW, "clinical_surgical_table", 1);
                send(Action.WITHDRAW, "rift_mechanical_altar", 1);
                advance(16);
            }
            case 3 -> {
                if (!player.getInventory().contains(new ItemStack(ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ITEM.get()))
                        || !player.getInventory().contains(new ItemStack(ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ITEM.get()))) return;
                check("table_recipe", ClientConquestState.count(id("graft")) == 6, "Surgical table and seed paid");
                place(mc, ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ITEM.get(), BASE.east(2));
                advance(15);
            }
            case 4 -> {
                if (!mc.level.getBlockState(BASE.east(2)).is(ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get()) && tick - since < 100) return;
                check("placed_table", mc.level.getBlockState(BASE.east(2)).is(ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get()),
                        "Table placed via Use Item");
                PacketDistributor.sendToServer(ModificationActionPacket.install(id(FIRST)));
                advance(20);
            }
            case 5 -> {
                if (!body.hasActiveModification(id(FIRST)) && tick - since < 150) return;
                check("first_implant", body.hasActiveModification(id(FIRST)) && !progress.available(OpeningJourney.Offer.PROTOTYPE),
                        FIRST + " paid and installed");
                PacketDistributor.sendToServer(ModificationActionPacket.opening(OpeningJourney.Offer.PROTOTYPE, id(PROTOTYPE)));
                advance(10);
            }
            case 6 -> {
                if (mining == null) check("unearned_order_rejected", !body.hasModification(id(PROTOTYPE)), "No free early order");
                mine(mc, BASE.north(2));
                if (progress.seen(OpeningJourney.Discovery.ORE)) {
                    mc.gameMode.stopDestroyBlock();
                    advance(6);
                }
            }
            case 7 -> {
                mine(mc, BASE.west(2));
                if (!progress.available(OpeningJourney.Offer.PROTOTYPE)) return;
                mc.gameMode.stopDestroyBlock();
                check("field_events", progress.seen(OpeningJourney.Discovery.ORE) && progress.seen(OpeningJourney.Discovery.HARVEST),
                        "Mined ore and harvested wheat with an active graft");
                mc.setScreen(new OpeningJourneyScreen(new ArsenalTerminalScreen()));
                advance(8);
            }
            case 8 -> {
                selectOffer(mc, OpeningJourney.Offer.PROTOTYPE, PROTOTYPE, false);
                advance(8);
            }
            case 9 -> {
                AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_field");
                click(mc, "opening.arsenalgraft.implant");
                advance(8);
            }
            case 10 -> {
                click(mc, "opening.arsenalgraft.confirm_field");
                mc.setScreen(null);
                advance(20);
            }
            case 11 -> {
                if ((!body.hasActiveModification(id(PROTOTYPE)) || progress.prototype().isEmpty()) && tick - since < 150) return;
                check("prototype", body.hasActiveModification(id(PROTOTYPE)) && progress.prototype().equals(id(PROTOTYPE).toString())
                        && ClientConquestState.count(id("graft")) == 3, PROTOTYPE + " paid one sample of each and one chip");
                PacketDistributor.sendToServer(ModificationActionPacket.opening(OpeningJourney.Offer.PROTOTYPE, id("arc_capacitor_bank")));
                if (ROUTE.equals("flesh")) PacketDistributor.sendToServer(ModificationActionPacket.install(id("high_density_musculature")));
                if (ROUTE.equals("mechanical")) {
                    var arm = body.getAllModifications().stream().filter(m -> m.getTemplateId().equals(id(PROTOTYPE))).findFirst().orElseThrow();
                    PacketDistributor.sendToServer(new OpenModificationConfigPacket(arm.getId()));
                }
                advance(15);
            }
            case 12 -> {
                if (ROUTE.equals("flesh") && !body.hasActiveModification(id("high_density_musculature")) && tick - since < 150) return;
                if (ROUTE.equals("mechanical") && !fillArm(mc)) return;
                check("independent_build", !body.hasModification(id("arc_capacitor_bank")) && !body.hasModification(id("reinforced_arm"))
                        && (!ROUTE.equals("flesh") || body.hasActiveModification(id("high_density_musculature"))),
                        "No shared mechanical base. Replayed prototype denied");
                server(mc, p -> {
                    if (ROUTE.equals("mechanical") && com.arsenalgraft.combat.MechanicalArmWeaponCache.getWeapons(p).isEmpty())
                        return "Mechanical arm missing weapons";
                    moveTo(p, SITE);
                    return null;
                });
            }
            case 13 -> {
                if (player.position().distanceToSqr(Vec3.atBottomCenterOf(SITE)) > 2
                        || !mc.level.getBlockState(SITE.below()).is(Blocks.STONE)) return;
                place(mc, ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ITEM.get(), SITE.south(2));
                advance(18);
            }
            case 14 -> {
                if (!mc.level.getBlockState(SITE.south(2)).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get()) && tick - since < 100) return;
                check("placed_seed", mc.level.getBlockState(SITE.south(2)).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get()),
                        "Seed placed in survival");
                var action = switch (ROUTE) {
                    case "magic" -> Action.PREVIEW_MAGIC;
                    case "flesh" -> Action.PREVIEW_FLESH;
                    default -> Action.PREVIEW_MECHANICAL;
                };
                PacketDistributor.sendToServer(ConquestActionPacket.of(action));
                advance(10);
            }
            case 15 -> server(mc, p -> {
                var core = ConquestRuntime.core(p);
                if (core == null) return "WAIT";
                coreId = core.id();
                return null;
            });
            case 16 -> {
                if (heldAt == 0) heldAt = tick;
                if ((tick - heldAt) % 4 == 0) PacketDistributor.sendToServer(
                        new ConquestActionPacket(Action.BUILD_ARM, 1, coreId, "", 0, PRESS));
                if (tick - heldAt >= 84 && (tick - heldAt) % 8 == 4) {
                    PacketDistributor.sendToServer(new ConquestActionPacket(Action.BUILD, 0, coreId, "", 0, PRESS));
                    advance(8);
                }
            }
            case 17 -> server(mc, p -> {
                var core = ConquestRuntime.core(p);
                if (core.status() == CoreRecord.Status.PREVIEW) return "Did not authorize construction";
                moveTo(p, BASE);
                return null;
            });
            case 18 -> server(mc, p -> {
                var core = ConquestRuntime.core(p);
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (!core.ready()) return "WAIT";
                layout = core.layout();
                Vec3 at = layout.arrival(0);
                p.teleportTo(p.serverLevel(), at.x, at.y, at.z, 180, 0);
                check("survival_build", layout.stage() == 1, "Built " + layout.route() + " S1 " + layout.width());
                return null;
            });
            case 19 -> {
                if (player.position().distanceToSqr(layout.arrival(0)) > 16 || mc.screen != null) return;
                AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_built");
                PacketDistributor.sendToServer(ConquestActionPacket.of(Action.CHALLENGE, 1));
                advance(10);
            }
            case 20 -> server(mc, p -> {
                if (battle == null) {
                    battle = ConquestRuntime.battle(p.getUUID());
                    if (battle == null) return tick - since < 100 ? "WAIT" : "No S1 battle";
                    beforeIron = ConquestSavedData.get(p.server).account(p.getUUID())
                            .count(ResourceLocation.withDefaultNamespace("iron_ingot"));
                }
                if (!battle.done()) {
                    front = battle.priorityFront();
                    prelude = battle.prelude();
                    return "WAIT";
                }
                if (!battle.won()) return "lost " + battle.result() + " after " + battle.elapsed()
                        + " ticks, attacks " + attacks + ", integrity " + battle.integrity();
                var data = ConquestSavedData.get(p.server);
                check("first_victory", data.journey(p.getUUID()).available(OpeningJourney.Offer.REINVEST)
                        && data.account(p.getUUID()).count(ResourceLocation.withDefaultNamespace("iron_ingot")) > beforeIron,
                        "S1 won, attacks=" + attacks + ", integrity=" + battle.integrity() + ", ticks=" + battle.elapsed()
                                + ", crouching=" + crouchTicks + ", hp=" + p.getHealth() + "/" + p.getMaxHealth());
                moveTo(p, BASE);
                return null;
            });
            case 21 -> {
                ConquestPlayerPilot.release(mc);
                mc.options.keyUse.setDown(false);
                if (!progress.won() || !mc.level.getBlockState(BASE.east(2)).is(ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get())) return;
                check("return_not_skipped", GuidedObjectives.currentObjective() == 6,
                        "A pre-clear midgame graft does not count as reinvesting");
                mc.setScreen(new OpeningJourneyScreen(new ArsenalTerminalScreen()));
                advance(12);
            }
            case 22 -> {
                selectOffer(mc, OpeningJourney.Offer.REINVEST, REWARD, ROUTE.equals("flesh"));
                advance(6);
            }
            case 23 -> {
                AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_reward");
                click(mc, ROUTE.equals("flesh") ? "opening.arsenalgraft.upgrade" : "opening.arsenalgraft.implant");
                advance(6);
            }
            case 24 -> {
                AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_confirm");
                click(mc, "opening.arsenalgraft.confirm_reward");
                mc.setScreen(null);
                advance(20);
            }
            case 25 -> {
                if ((!progress.graduated() || !body.hasActiveModification(id(REWARD))) && tick - since < 200) return;
                if (ROUTE.equals("flesh") && !player.mayFly() && tick - since < 200) return;
                check("return_order", progress.graduated() && progress.reinvested().equals(id(REWARD).toString())
                        && body.hasActiveModification(id(REWARD))
                        && (GuidedObjectives.currentObjective() == 7 || GuidedObjectives.allComplete()), "Reinvested in " + REWARD);
                PacketDistributor.sendToServer(ModificationActionPacket.opening(OpeningJourney.Offer.REINVEST, id("arc_capacitor_bank")));
                if (ROUTE.equals("flesh")) {
                    check("level2", body.getModification(UUID.fromString(rewardedInstance)).getLevel() == 2
                            && player.mayFly() && !player.getAbilities().mayfly
                            && com.arsenalgraft.body.genetic.GeneticMovement.controlsFlight(player),
                            "level=" + body.getModification(UUID.fromString(rewardedInstance)).getLevel()
                                    + ", flight=" + player.mayFly() + ", vanilla override=" + player.getAbilities().mayfly);
                    mc.options.keyJump.setDown(true);
                }
                if (ROUTE.equals("magic")) {
                    var art = ArcaneArts.entries(player).stream().filter(e -> e.art().kind() == ArcaneArtComponent.Kind.GRAVITY)
                            .findFirst().orElseThrow();
                    PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, art.key()));
                }
                advance(2);
            }
            case 26 -> {
                mc.options.keyJump.setDown(false);
                advance(2);
            }
            case 27 -> {
                if (ROUTE.equals("flesh")) mc.options.keyJump.setDown(true);
                if (ROUTE.equals("magic")) {
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(BASE.below().south(3)));
                    KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey());
                }
                advance(15);
            }
            case 28 -> {
                mc.options.keyJump.setDown(false);
                check("repeat_denied", !body.hasModification(id("arc_capacitor_bank")), "Second order with a new nonce denied");
                if (ROUTE.equals("flesh")) check("takeoff", player.getAbilities().flying && player.getY() > BASE.getY() + 1,
                        "Double jump in survival · flying=" + player.getAbilities().flying + ", y=" + player.getY());
                if (ROUTE.equals("magic")) check("cast_after_return", ArcaneArts.entries(player).stream()
                                .anyMatch(e -> e.art().kind() == ArcaneArtComponent.Kind.GRAVITY && !e.art().ready()),
                        "Cast gravity after battle");
                if (ROUTE.equals("mechanical")) check("auto_attack_component", body.getAllModifications().stream()
                        .anyMatch(m -> m.isActive() && m.getComponent("auto_attack") != null), "Combat intelligence active");
                AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_graduated");
                advance(12);
            }
            case 29 -> server(mc, p -> {
                if (ROUTE.equals("flesh")) check("server_takeoff", p.getAbilities().flying
                                && p.getY() > BASE.getY() + 1 && p.gameMode.isSurvival() && !p.getAbilities().mayfly,
                        "Server observes survival flight at y=" + p.getY());
                if (ROUTE.equals("mechanical")) {
                    var target = net.minecraft.world.entity.EntityType.HUSK.create(p.serverLevel());
                    if (target == null) return "No training target";
                    target.setNoAi(true);
                    target.moveTo(p.getX() + 2.25, p.getY(), p.getZ(), 0, 0);
                    if (!p.serverLevel().addFreshEntity(target)) return "Training target could not spawn";
                    trainingTarget = target;
                    initialTargetHealth = target.getHealth();
                }
                return null;
            });
            case 30 -> {
                if (ROUTE.equals("mechanical")) {
                    player.setXRot(-50);
                    player.setYRot(180);
                    mc.options.keyAttack.setDown(true);
                }
                advance(20);
            }
            case 31 -> server(mc, p -> {
                if (ROUTE.equals("mechanical")) {
                    if (trainingTarget.getHealth() >= initialTargetHealth && tick - since < 55) return "WAIT";
                    check("smart_side_attack", trainingTarget.getHealth() < initialTargetHealth,
                            "Held attack while looking away. Target HP " + initialTargetHealth + " -> " + trainingTarget.getHealth());
                    trainingTarget.discard();
                }
                return null;
            });
            case 32 -> {
                ConquestPlayerPilot.release(mc);
                AutoShotSupport.complete(mc, PREFIX, ROUTE + " · 控制原料、穿戴、矿田、场地和战前战后转场。"
                        + "真实合成、手术、两类经历、试制、建造、S1 实战、回投。不代表自然采集用时。");
                done = true;
                mc.stop();
            }
            default -> throw new IllegalStateException("Unexpected phase " + phase);
        }
    }

    private static String prepare(ServerPlayer player) {
        var level = player.serverLevel();
        for (var center : List.of(BASE, SITE)) {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
                level.setBlockAndUpdate(center.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(BASE.west(2).below(), Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(BASE.west(2), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        level.setBlockAndUpdate(BASE.north(2), Blocks.COAL_ORE.defaultBlockState());
        moveTo(player, BASE);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COOKED_BEEF, 12));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        var bag = player.getInventory();
        bag.add(new ItemStack(Items.IRON_INGOT, 24));
        bag.add(new ItemStack(Items.SPRUCE_LOG, 2));
        bag.add(new ItemStack(Items.SAND, 2));
        bag.add(new ItemStack(Items.COBBLESTONE, 2));
        bag.add(new ItemStack(Items.COPPER_INGOT, 28));
        bag.add(new ItemStack(Items.COAL, 20));
        if (ROUTE.equals("magic")) bag.add(new ItemStack(Items.PAPER, 2));
        else bag.add(new ItemStack(Items.WHITE_WOOL, 2));
        bag.add(new ItemStack(Items.IRON_SWORD));
        switch (ROUTE) {
            case "flesh" -> {
                bag.add(new ItemStack(Items.WHEAT, 16));
                bag.add(new ItemStack(Items.LEATHER, 12));
                bag.add(new ItemStack(Items.BONE, 9));
                bag.add(new ItemStack(Items.FEATHER));
            }
            case "magic" -> {
                bag.add(new ItemStack(Items.LAPIS_LAZULI, 9));
                bag.add(new ItemStack(Items.AMETHYST_SHARD));
            }
            case "mechanical" -> {
                for (int i = 0; i < 3; i++) bag.add(new ItemStack(Items.IRON_SWORD));
            }
            default -> throw new IllegalArgumentException("unknown route " + ROUTE);
        }
        return null;
    }

    private static void moveTo(ServerPlayer player, BlockPos pos) {
        player.teleportTo(player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 180, 0);
    }

    private static void send(Action action, String key, long count) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, new UUID(0, 0), id(key).toString(),
                count, UUID.randomUUID()));
    }

    private static void place(Minecraft mc, Item item, BlockPos feet) {
        if (!ConquestSurvivalPilot.select(mc, item)) throw new IllegalStateException("Not in inventory " + item);
        Vec3 face = Vec3.atBottomCenterOf(feet);
        ConquestSurvivalPilot.look(mc, face);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(face, Direction.UP, feet.below(), false));
    }

    private static BlockPos mining;

    private static void mine(Minecraft mc, BlockPos pos) {
        if (mc.level.getBlockState(pos).isAir()) return;
        ConquestSurvivalPilot.select(mc, Items.IRON_PICKAXE);
        ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(pos));
        if (!pos.equals(mining)) {
            mining = pos;
            mc.gameMode.startDestroyBlock(pos, Direction.UP);
        } else {
            mc.gameMode.continueDestroyBlock(pos, Direction.UP);
        }
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private static boolean fillArm(Minecraft mc) {
        if (!(mc.player.containerMenu instanceof ModificationComponentMenu menu)) return false;
        boolean empty = false;
        for (int i = 0; i < menu.componentSlots(); i++) if (menu.getSlot(i).getItem().isEmpty()) empty = true;
        if (!empty) { mc.player.closeContainer(); return true; }
        for (int slot = menu.componentSlots(); slot < menu.slots.size(); slot++) {
            if (menu.getSlot(slot).getItem().is(Items.IRON_SWORD)) {
                mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
                next = tick + 8;
                return false;
            }
        }
        throw new IllegalStateException("Cannot fill weapon slots");
    }

    private static void click(Minecraft mc, String key) {
        String text = Component.translatable(key).getString();
        var btn = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.visible && b.getMessage().getString().equals(text)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Button not usable " + text + " " + mc.screen.children()
                        .stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b -> b.visible)
                        .map(b -> b.getMessage().getString() + " " + b.active).toList()));
        mc.screen.mouseClicked(btn.getX() + 3, btn.getY() + 4, 0);
    }

    private static void selectOffer(Minecraft mc, OpeningJourney.Offer offer, String name, boolean upgrade) {
        if (!(mc.screen instanceof OpeningJourneyScreen screen)) throw new IllegalStateException("S1 screen lost");
        var rows = OpeningCatalog.list(mc.player, offer, null);
        int i = 0;
        while (i < rows.size() && (!rows.get(i).template().id().equals(id(name))
                || (rows.get(i).upgrade() != null) != upgrade)) i++;
        if (i == rows.size()) throw new IllegalStateException("No choice for " + name + " upgrade " + upgrade);
        if (upgrade) rewardedInstance = rows.get(i).upgrade();
        check("affordable_" + offer, rows.get(i).ready(), name + " " + rows.get(i).costs());
        int w = Math.min(464, screen.width - 16);
        int h = Math.min(276, screen.height - 16);
        int x = (screen.width - w) / 2 + 22, y = (screen.height - h) / 2 + 28 + 51 + 10;
        int visible = Math.max(1, (h - 26 - 7 - 28 - 51) / 21);
        int scroll = Math.max(0, i - visible + 1);
        for (int n = 0; n < scroll; n++) screen.mouseScrolled(x, y, 0, -1);
        screen.mouseClicked(x, y + (i - scroll) * 21, 0);
    }

    private static void fight(Minecraft mc) {
        if (front < 1 || front > 4) return;
        var player = mc.player;
        if (ROUTE.equals("flesh")) {
            for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof LivingEntity mob && ConquestPlayerPilot.isConquestBlocker(mob)
                        && player.distanceToSqr(mob) < 11 && player.hasLineOfSight(mob)) {
                    ConquestPlayerPilot.release(mc);
                    mc.options.keyShift.setDown(true);
                    ConquestSurvivalPilot.look(mc, mob.getBoundingBox().getCenter());
                    crouchTicks++;
                    if (!sawBlocker && crouchTicks >= 28) {
                        sawBlocker = true;
                        AutoShotSupport.grab(mc, PREFIX, "s1_flesh_channel");
                    }
                    return;
                }
            }
            mc.options.keyShift.setDown(false);
        }
        attacks += PILOT.play(mc, layout, front, prelude);
        if (!shot && battle.elapsed() >= 340) {
            shot = true;
            AutoShotSupport.grab(mc, PREFIX, "s1_" + ROUTE + "_defense");
        }
        if (!ROUTE.equals("magic") || mc.screen != null || tick < castAt) return;
        var art = ArcaneArts.entries(player).stream().filter(e -> e.art().kind() == ArcaneArtComponent.Kind.CATACLYSM)
                .findFirst().orElse(null);
        if (art == null) return;
        if (!selecting) {
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, art.key()));
            selecting = true;
            castAt = tick + 6;
        } else if (art.art().ready()) {
            for (var entity : mc.level.entitiesForRendering()) {
                if (entity instanceof LivingEntity mob && ConquestPlayerPilot.isConquestHostile(mob)
                        && player.distanceToSqr(mob) < 30 * 30 && player.hasLineOfSight(mob)) {
                    ConquestSurvivalPilot.look(mc, mob.getBoundingBox().getCenter());
                    KeyMapping.click(ArsenalKeyBindings.CAST_VOID_ASPECT.getKey());
                    castAt = tick + 25;
                    break;
                }
            }
        }
    }
}
