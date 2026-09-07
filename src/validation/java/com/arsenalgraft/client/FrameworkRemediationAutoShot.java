package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.body.organ.ArcaneWingsBehavior;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.energy.MountainScanner;
import com.arsenalgraft.integration.AxiomCoreIntegration;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.rift.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 复制存档内的真实服务端回归；客户端发跳跃、改造包、破坏和使用物品输入。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class FrameworkRemediationAutoShot {
    private static final String PREFIX = "remediationShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.remediationShot");
    private static final String WAIT = "wait";
    private static final BlockPos A = new BlockPos(40, 128, 40);
    private static final BlockPos B = new BlockPos(80, 128, 40);
    private static final BlockPos SOURCE = new BlockPos(160, 150, 160);
    private static final BlockPos DEST = new BlockPos(180, 150, 180);
    private static final BlockPos[] SHAPE = {BlockPos.ZERO, new BlockPos(1, 0, 0), new BlockPos(0, 1, 0), new BlockPos(0, 0, 1)};
    private static final BlockState[] MATERIALS = {Blocks.GOLD_BLOCK.defaultBlockState(),
            Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST),
            Blocks.BRICKS.defaultBlockState(), Blocks.MOSS_BLOCK.defaultBlockState()};
    private static int ticks, step, stepTicks;
    private static long due = -1;
    private static boolean done;
    private static CompletableFuture<String> pending;
    private static UUID wings, expansion;
    private static double uninstalledEnergy, attackBaseline;

    private FrameworkRemediationAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 5000) { fail(mc, "总超时，阶段=" + step); return; }
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getSingleplayerServer() == null) {
            if (mc.isGameLoadFinished() && mc.getOverlay() == null) AutoShotSupport.confirmProceedButton(mc);
            return;
        }
        stepTicks++;
        if (pending != null) {
            if (!pending.isDone()) return;
            String result = pending.join();
            pending = null;
            if (WAIT.equals(result)) return;
            if (result != null) { fail(mc, result); return; }
            next();
            return;
        }
        if (mc.screen != null) mc.setScreen(null);
        try {
            switch (step) {
                case 0 -> run(mc, player -> {
                    player.setGameMode(GameType.SURVIVAL);
                    data(player).clearAllModifications(player);
                    player.getInventory().clearContent();
                    player.getAttribute(ArcaneEnergy.ENERGY_REGEN).setBaseValue(0);
                    ArcaneEnergy.setCurrent(player, 40);
                    site(player.serverLevel(), A);
                    teleport(player, player.serverLevel(), A);
                    wings = grant(player, "void_wings").getSlotId();
                    return null;
                });
                case 1 -> run(mc, p -> after(p, 20, player -> {
                    expect("flight_source", player.mayFly() && !player.getAbilities().mayfly,
                            "生存模式由具名属性授权，未改写原版 mayfly");
                    return null;
                }));
                case 2 -> { mc.options.keyJump.setDown(true); next(); }
                case 3 -> { if (stepTicks >= 2) { mc.options.keyJump.setDown(false); next(); } }
                case 4 -> { if (stepTicks >= 2) { mc.options.keyJump.setDown(true); next(); } }
                case 5 -> { if (stepTicks >= 2) { mc.options.keyJump.setDown(false); next(); } }
                case 6 -> run(mc, p -> after(p, 12, player -> {
                    expect("flight_input_and_cost", player.getAbilities().flying && ArcaneEnergy.current(player) < 40,
                            "双击跳跃后的服务端 flying=" + player.getAbilities().flying + " energy=" + ArcaneEnergy.current(player));
                    return null;
                }));
                case 7 -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(wings.toString())); next(); }
                case 8 -> run(mc, p -> after(p, 8, player -> {
                    expect("flight_toggle", !data(player).getModification(wings).isActive() && !player.mayFly()
                            && !player.getAbilities().flying, "真实 TOGGLE 撤销自身飞行");
                    return null;
                }));
                case 9 -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(wings.toString())); next(); }
                case 10 -> run(mc, p -> after(p, 8, player -> {
                    expect("flight_reactivate", player.mayFly(), "重新启用授予权限"); return null;
                }));
                case 11 -> { PacketDistributor.sendToServer(ModificationActionPacket.uninstall(wings.toString())); next(); }
                case 12 -> run(mc, p -> after(p, 8, player -> {
                    expect("flight_uninstall", data(player).getModification(wings) == null && !player.mayFly()
                            && !player.getAbilities().flying, "真实 UNINSTALL 后无残留授权");
                    uninstalledEnergy = ArcaneEnergy.current(player); return null;
                }));
                case 13 -> run(mc, p -> after(p, 20, player -> {
                    expect("flight_no_free_tail", !player.mayFly() && ArcaneEnergy.current(player) == uninstalledEnergy,
                            "卸载后 20 tick 权限与能量一致");
                    checkFlightSources(player);
                    data(player).clearAllModifications(player);
                    player.setGameMode(GameType.CREATIVE);
                    grant(player, "mechanical_arm"); grant(player, "mechanical_arm"); grant(player, "shield_arm");
                    return null;
                }));
                case 14 -> run(mc, p -> after(p, 10, player -> {
                    attackBaseline = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
                    expansion = grant(player, "heterograft_six_arms").getSlotId();
                    return null;
                }));
                case 15 -> {
                    if (stepTicks == 1) PacketDistributor.sendToServer(ModificationActionPacket.uninstall(expansion.toString()));
                    if (stepTicks < 4) return;
                    run(mc, p -> after(p, 10, player -> {
                    expect("capacity_transaction", data(player).getModification(expansion) == null
                            && data(player).slotUsage(SlotType.HAND) == 3 && data(player).effectiveSlotCapacity(SlotType.HAND) == 6
                            && Math.abs(player.getAttributeValue(Attributes.ATTACK_DAMAGE) - attackBaseline) < 0.00001,
                            "C2S 合法卸载后实例、容量、属性一致，installed=" + (data(player).getModification(expansion) != null)
                                    + " HAND=" + data(player).slotUsage(SlotType.HAND) + "/" + data(player).effectiveSlotCapacity(SlotType.HAND)
                                    + " attack=" + attackBaseline + "→" + player.getAttributeValue(Attributes.ATTACK_DAMAGE));
                    checkAxiom(player);
                    data(player).clearAllModifications(player);
                    RiftRitualRuntime.stop(player);
                    startExtraction(player);
                    return null;
                    }));
                }
                case 16 -> run(mc, p -> after(p, 80, player -> {
                    requireExtraction(player);
                    site(player.serverLevel(), B); teleport(player, player.serverLevel(), B);
                    RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
                    expect("ledger_other_altar", nodes(player) == 4, "另一个祭坛重开不得丢失四个真实金块账本");
                    RiftRitualRuntime.requestReturn(player); return null;
                }));
                case 17 -> run(mc, p -> after(p, 80, player -> {
                    expect("ledger_original_location", count(player.serverLevel(), A, Blocks.GOLD_BLOCK) == 4
                            && nodes(player) == 0, "归还回原祭坛四处位置");
                    startExtraction(player); return null;
                }));
                case 18 -> run(mc, p -> after(p, 80, player -> {
                    requireExtraction(player);
                    ServerLevel nether = player.getServer().getLevel(Level.NETHER);
                    site(nether, A);
                    for (int i = 0; i < 4; i++) nether.setBlockAndUpdate(A.offset(RiftRitualBlockExtraction.NEAR_OFFSETS[i]), Blocks.AIR.defaultBlockState());
                    teleport(player, nether, A);
                    RiftRitualState before = RiftRitualRuntime.current(player);
                    RiftRitualRuntime.requestReturn(player); RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
                    RiftRitualRuntime.stop(player); RiftRitualRuntime.forceBacklashPulse(player, 4); RiftRitualRuntime.refreshDeployedHosts(player);
                    expect("ledger_dimension_guards", nodes(player) == 4 && RiftRitualRuntime.current(player).phase() == before.phase()
                            && RiftRitualRuntime.current(player).dimensionKey().equals(Level.OVERWORLD.location())
                            && count(nether, A, Blocks.GOLD_BLOCK) == 0, "错误维度的所有变更入口均拒绝，不在下界复制方块");
                    return null;
                }));
                case 19 -> run(mc, player -> {
                    ServerLevel overworld = player.getServer().overworld();
                    teleport(player, overworld, A);
                    overworld.setBlockAndUpdate(A.offset(RiftRitualBlockExtraction.NEAR_OFFSETS[0]), Blocks.STONE.defaultBlockState());
                    RiftRitualRuntime.stop(player);
                    expect("ledger_blocked_stop", nodes(player) == 1 && RiftRitualRuntime.current(player).phase() == RiftRitualPhase.RETURNING,
                            "有占位时只恢复可还节点，急停保留剩余账本");
                    RiftRitualRuntime.persistAndUnload(player); RiftRitualRuntime.restore(player);
                    expect("ledger_saved_pending", nodes(player) == 1, "持久化往返保留未完成归还");
                    overworld.setBlockAndUpdate(A, Blocks.AIR.defaultBlockState());
                    overworld.setBlockAndUpdate(A.offset(RiftRitualBlockExtraction.NEAR_OFFSETS[0]), Blocks.AIR.defaultBlockState());
                    return null;
                });
                case 20 -> run(mc, p -> after(p, 50, player -> {
                    expect("ledger_without_altar", nodes(player) == 0 && count(player.serverLevel(), A, Blocks.GOLD_BLOCK) == 4,
                            "祭坛拆除后仍能恢复原始四金块");
                    startExtraction(player);
                    for (int i = 0; i < 20; i++) RiftRitualRuntime.forceBacklashPulse(player, 4);
                    expect("damage_interrupt", RiftRitualRuntime.current(player).phase() == RiftRitualPhase.INTERRUPTED,
                            "高损伤必须停机");
                    RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
                    RiftRitualRuntime.setPhase(player, RiftRitualPhase.CRITICAL);
                    expect("damage_restart_invariant", RiftRitualRuntime.current(player).phase() == RiftRitualPhase.INTERRUPTED,
                            "旧损伤越线时重开／调试相位不能恢复抽取");
                    RiftRitualRuntime.stop(player);
                    prepareMountain(player); return null;
                }));
                case 21 -> { mc.options.keyShift.setDown(true); next(); }
                case 22 -> { if (stepTicks >= 6) { mc.gameMode.startDestroyBlock(SOURCE, Direction.WEST); next(); } }
                case 23 -> run(mc, p -> after(p, 12, player -> {
                    ItemStack snapshot = ItemStack.EMPTY;
                    for (ItemStack item : player.getInventory().items) {
                        var custom = item.get(DataComponents.CUSTOM_DATA);
                        if (custom != null && custom.copyTag().contains("mountain_data")) { snapshot = item; break; }
                    }
                    expect("mountain_real_compression", !snapshot.isEmpty(), "真实潜行破坏生成 mountain_data 物品");
                    var tag = snapshot.get(DataComponents.CUSTOM_DATA).copyTag();
                    expect("mountain_palette_count", tag.getInt("blocks") == 4 && MountainScanner.blockCount(tag.getByteArray("mountain_data")) == 4
                            && Math.abs(ArcaneEnergy.current(player) - 70) < 0.001, "快照包含四种真实状态，扣 30 魔能而非字节计数");
                    ItemStack copy = snapshot.copy(); snapshot.setCount(0);
                    player.getInventory().setItem(player.getInventory().selected, copy);
                    grant(player, "mountain_deploy");
                    player.serverLevel().setBlockAndUpdate(DEST.below(), Blocks.STONE.defaultBlockState());
                    player.serverLevel().setBlockAndUpdate(DEST.offset(-3, -1, 0), Blocks.STONE.defaultBlockState());
                    player.serverLevel().setBlockAndUpdate(DEST, Blocks.DIRT.defaultBlockState());
                    player.teleportTo(player.serverLevel(), DEST.getX() - 2.5, DEST.getY(), DEST.getZ() + 0.5, -90, 25);
                    return null;
                }));
                case 24 -> { mc.options.keyShift.setDown(false); if (stepTicks >= 8) { useSnapshot(mc); next(); } }
                case 25 -> run(mc, p -> after(p, 10, player -> {
                    expect("mountain_blocked_no_loss", player.getMainHandItem().getCount() == 1 && ArcaneEnergy.current(player) == 70
                            && player.serverLevel().getBlockState(DEST).is(Blocks.DIRT), "阻挡目标不覆盖、不扣费、不吞物品");
                    player.serverLevel().setBlockAndUpdate(DEST, Blocks.AIR.defaultBlockState()); return null;
                }));
                case 26 -> { if (stepTicks >= 8) { useSnapshot(mc); next(); } }
                case 27 -> run(mc, p -> after(p, 10, player -> {
                    for (int i = 0; i < SHAPE.length; i++) expect("mountain_state_" + i,
                            player.serverLevel().getBlockState(DEST.offset(SHAPE[i])).equals(MATERIALS[i]),
                            "在新锚点恢复完整方块状态，包括楼梯朝向");
                    expect("mountain_consumption", player.getMainHandItem().isEmpty() && ArcaneEnergy.current(player) == 60,
                            "完整还原后只消费一次物品和 10 魔能"); return null;
                }));
                default -> {
                    AutoShotSupport.grab(mc, PREFIX, "remediation_mountain_restored");
                    AutoShotSupport.complete(mc, PREFIX, "真实输入飞行、C2S 卸载、跨维度地形账本、高损伤、Axiom 0.5、山体物品往返");
                    done = true; mc.execute(mc::stop);
                }
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static void prepareMountain(ServerPlayer player) {
        data(player).clearAllModifications(player); player.getInventory().clearContent();
        player.setGameMode(GameType.CREATIVE); ArcaneEnergy.setCurrent(player, 100);
        for (int x = -8; x <= 8; x++) for (int y = -8; y <= 8; y++) for (int z = -8; z <= 8; z++)
            player.serverLevel().setBlock(SOURCE.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i < SHAPE.length; i++) player.serverLevel().setBlockAndUpdate(SOURCE.offset(SHAPE[i]), MATERIALS[i]);
        grant(player, "mountain_compress");
        player.teleportTo(player.serverLevel(), SOURCE.getX() - 2.5, SOURCE.getY(), SOURCE.getZ() + 0.5, -90, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities(); // 仅摄影建场的创造飞行，与前面的生存飞行断言隔离。
    }

    private static void useSnapshot(Minecraft mc) {
        BlockPos floor = DEST.below();
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false));
    }

    private static void checkFlightSources(ServerPlayer player) {
        var wings = grant(player, "void_wings");
        var flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        ResourceLocation other = ResourceLocation.fromNamespaceAndPath("validation", "other_flight");
        flight.addTransientModifier(new AttributeModifier(other, 1, AttributeModifier.Operation.ADD_VALUE));
        wings.setActive(false); ArcaneWingsBehavior.refreshFlight(player);
        expect("flight_other_source", player.mayFly() && flight.hasModifier(other), "停用保留其他来源");
        flight.removeModifier(other); player.setGameMode(GameType.CREATIVE); ArcaneWingsBehavior.refreshFlight(player);
        expect("flight_creative", player.mayFly(), "创造飞行不受撤销影响");
        player.setGameMode(GameType.SPECTATOR); ArcaneWingsBehavior.refreshFlight(player);
        expect("flight_spectator", player.mayFly(), "旁观飞行不受撤销影响");
        player.setGameMode(GameType.SURVIVAL); wings.setActive(true); ArcaneEnergy.setCurrent(player, 0);
        ArcaneWingsBehavior.refreshFlight(player);
        expect("flight_exhausted", !player.mayFly() && !player.getAbilities().flying, "耗尽回收自身权限");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void checkAxiom(ServerPlayer player) {
        try {
            expect("axiom_api", AxiomCoreIntegration.isAvailable(), "真实 0.5.0 jar 初始化成功");
            var supplier = (java.util.function.Supplier) Class.forName("com.axiomcore.capability.AxiomCapabilities").getField("PLAYER_AXIOM_DATA").get(null);
            Object axiom = player.getData(supplier);
            Object energy = axiom.getClass().getMethod("getCoreEnergy").invoke(axiom);
            energy.getClass().getMethod("setInternalCapacity", long.class).invoke(energy, 1000L);
            energy.getClass().getMethod("activateCoreEnergy").invoke(energy);
            expect("axiom_energy", AxiomCoreIntegration.getCoreEnergy(player) == 1000
                    && AxiomCoreIntegration.consumeCoreEnergy(player, 250) && AxiomCoreIntegration.getCoreEnergy(player) == 750,
                    "真实附件能量 1000→750");
            expect("axiom_insufficient", !AxiomCoreIntegration.consumeCoreEnergy(player, 900)
                    && AxiomCoreIntegration.getCoreEnergy(player) == 750, "不足额不先扣光");
            AxiomCoreIntegration.syncPlayerData(player);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static void startExtraction(ServerPlayer player) {
        ServerLevel level = player.getServer().overworld(); site(level, A); teleport(player, level, A);
        for (int i = 0; i < 4; i++) level.setBlockAndUpdate(A.offset(RiftRitualBlockExtraction.NEAR_OFFSETS[i]), Blocks.GOLD_BLOCK.defaultBlockState());
        RiftRitualRuntime.startDemo(player, RiftRitualRoute.MECHANICAL);
        RiftRitualRuntime.setPhase(player, RiftRitualPhase.RUNNING);
    }

    private static void requireExtraction(ServerPlayer player) {
        expect("real_extraction", nodes(player) == 4 && count(player.serverLevel(), A, Blocks.AIR) == 4,
                "游戏抽取四个真实金块，不注入账本");
    }

    private static void site(ServerLevel level, BlockPos altar) {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            level.setBlockAndUpdate(altar.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            for (int y = 0; y <= 4; y++) level.setBlockAndUpdate(altar.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(altar, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
    }

    private static void teleport(ServerPlayer player, ServerLevel level, BlockPos altar) {
        player.teleportTo(level, altar.getX() + 0.5, altar.getY() + 1, altar.getZ() - 4.5, 0, 30);
    }
    private static int count(ServerLevel level, BlockPos altar, Block block) {
        int count = 0;
        for (int i = 0; i < 4; i++) if (level.getBlockState(altar.offset(RiftRitualBlockExtraction.NEAR_OFFSETS[i])).is(block)) count++;
        return count;
    }
    private static int nodes(ServerPlayer player) {
        RiftRitualRuntime.persist(player);
        var tag = RiftRitualSavedData.get(player.getServer()).entry(player.getUUID());
        return tag == null ? 0 : tag.getList("Nodes", Tag.TAG_COMPOUND).size();
    }
    private static PlayerModificationData data(ServerPlayer player) { return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA); }
    private static InstalledModification grant(ServerPlayer player, String name) {
        var mod = ModificationRegistry.grantModification(player, ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, name));
        if (mod == null) throw new IllegalStateException("真实模板安装失败: " + name);
        return mod;
    }
    private static void expect(String name, boolean pass, String detail) {
        AutoShotSupport.check(PREFIX, name, pass, detail);
        if (!pass) throw new IllegalStateException(name + ": " + detail);
    }
    private static String after(ServerPlayer player, int ticks, Function<ServerPlayer, String> check) {
        long now = player.getServer().overworld().getGameTime();
        if (due < 0) due = now + ticks;
        return now < due ? WAIT : check.apply(player);
    }
    private static void run(Minecraft mc, Function<ServerPlayer, String> check) { pending = AutoShotSupport.runOnServer(mc, check); }
    private static void next() { step++; stepTicks = 0; due = -1; }
    private static void fail(Minecraft mc, String reason) {
        done = true; mc.options.keyJump.setDown(false); mc.options.keyShift.setDown(false);
        AutoShotSupport.fail(mc, PREFIX, "step=" + step + " " + reason, () -> mc.execute(mc::stop));
    }
}
