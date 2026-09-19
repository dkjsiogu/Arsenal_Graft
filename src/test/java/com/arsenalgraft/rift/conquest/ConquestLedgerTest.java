package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 维度进度、多人分产与永久缺失共用账本的行为回归。 */
class ConquestLedgerTest {
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation IRON = ResourceLocation.withDefaultNamespace("iron_ingot");
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    @Test
    void destructionApprovalFollowsOneSiteAndLegacyConstructionWaitsForConsent() {
        var layout = new CoreLayout(new net.minecraft.core.BlockPos(8, 70, 8),
                com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL, 1, false, 0);
        var core = new CoreRecord(A, OVERWORLD, layout.center(), layout);
        core.begin();
        assertEquals(CoreRecord.Status.PREVIEW, core.status());
        assertFalse(core.destructionApproved());
        core.approveDestruction(); core.begin();
        assertEquals(CoreRecord.Status.CHECKING, core.status());
        core.status = CoreRecord.Status.CLEARING; core.cleared = 8193; core.warningUntil = 500;
        core.placed.put(layout.center().below().asLong(), IRON);
        CoreRecord restored = CoreRecord.load(core.save(true));
        assertTrue(restored.destructionApproved());
        assertEquals(CoreRecord.Status.CLEARING, restored.status());
        assertEquals(8193, restored.cleared()); assertEquals(500, restored.warningUntil());
        assertEquals(core.placed, restored.placed);
        restored.requested = new CoreLayout(layout.center(), layout.route(), 3, false, 0);
        restored.begin();
        assertEquals(CoreRecord.Status.CHECKING, restored.status(), "同一终局范围内的成长沿用授权");
        assertEquals(0, restored.cleared());
        restored.preview(new CoreLayout(layout.center().above(4), layout.route(), 3, false, 0), layout.center());
        assertFalse(restored.destructionApproved());
        restored.preview(layout, layout.center());
        assertFalse(restored.destructionApproved(), "移动回原位也不能复活已经失效的授权");
        for (var status : List.of(CoreRecord.Status.CHECKING, CoreRecord.Status.WARNING, CoreRecord.Status.REMOVING,
                CoreRecord.Status.CLEARING, CoreRecord.Status.BUILDING)) {
            CompoundTag old = core.save(true);
            old.remove("DestructionApproval"); old.putString("Status", status.name());
            var legacy = CoreRecord.load(old);
            assertEquals(CoreRecord.Status.PREVIEW, legacy.status());
            assertEquals(core.placed, legacy.placed, "旧记录未授权时不拆除已有构件");
        }
        core.dismantle();
        CompoundTag old = core.save(true); old.remove("DestructionApproval");
        assertEquals(CoreRecord.Status.REMOVING, CoreRecord.load(old).status(), "普通拆除只处理登记构件");
    }

    @Test
    void buildHoldRejectsEarlyCommitInterruptionsAndStaleSelections() {
        var layout = new CoreLayout(new net.minecraft.core.BlockPos(8, 70, 8),
                com.arsenalgraft.rift.RiftRitualRoute.FLESH, 1, false, 0);
        var core = new CoreRecord(A, OVERWORLD, layout.center(), layout);
        var hold = new CoreBuildConfirmation.Hold(core.id(), layout, core.seed(), B, 100);
        assertTrue(hold.matches(core, B)); assertFalse(hold.matches(core, C));
        assertFalse(hold.ready(100)); assertFalse(hold.continuous(99));
        for (int now = 105; now <= 155; now += 5) {
            assertTrue(hold.continuous(now)); hold.heartbeat(now);
            assertFalse(hold.ready(now));
        }
        assertTrue(hold.ready(160)); assertTrue(hold.ready(170));
        assertFalse(hold.ready(171), "超过允许的心跳间隔不能提交旧确认");
        assertFalse(hold.matches(new CoreRecord(A, OVERWORLD, layout.center(), layout), B));
        core.preview(new CoreLayout(layout.center(), layout.route(), 1, false, 1), core.seed());
        assertFalse(hold.matches(core, B));
        core.preview(layout, core.seed().east());
        assertFalse(hold.matches(core, B));
    }

    @Test
    void firstVictoryPaysOnceAndNewQualificationDoesNotRepeatTheAward() {
        ConquestSavedData data = new ConquestSavedData();
        assertTrue(data.victory(OVERWORLD, 1, List.of(A)));
        assertEquals(640, data.account(A).count(IRON));
        assertTrue(data.victory(OVERWORLD, 1, List.of(B)));
        assertTrue(data.victory(OVERWORLD, 1, List.of(A)));
        assertEquals(640, data.account(A).count(IRON));
        assertEquals(0, data.account(B).count(IRON));
        assertEquals(2, data.dimension(OVERWORLD).units().size());
        assertFalse(data.victory(OVERWORLD, 3, List.of(A)));
        var cloneId = ResourceLocation.parse("arsenalgraft:realm/" + UUID.randomUUID());
        var clone = data.dimension(cloneId);
        clone.bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        assertTrue(data.victory(cloneId, 1, List.of(C)));
        assertEquals(640, data.account(C).count(IRON));
        assertEquals(1, clone.stage()); assertEquals(2, data.dimension(OVERWORLD).units().size());
        assertEquals(640, data.account(A).count(IRON));
        var restored = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertEquals(OVERWORLD, restored.dimension(cloneId).source());
        assertEquals(clone.sources(), restored.dimension(cloneId).sources());
        assertFalse(restored.dimension(cloneId).snapshot().contains("Profile"), "周期快照不能重发完整来源目录");
        assertThrows(IllegalStateException.class, () -> clone.bindSource(ResourceLocation.parse("minecraft:the_nether"),
                ConquestDimensions.get(ResourceLocation.parse("minecraft:the_nether"))));
        var definition = ConquestCatalog.readData("dimensions/overworld").getAsJsonObject();
        assertEquals(1, ConquestDimensions.get(OVERWORLD).sources().stream()
                .filter(source -> source.resource().toString().equals("arsenalgraft:enchanted/book")).count(),
                "普通书和附魔书的战利品不能注册两条相同产线");
        definition.addProperty("difficulty", -1);
        assertThrows(IllegalArgumentException.class, () -> ConquestDimensions.parse(definition));
    }

    @Test
    void thirdsKeepTheirRemaindersAcrossFrequentSettlementAndSave() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A, B, C));
        for (int tick = 0; tick < 1200; tick++) {
            data.tick(Set.of(A));
            data.settleAll();
            if (tick == 599) data = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        }
        // 640 首胜 + 32 生产 = 672，总资源按三人精确分成 224。
        assertEquals(224, data.account(A).count(IRON));
        assertEquals(224, data.account(B).count(IRON));
        assertEquals(224, data.account(C).count(IRON));
        assertEquals(BigInteger.ZERO, data.account(A).balances().get(IRON).numerator());
    }

    @Test
    void ownershipTransferSplitsTimeAndNeverMovesExistingStock() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A, B));
        for (int i = 0; i < 600; i++) data.tick(Set.of(A, B));
        assertEquals(1, data.transferAll(OVERWORLD, A, B));
        assertEquals(328, data.account(A).count(IRON));
        for (int i = 0; i < 600; i++) data.tick(Set.of(A, B));
        data.settleAll();
        assertEquals(328, data.account(A).count(IRON));
        assertEquals(344, data.account(B).count(IRON));
        assertEquals(0, data.transferAll(OVERWORLD, A, B));
        data.victory(OVERWORLD, 1, List.of(A));
        assertEquals(0, data.dimension(OVERWORLD).heldUnits(A));
    }

    @Test
    void noPlayersMeansNoProductionClock() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A));
        for (int i = 0; i < 1200; i++) data.tick(Set.of());
        data.settleAll();
        assertEquals(0, data.clock());
        assertEquals(640, data.account(A).count(IRON));
    }

    @Test
    void dormancyExcludesIncomeButNotConsentAndDoesNotRestoreStolenUnits() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A, B));
        DimensionConquest dim = data.dimension(OVERWORLD);
        assertEquals(Set.of(B), dim.nextActive(DimensionConquest.DORMANCY_TICKS, Set.of(B)));
        assertFalse(dim.soleOwner(B));
        data.transferAll(OVERWORLD, A, B);
        assertTrue(dim.soleOwner(B));
        assertEquals(Set.of(B), dim.nextActive(DimensionConquest.DORMANCY_TICKS, Set.of(A, B)));
    }

    @Test
    void lossSettlesToTheExactTickAndStopsOnlyItsOwnSource() {
        ConquestSavedData data = new ConquestSavedData();
        for (int stage = 1; stage <= 6; stage++) data.victory(OVERWORLD, stage, List.of(A));
        ResourceLocation diamond = ResourceLocation.withDefaultNamespace("diamond");
        long start = data.account(A).count(diamond);
        for (int i = 0; i < 600; i++) data.tick(Set.of(A));
        assertTrue(data.recordLoss(OVERWORLD, "diamond_vein", new CompoundTag()));
        assertEquals(start + 4096, data.account(A).count(diamond));
        long iron = data.account(A).count(IRON);
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(start + 4096, data.account(A).count(diamond));
        assertEquals(iron + 1_048_576, data.account(A).count(IRON));
        assertFalse(data.recordLoss(OVERWORLD, "diamond_vein", new CompoundTag()));
    }

    @Test
    void bovineLossLeavesExactlyOneQuarterOfLeather() {
        ConquestSavedData data = new ConquestSavedData();
        for (int stage = 1; stage <= 6; stage++) data.victory(OVERWORLD, stage, List.of(A));
        ResourceLocation leather = ResourceLocation.withDefaultNamespace("leather");
        long before = data.account(A).count(leather);
        data.recordLoss(OVERWORLD, "bovine_life", new CompoundTag());
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(before + 131_072, data.account(A).count(leather));
    }

    @Test
    void multibillionPaymentIsAtomicAndPersistsBeyondIntegerRange() {
        ResourceAccount account = new ResourceAccount();
        account.credit(IRON, 2_147_483_648L);
        assertFalse(account.pay(Map.of(IRON, 2_147_483_649L)));
        assertEquals(2_147_483_648L, account.count(IRON));
        account = ResourceAccount.load(account.save());
        assertTrue(account.pay(Map.of(IRON, 2_147_483_648L)));
        assertEquals(0, account.count(IRON));
        assertFalse(account.pay(Map.of(IRON, -1L)));
    }

    @Test
    void overflowAndInvalidFractionsPreserveTheOriginalBalance() {
        ResourceAccount account = new ResourceAccount();
        account.credit(IRON, Long.MAX_VALUE);
        assertThrows(ArithmeticException.class, () -> account.credit(IRON, 1));
        assertThrows(ArithmeticException.class, () -> account.creditFraction(IRON, BigInteger.ONE, BigInteger.ONE));
        assertThrows(IllegalArgumentException.class, () -> account.creditFraction(IRON, BigInteger.ONE, BigInteger.ZERO));
        assertEquals(Long.MAX_VALUE, account.count(IRON));
    }

    @Test
    void explicitGiftsConserveStockAndRejectReplayedOrStaleOwnership() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A, B));
        long before = data.account(A).count(IRON) + data.account(B).count(IRON);
        UUID payment = UUID.randomUUID();
        assertTrue(data.giveResource(payment, A, B, IRON, 100));
        assertFalse(data.giveResource(payment, A, B, IRON, 100));
        assertFalse(data.giveResource(UUID.randomUUID(), A, B, IRON, Long.MAX_VALUE));
        assertFalse(data.giveResource(UUID.randomUUID(), A, B, IRON, -1));
        assertEquals(before, data.account(A).count(IRON) + data.account(B).count(IRON));
        long version = data.dimension(OVERWORLD).ownershipVersion();
        assertTrue(data.giveUnit(UUID.randomUUID(), OVERWORLD, A, A, B, version));
        assertFalse(data.giveUnit(UUID.randomUUID(), OVERWORLD, A, B, C, version));
        data = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertFalse(data.giveResource(payment, A, B, IRON, 100));
        assertEquals(2, data.dimension(OVERWORLD).heldUnits(B));
        ResourceAccount rich = data.account(C);
        rich.credit(IRON, Long.MAX_VALUE);
        ConquestSavedData loaded = data;
        long sender = data.account(B).count(IRON);
        assertThrows(ArithmeticException.class, () -> loaded.giveResource(UUID.randomUUID(), B, C, IRON, 1));
        assertEquals(sender, data.account(B).count(IRON));
    }

    @Test
    void livingOutputReplacesOnlyTheChosenSpeciesAndSurvivesSaving() {
        ConquestSavedData data = new ConquestSavedData();
        for (int stage = 1; stage <= 6; stage++) data.victory(OVERWORLD, stage, List.of(A));
        ResourceLocation leather = ResourceLocation.withDefaultNamespace("leather");
        ResourceLocation cow = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "living/cow");
        long before = data.account(A).count(leather);
        assertTrue(data.setLivingMode(A, OVERWORLD, "cow", true));
        data = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertTrue(data.livingMode(A, OVERWORLD, "cow"));
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(1, data.account(A).count(cow));
        assertEquals(before + 327_680, data.account(A).count(leather));
        assertFalse(data.setLivingMode(A, OVERWORLD, "not_a_species", true));
        data.recordLoss(OVERWORLD, "bovine_life", new CompoundTag());
        long liveBefore = data.account(A).count(cow);
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(liveBefore, data.account(A).count(cow));
    }

    @Test
    void worldPartsKeepTheirCostsIdentityAndNonStackingCapacity() {
        assertEquals(9, WorldPart.ALL.size());
        WorldPart end = WorldPart.ALL.get("end_stone");
        assertEquals(2_147_483_648L, end.costs().get(ResourceLocation.withDefaultNamespace("end_stone")));
        assertTrue(end.blocks().containsAll(Set.of("minecraft:end_stone", "minecraft:chorus_plant", "minecraft:chorus_flower")));
        assertFalse(end.blocks().contains("minecraft:bedrock"));
        assertFalse(WorldPart.ALL.get("soul_sand").blocks().contains("minecraft:soul_soil"));
        assertTrue(WorldPart.ALL.get("chorus_growth").unavailable(Set.of("end_stone")));
        var template = com.arsenalgraft.api.ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "governance_relay")).build();
        var first = new com.arsenalgraft.api.InstalledModification(template);
        var second = new com.arsenalgraft.api.InstalledModification(template);
        first.bindWorldPart("sculk_memory"); second.bindWorldPart("shulker_life");
        var base = com.arsenalgraft.body.BodyHostProfile.PLAYER;
        var enhanced = WorldPartBenefits.capacity(base, List.of(first, second));
        base.capacity().forEach((key, value) -> assertEquals(value * 4, enhanced.capacity(key)));
        assertEquals(base.slots(), enhanced.slots());
        assertThrows(IllegalStateException.class, () -> first.bindWorldPart("diamond_vein"));
        first.setActive(false); second.setActive(false);
        assertEquals(base, WorldPartBenefits.capacity(base, List.of(first, second)));
        var heat = new com.arsenalgraft.body.BodySignalNetwork();
        var signal = com.arsenalgraft.body.BodySignal.HEAT;
        heat.addDecayingState(signal, 40, "test", null);
        heat.setHeatCapacity(4);
        assertEquals(10, heat.read(signal).orElseThrow().strength());
        heat.addDecayingState(signal, 40, "test", null);
        assertEquals(20, heat.read(signal).orElseThrow().strength());
        heat.setHeatCapacity(1);
        assertEquals(80, heat.read(signal).orElseThrow().strength());
    }

    @Test
    void everyCoreStageHasConnectedWalkableNodesAndItsActualChunkSpan() {
        assertEquals(3, com.arsenalgraft.rift.RiftRitualRoute.values().length);
        for (var route : com.arsenalgraft.rift.RiftRitualRoute.values()) for (int stage = 1; stage <= 6; stage++) {
            for (boolean low : List.of(false, true)) for (int rotation = 0; rotation < 4; rotation++) {
                var layout = new CoreLayout(new net.minecraft.core.BlockPos(8, 100, 8), route, stage, low, rotation);
                var blueprint = CoreBlueprint.create(layout);
                var blocks = blueprint.blocks();
                String context = route + " S" + stage + " low=" + low;
                int minX = blocks.keySet().stream().mapToInt(net.minecraft.core.BlockPos::getX).min().orElseThrow();
                int maxX = blocks.keySet().stream().mapToInt(net.minecraft.core.BlockPos::getX).max().orElseThrow();
                assertEquals(layout.width(), maxX - minX + 1, context);
                assertEquals(layout.chunks(), blocks.keySet().stream().map(net.minecraft.world.level.ChunkPos::new).distinct().count(), context);
                assertTrue(java.util.Collections.disjoint(blocks.keySet(), blueprint.clearance()), context);
                var reachable = new java.util.HashSet<net.minecraft.core.BlockPos>();
                var queue = new java.util.ArrayDeque<net.minecraft.core.BlockPos>();
                queue.add(layout.node(0)); reachable.add(layout.node(0));
                while (!queue.isEmpty()) {
                    var at = queue.remove();
                    for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int rise = -1; rise <= 1; rise++) {
                        var next = at.relative(direction).offset(0, rise, 0);
                        if (blocks.containsKey(next.below()) && !blocks.containsKey(next) && !blocks.containsKey(next.above())
                                && !blocks.containsKey(at.above(rise > 0 ? 2 : 1)) && reachable.add(next)) queue.add(next);
                    }
                }
                for (int node = 0; node <= 4; node++) assertTrue(reachable.contains(layout.node(node)), context + " node=" + node);
                // 在真实前线外缘检查防坠墙，入口必须仍可从中枢步行到达。
                for (int node = 1; node <= 4; node++) {
                    int half = layout.width() / 2;
                    int x = node == 2 ? half - 7 : node == 4 ? -half + 7 : 0;
                    int z = node == 1 ? -half + 7 : node == 3 ? half - 7 : 0;
                    int y = layout.node(node).getY() - layout.center().getY();
                    for (int edge = -4; edge <= 4; edge++) {
                        var left = layout.at(x + (node % 2 == 1 ? -5 : edge), y, z + (node % 2 == 1 ? edge : -5));
                        var right = layout.at(x + (node % 2 == 1 ? 5 : edge), y, z + (node % 2 == 1 ? edge : 5));
                        assertGuardedOrWalkable(left, blocks, reachable, context);
                        assertGuardedOrWalkable(right, blocks, reachable, context);
                    }
                    for (int head = 0; head < 6; head++) {
                        assertFalse(blocks.containsKey(layout.node(node).above(head)), context + " 首领净空");
                    }
                    if (route == com.arsenalgraft.rift.RiftRitualRoute.MAGIC && node >= 3) {
                        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                            var at = layout.node(node).offset(dx, 0, dz);
                            assertTrue(blocks.containsKey(at.below()), context + " 高层前线完整平面 " + at);
                            for (int head = 0; head < 6; head++) {
                                assertFalse(blocks.containsKey(at.above(head)), context + " 高层前线净空 " + at);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void assertGuardedOrWalkable(net.minecraft.core.BlockPos at,
            Map<net.minecraft.core.BlockPos, CoreBlueprint.Part> blocks,
            Set<net.minecraft.core.BlockPos> reachable, String context) {
        if (blocks.containsKey(at)) assertTrue(blocks.containsKey(at.above()), context + " 围挡高度 " + at);
        else {
            boolean levelEntry = blocks.containsKey(at.below()) && reachable.contains(at);
            boolean stepEntry = blocks.containsKey(at.below(2)) && reachable.contains(at.below());
            assertTrue(levelEntry || stepEntry, context + " 侧向入口有地板或一格台阶且实际连通 " + at);
        }
    }
}
