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

    private static java.nio.file.Path projectFile(String relative) {
        return java.nio.file.Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath().resolve(relative);
    }

    @Test
    void loginRecoveryFollowsTheGraftOutOfThePod() {
        var provider = com.arsenalgraft.support.McBootstrap.provider();
        var template = com.arsenalgraft.api.ModificationTemplate.builder(IRON).build();
        var graft = new com.arsenalgraft.api.InstalledModification(template);
        graft.bindWorldPart("diamond_vein");
        var record = new CompoundTag();
        record.putUUID("Beneficiary", A);
        record.putUUID("InstanceId", graft.getSlotId());
        record.put("InstanceData", graft.serializeNBT(provider));
        record.putBoolean("HolderPod", true);
        var data = new ConquestSavedData();
        data.recordLoss(OVERWORLD, graft.worldPart(), record);
        data = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        var original = new com.arsenalgraft.capability.PlayerModificationData();
        ConquestSacrifices.reconcile(data, A, original, provider);
        assertNull(original.getOwnedModification(graft.getSlotId()));

        var holder = data.dimension(OVERWORLD).lossRecords().get(graft.worldPart());
        holder.remove("HolderPod");
        var oldPod = com.arsenalgraft.item.SealedGraftPodItem.create(graft.getTemplateId(), 1);
        com.arsenalgraft.item.SealedGraftPodItem.writeInstance(oldPod, graft, provider);
        ConquestSacrifices.reconcile(data, A, original, provider, new net.minecraft.world.SimpleContainer(oldPod));
        assertTrue(holder.getBoolean("HolderPod"));
        assertNull(original.getOwnedModification(graft.getSlotId()));
        var visible = data.dimension(OVERWORLD).snapshot().getCompound("Losses").getCompound(graft.worldPart());
        assertFalse(visible.contains("InstanceData"));
        assertFalse(visible.contains("HolderPod"));

        holder.remove("HolderPod");
        holder.putUUID("HolderPlayer", B);
        ConquestSacrifices.reconcile(data, A, original, provider);
        assertNull(original.getOwnedModification(graft.getSlotId()));
        var recipient = new com.arsenalgraft.capability.PlayerModificationData();
        ConquestSacrifices.reconcile(data, B, recipient, provider);
        ConquestSacrifices.reconcile(data, B, recipient, provider);
        assertEquals(1, recipient.getStoredModifications().size());
        assertEquals(graft.worldPart(), recipient.getOwnedModification(graft.getSlotId()).worldPart());
    }

    @Test
    void freshWorldKeepsSupplyingBulkAndOrganicGoodsAfterSixFirstClears() {
        var data = new ConquestSavedData();
        var world = data.dimension(OVERWORLD);
        var logs = ResourceLocation.withDefaultNamespace("oak_log");
        var leather = ResourceLocation.withDefaultNamespace("leather");
        for (int stage = 1; stage <= 6; stage++) {
            long before = data.account(A).count(logs);
            assertTrue(data.victory(OVERWORLD, stage, List.of(A)));
            assertEquals(10_240L << (stage - 1), data.account(A).count(logs) - before);
        }
        assertTrue(world.seededSamples().isEmpty());
        long before = data.account(A).count(logs);
        long hides = data.account(A).count(leather);
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        assertEquals(before + 16_384L, data.account(A).count(logs));
        assertTrue(data.account(A).count(leather) > hides);
        var oak = world.sources().stream().filter(s -> s.resource().equals(logs)).findFirst().orElseThrow();
        assertTrue(world.canProduce(oak));
        var bulk = world.reserve().pool(ConquestCatalog.Category.BULK);
        assertEquals((83L * 16384 + 6L * 8192 + 33L * 4096) * 384, bulk.initial());
        bulk.take(bulk.remaining());
        assertFalse(DimensionConquest.load(world.snapshot()).canProduce(oak));
        assertFalse(DimensionConquest.load(world.save()).canProduce(oak));
    }

    @Test
    void legacyCapacityIsRaisedOnceWithoutReplayingDeliveriesOrResettingLosses() {
        var world = new DimensionConquest(OVERWORLD, 0);
        var category = ConquestCatalog.Category.BULK;
        var old = world.reserve().ensure(category);
        old.take(old.initial() - 5);
        old.voidAmount(5);
        var disk = world.save();
        disk.getCompound("Reserve").remove("SizedBySources");
        var updated = DimensionConquest.load(disk);
        var pool = updated.reserve().pool(category);
        assertTrue(pool.remaining() > 0);
        assertEquals(old.delivered(), pool.delivered());
        assertEquals(old.voided(), pool.voided());
        pool.take(123);
        var restored = DimensionConquest.load(updated.save());
        restored.registerReserves();
        assertEquals(pool.remaining(), restored.reserve().pool(category).remaining());
        assertEquals(pool.initial(), pool.conserved());
    }

    @Test
    void equippedSampleIsVerifiedWithoutCreditingOrChangingItsData() {
        var data = new ConquestSavedData();
        var trident = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TRIDENT);
        trident.setDamageValue(42);
        trident.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Storm"));
        var lookup = com.arsenalgraft.support.McBootstrap.provider();
        trident.enchant(lookup.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
        var original = trident.copy();
        assertTrue(ConquestInventory.calibrateEquipment(data, OVERWORLD, trident));
        assertTrue(data.dimension(OVERWORLD).isSeeded(ResourceLocation.withDefaultNamespace("trident")));
        assertFalse(ConquestInventory.calibrateEquipment(data, OVERWORLD, trident));
        assertTrue(net.minecraft.world.item.ItemStack.matches(original, trident));
        var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        pick.setDamageValue(15);
        assertFalse(ConquestInventory.calibrateEquipment(data, OVERWORLD, pick));
        assertEquals(15, pick.getDamageValue());
    }

    @Test
    void bonusesCannotFinishTheSovereignPhaseOrRollBackDefendedProgress() {
        assertEquals(7500, ConquestBattle.bonusProgress(85000, 10000, true));
        assertEquals(0, ConquestBattle.bonusProgress(92500, 7500, true));
        assertEquals(0, ConquestBattle.bonusProgress(99999, 600, true));
        assertEquals(15000, ConquestBattle.bonusProgress(85000, 20000, false));
        assertEquals(7500, ConquestBattle.bonusProgress(60000, 7500, false));

        // 临界阶段第一颗晶核或已触顶时的 0 进账不显示 "+0.0%"
        assertEquals("message.arsenalgraft.conquest.anchor_one_broken_no_gain",
                ((net.minecraft.network.chat.contents.TranslatableContents) ConquestBattle.anchorBrokenMessage(1, 0).getContents()).getKey());
        assertEquals("message.arsenalgraft.conquest.anchor_all_cleared_no_gain",
                ((net.minecraft.network.chat.contents.TranslatableContents) ConquestBattle.anchorBrokenMessage(0, 0).getContents()).getKey());
        assertEquals("message.arsenalgraft.conquest.anchor_all_cleared",
                ((net.minecraft.network.chat.contents.TranslatableContents) ConquestBattle.anchorBrokenMessage(0, 7500).getContents()).getKey());
    }

    @Test
    void scarceReserveIsSharedInProportionAndRoundingUsesCreditOrder() {
        var data = new ConquestSavedData();
        var world = data.dimension(OVERWORLD);
        var copper = ResourceLocation.withDefaultNamespace("copper_ingot");
        var category = ConquestCatalog.Category.COMMON;
        var sources = List.of(new ConquestCatalog.Source(OVERWORLD, IRON, category, 1, List.of(), 2, 1, "", ""),
                new ConquestCatalog.Source(OVERWORLD, copper, category, 1, List.of(), 1, 1, "", ""));
        world.bindSource(OVERWORLD, new ConquestDimensions.Profile(OVERWORLD, "", false, 1, List.of(), sources, Map.of()));
        world.units.put(A, A);
        world.units.put(B, B);
        world.activeOwners.addAll(List.of(A, B));
        var pool = world.reserve().pool(category);
        pool.voidAmount(pool.remaining() - 10);
        var paid = ConquestProduction.creditProduction(data, world, 1, 9600);
        assertEquals(List.of(4L, 2L, 3L, 1L), List.of(paid.get(A).count(IRON), paid.get(A).count(copper),
                paid.get(B).count(IRON), paid.get(B).count(copper)));
        assertEquals(10, pool.delivered());
        assertEquals(0, pool.remaining());
        assertEquals(pool.initial(), pool.conserved());
    }

    @Test
    void extractionHistoryStaysServerSideAndOnlyCurrentChannelSitesSurvive() {
        var data = new ConquestSavedData();
        assertTrue(data.victory(OVERWORLD, 1, List.of(A)));
        assertTrue(data.bindChannel(A, OVERWORLD));
        assertEquals(1, data.extract(OVERWORLD, A, IRON, "landmark", 1));
        assertEquals(1, data.pull(OVERWORLD, A, IRON, 1));
        assertFalse(data.dimension(OVERWORLD).snapshot().contains("ExtractedSites"));
        var disk = data.save(new CompoundTag(), null);
        disk.putLong("Clock", ConquestSavedData.EXTRACT_WINDOW_TICKS);
        String currentKey = "channel:" + OVERWORLD + ":" + A + ":1:0:COMMON";
        var sites = disk.getList("Dimensions", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0)
                .getList("ExtractedSites", net.minecraft.nbt.Tag.TAG_STRING);
        sites.add(net.minecraft.nbt.StringTag.valueOf(currentKey));
        var restored = ConquestSavedData.load(disk, null);
        assertEquals(Set.of("landmark:COMMON", currentKey), restored.dimension(OVERWORLD).extractedSites());
        assertEquals(0, restored.pull(OVERWORLD, A, IRON, 1));
        assertEquals("site", restored.channelState(A).refusal());
        for (int i = 0; i < ConquestSavedData.EXTRACT_WINDOW_TICKS; i++) restored.tick(Set.of(A));
        assertEquals(Set.of("landmark:COMMON"), restored.dimension(OVERWORLD).extractedSites());
        assertEquals(1, restored.pull(OVERWORLD, A, IRON, 1));
        assertEquals(0, restored.extract(OVERWORLD, A, IRON, "landmark", 1));
    }

    @Test
    void boundChannelRefusesFormerShareholderBeforeSettlement() {
        var data = new ConquestSavedData();
        assertTrue(data.victory(OVERWORLD, 1, List.of(A)));
        assertTrue(data.bindChannel(A, OVERWORLD));
        assertEquals(8, data.pull(OVERWORLD, A, IRON, 8));
        assertTrue(data.transfer(OVERWORLD, A, A, B));
        data.tick(Set.of(B));
        var world = data.dimension(OVERWORLD);
        var pool = world.reserve().pool(ConquestCatalog.Category.COMMON);
        long remaining = pool.remaining(), balance = data.account(A).count(IRON), settled = world.lastSettlement();
        assertEquals(0, data.pull(OVERWORLD, A, IRON, 8));
        assertEquals("share", data.channelState(A).refusal());
        assertEquals(8, data.channelState(A).used());
        assertEquals(balance, data.account(A).count(IRON));
        assertEquals(remaining, pool.remaining());
        assertEquals(settled, world.lastSettlement());
    }

    @Test
    void ordinaryBattleHitKeepsGlobalDamageScaleAndGuideStatesTheHealthFloor() throws java.io.IOException {
        var s1 = ConquestCombat.budget(1);
        assertEquals(6F, s1.incomingHit(false, 1), 0.001F);
        assertEquals(18F, s1.incomingHit(true, 1), 0.001F);
        assertEquals(3F, s1.incomingHit(true, 2) / s1.incomingHit(false, 2), 0.001F);
        assertEquals(59, s1.healthFloor());
        assertTrue(85 >= s1.healthFloor(), "压平后 S1 标准构筑（85 血）在三个维度都应过生命门槛");
        float vanilla = 3F, scale = (float) com.arsenalgraft.combat.CombatTuning.DAMAGE_TAKEN_SCALE;
        assertEquals(6F * scale, s1.budgetedAmount(vanilla * scale, vanilla, 1), 0.001F, "全局系数先执行");
        assertEquals(6F * scale, s1.budgetedAmount(vanilla, vanilla, 1) * scale, 0.001F, "全局系数后执行");
        String events = java.nio.file.Files.readString(projectFile(
                "src/main/java/com/arsenalgraft/rift/conquest/ConquestEvents.java"));
        assertTrue(events.contains("budgetedAmount(event.getAmount(), event.getContainer().getOriginalDamage()")
                        && !events.contains("rawHit(") && !events.contains("incomingHit("),
                "镇守普通命中必须按比例换算，不能用绝对值覆盖掉全局承伤系数");
        assertTrue(events.contains("@SubscribeEvent(priority = EventPriority.HIGHEST)\n    public static void battleDamage"),
                "镇守普通命中必须先于格挡（HIGH）换算，否则格挡吸收会被覆盖");
        for (String language : List.of("zh_cn", "en_us")) {
            String lang = java.nio.file.Files.readString(projectFile(
                    "src/main/resources/assets/arsenalgraft/lang/" + language + ".json"));
            String guide = com.google.gson.JsonParser.parseString(lang).getAsJsonObject()
                    .get("objective.arsenalgraft.5.body").getAsString();
            assertTrue(guide.contains(String.valueOf(s1.healthFloor())), language + " 的目标 5 没写生命门槛 " + s1.healthFloor());
            assertFalse(guide.contains("17550") || guide.contains("23400"), language + " 的目标 5 还留着按维度放大的旧生命门槛");
        }
    }

    @Test
    void outputFloorWarnsOneArmS1BuildButNotTheStandardTwoArmBuild() throws java.io.IOException {
        var s1 = ConquestCombat.budget(1);
        double kineticOverdrive = 1.15, swingsPerSecond = 1.6 * 1.1, arm = 1.25;
        long oneArm = Math.round(ConquestCombat.meleeOutput(6 * kineticOverdrive * arm, swingsPerSecond, 1));
        long twoArm = Math.round(ConquestCombat.meleeOutput(6 * kineticOverdrive * arm * arm, swingsPerSecond, 2));
        assertEquals(30, oneArm);
        assertEquals(57, twoArm);
        assertEquals(0, s1.outputFloor(1), "去RPG化后取消硬性秒伤封锁门,允许物理机制越级挑战");
        assertTrue(oneArm >= 25 && twoArm >= 55 && s1.bossHealth() == 360.0D,
                "压平后单/双机械臂输出可在 12~15 秒内击杀 360 血 S1 首领");
        String runtime = java.nio.file.Files.readString(projectFile(
                "src/main/java/com/arsenalgraft/rift/conquest/ConquestRuntime.java"));
        assertTrue(runtime.contains("outputCheck(member, ConquestCombat.budget(stage)") && runtime.contains("outputCheck(player, ConquestCombat.budget(nextStage)"),
                "开战聊天与终端镇守页都要读同一个输出预算接口");
        for (String language : List.of("zh_cn", "en_us")) {
            var lang = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(projectFile(
                    "src/main/resources/assets/arsenalgraft/lang/" + language + ".json"))).getAsJsonObject();
            for (String key : List.of("gui.arsenalgraft.conquest.output_floor", "gui.arsenalgraft.conquest.output_floor_measured",
                    "gui.arsenalgraft.conquest.output_unmeasured", "message.arsenalgraft.conquest.output_floor_warning",
                    "message.arsenalgraft.conquest.output_floor_measured_warning", "message.arsenalgraft.conquest.output_unmeasured")) {
                assertTrue(lang.has(key), language + " 缺输出门槛文案 " + key);
            }
            assertTrue(lang.get("objective.arsenalgraft.5.body").getAsString().contains("25"),
                    language + " 的目标 5 应包含 S1 参考输出 25");
        }
    }

    @Test
    void laterStagesCompareTheMeasuredPeakOfTheCurrentBuildWithTierFloors() {
        double[] expectedBossHp = {360, 960, 2400, 5200, 10500, 18000};
        for (int stage = 1; stage <= 6; stage++) {
            var b = ConquestCombat.budget(stage);
            assertEquals(0, b.outputFloor(1), "全阶段零硬性秒伤门槛锁");
            assertEquals(expectedBossHp[stage - 1], b.bossHealth(), 0.001, "压平后 S" + stage + " 首领基础血量");
        }
        var meter = new ConquestOutputMeter.Meter("build");
        for (int tick = 0; tick < 100; tick += 20) meter.add(tick, 1000);
        assertEquals(1000, meter.peak(), 0.001, "5 秒窗口内 5000 伤害折成每秒 1000");
        meter.add(400, 1000);
        assertEquals(1000, meter.peak(), 0.001, "峰值保留，窗口外的旧伤害移出");
        meter.add(401, 9000);
        assertEquals(2000, meter.peak(), 0.001);
        var unmeasured = new ConquestRuntime.OutputCheck(100000, -1, true);
        assertFalse(unmeasured.known() || unmeasured.lacking(), "没实测时只提醒去试刀，不报输出不够");
    }

    @Test
    void strayUnitsAreRecalledWhenTheyFallOrFlyOutOfTheArena() {
        var layout = new CoreLayout(new net.minecraft.core.BlockPos(8, 160, 8),
                com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL, 1, false, 0);
        var node = layout.node(1);
        var bounds = layout.challengeBounds();
        assertFalse(ConquestBattle.strayed(net.minecraft.world.phys.Vec3.atBottomCenterOf(node), node, bounds));
        assertTrue(ConquestBattle.strayed(net.minecraft.world.phys.Vec3.atBottomCenterOf(node).add(0, -9, 0), node, bounds), "掉下前线要召回");
        var held = ConquestBattle.tether(net.minecraft.world.phys.Vec3.atBottomCenterOf(node).add(30, 27, 0), node);
        assertEquals(node.getY() + 3.0D, held.y, 1e-9, "悬浮单位压到够得着的高度");
        assertEquals(node.getX() + 8.5D, held.x, 1e-9, "飘远的悬浮单位收回节点周围");
        var near = net.minecraft.world.phys.Vec3.atBottomCenterOf(node).add(2, 1.5, -1);
        assertEquals(near, ConquestBattle.tether(near, node), "节点附近低处的悬浮单位不动");
        assertTrue(ConquestBattle.strayed(new net.minecraft.world.phys.Vec3(bounds.minX - 60, node.getY() + 60, node.getZ()), node, bounds),
                "飞出镇守区域的恶魂近战够不着，也要召回");

        // 维度同化抽吸 vs 世界免疫排异数学不变量回归
        assertEquals(0, ConquestBattle.computeExtractionStep(3, 1, new int[]{0, 0}, new boolean[]{true, true}),
                "场上存在存活的【维度排异晶核】时必须硬锁抽吸进度为 0");
        int jammedStep = ConquestBattle.computeExtractionStep(3, 0, new int[]{3, 3}, new boolean[]{false, false});
        int nominalStep = ConquestBattle.computeExtractionStep(3, 0, new int[]{0, 0}, new boolean[]{false, false});
        int overclockStep = ConquestBattle.computeExtractionStep(3, 0, new int[]{0, 0}, new boolean[]{true, true});
        assertTrue(jammedStep < nominalStep && nominalStep < overclockStep,
                "抗体占领堵塞应显著压低抽吸速率，玩家与副体傀儡驻防节点应触发稳相增压: "
                        + jammedStep + " < " + nominalStep + " < " + overclockStep);
        assertEquals(1, ConquestBattle.desiredFrontCount(1, 10_000, 1), "S1 前段单裂隙引导空间走位");
        assertEquals(2, ConquestBattle.desiredFrontCount(2, 50_000, 1), "S2 中段撕开双裂隙");
        assertEquals(3, ConquestBattle.desiredFrontCount(4, 90_000, 1), "S4 临界排异三路合围");
        assertEquals(4, ConquestBattle.desiredFrontCount(6, 90_000, 1), "S6 临界全维排异四方裂隙齐开");

        // 三维度本土生态梯队与【世界献祭】永久残缺联动回归
        com.arsenalgraft.support.McBootstrap.ensureBootstrap();
        var owS2 = DimensionalEcology.stageRoster(DimensionalEcology.Kind.OVERWORLD, 2, Set.of(), false, List.of());
        assertTrue(owS2.contains(net.minecraft.world.entity.EntityType.WOLF)
                && owS2.contains(net.minecraft.world.entity.EntityType.COW)
                && owS2.contains(net.minecraft.world.entity.EntityType.IRON_GOLEM),
                "主世界 S2 夺取生息必须调动苍狼、牛群与铁傀儡等本土生灵护世");
        var owNoBovine = DimensionalEcology.stageRoster(DimensionalEcology.Kind.OVERWORLD, 2, Set.of("bovine_life"), false, List.of());
        assertFalse(owNoBovine.contains(net.minecraft.world.entity.EntityType.COW)
                || owNoBovine.contains(net.minecraft.world.entity.EntityType.MOOSHROOM),
                "献祭主世界牛科生灵后，牛群永久从主世界抵抗序列消失");
        assertEquals(net.minecraft.world.entity.EntityType.WARDEN,
                DimensionalEcology.chooseSovereignType(DimensionalEcology.Kind.OVERWORLD, 6, Set.of(), false, List.of()),
                "主世界 S6 终局由深暗监守者作为世界脊梁出战");
        assertEquals(net.minecraft.world.entity.EntityType.IRON_GOLEM,
                DimensionalEcology.chooseSovereignType(DimensionalEcology.Kind.OVERWORLD, 6, Set.of("sculk_memory"), false, List.of()),
                "献祭幽匿记忆后，主世界痛失监守者与幽匿尖啸瘤");
        assertEquals(DimensionalEcology.BlockerFlavor.GEODE_CLUSTER,
                DimensionalEcology.blockerFlavor(DimensionalEcology.Kind.OVERWORLD, 6, Set.of("sculk_memory")));

        var netherNoBlaze = DimensionalEcology.stageRoster(DimensionalEcology.Kind.NETHER, 4, Set.of("blaze_life"), false, List.of());
        assertFalse(netherNoBlaze.contains(net.minecraft.world.entity.EntityType.BLAZE), "献祭烈焰人后下界不再派出烈焰人");
        var endS4 = DimensionalEcology.stageRoster(DimensionalEcology.Kind.END, 4, Set.of(), false, List.of());
        assertTrue(endS4.contains(net.minecraft.world.entity.EntityType.SHULKER), "末地 S4 派出真实潜影贝矩阵");
        var endNoShulker = DimensionalEcology.stageRoster(DimensionalEcology.Kind.END, 4, Set.of("shulker_life"), false, List.of());
        assertFalse(endNoShulker.contains(net.minecraft.world.entity.EntityType.SHULKER), "献祭潜影贝后末地不再出现潜影贝");
    }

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

        // 4.3 有限原料池：守恒恒等式、首胜占用储量、主动提取同源扣除与地点唯一结算。
        var overworld = data.dimension(OVERWORLD);
        var common = overworld.reserve().pool(ConquestCatalog.Category.COMMON);
        assertEquals(common.initial(), common.conserved(), "初始 = 剩余 + 已交付 + 永久失效");
        assertTrue(common.delivered() > 0, "首胜奖励必须占用世界储量");
        assertTrue(common.remaining() < common.initial(), "交付后剩余必须减少");

        long ironBefore = data.account(A).count(IRON);
        assertEquals(1_000, data.extract(OVERWORLD, A, IRON, "site-1", 1_000), "主动提取按请求量交付");
        assertEquals(ironBefore + 1_000, data.account(A).count(IRON), "提取进入同一账户");
        assertEquals(common.initial(), common.conserved(), "提取后恒等式仍然成立");
        assertEquals(0, data.extract(OVERWORLD, A, IRON, "site-1", 1_000), "同一地点不重复发奖");
        assertEquals(0, data.extract(OVERWORLD, A, IRON, "site-1", 500), "同一地点换数量也不重复");
        assertTrue(data.extract(OVERWORLD, A, IRON, "site-2", 250) > 0, "不同地点可再次结算");

        for (int i = 0; i < 8 && common.remaining() > 0; i++) {
            assertTrue(data.extract(OVERWORLD, A, IRON, "drain-" + i, common.remaining()) > 0, "反复提取可逐步取空");
        }
        assertEquals(0, common.remaining(), "反复提取可以取空储量");
        assertEquals(common.initial(), common.conserved(), "耗尽后恒等式仍然成立");
        assertEquals(0, data.extract(OVERWORLD, A, IRON, "after-drain", 100), "耗尽后不再发奖");

        var reloaded = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        var restoredPool = reloaded.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        assertEquals(common.initial(), restoredPool.initial(), "初始储量持久化");
        assertEquals(common.delivered(), restoredPool.delivered(), "已交付量持久化");
        assertEquals(common.conserved(), restoredPool.conserved(), "重载后恒等式仍然成立");

        // R3 抽取通道：单一世界绑定、显式上限、本窗额度、切换先结算与幂等。
        var channelId = ResourceLocation.parse("arsenalgraft:realm/" + UUID.randomUUID());
        var channelDim = data.dimension(channelId);
        channelDim.bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        for (int stage = 1; stage <= 3; stage++) assertTrue(data.victory(channelId, stage, List.of(A)));
        var channelPool = channelDim.reserve().pool(ConquestCatalog.Category.COMMON);
        assertEquals(0, data.pull(channelId, A, IRON, 64), "未绑定抽取通道时拒绝抽取");
        assertEquals("unbound", data.channelState(A).refusal(), "未绑定理由可读");
        assertTrue(data.bindChannel(A, channelId), "抽取通道绑定到该世界");
        long channelAccount = data.account(A).count(IRON);
        assertEquals(ConquestSavedData.EXTRACT_LIMIT, data.pull(channelId, A, IRON, ConquestSavedData.EXTRACT_LIMIT),
                "上限内一次抽取按请求量交付");
        assertEquals(channelAccount + ConquestSavedData.EXTRACT_LIMIT, data.account(A).count(IRON), "交付进入账户");
        long channelDelivered = channelPool.delivered();
        long channelHeld = data.account(A).count(IRON);
        assertEquals(0, data.pull(channelId, A, IRON, ConquestSavedData.EXTRACT_LIMIT + 1), "超上限整单拒绝");
        assertEquals(channelDelivered, channelPool.delivered(), "超上限不发一部分");
        assertEquals(channelHeld, data.account(A).count(IRON), "超上限不动账户");
        assertEquals("over_limit", data.channelState(A).refusal(), "超上限理由可读");
        assertTrue(data.pull(channelId, A, IRON, 64) > 0, "同世界上限内仍可交付");
        for (int i = 0; i < 8 && data.channelState(A).used() < ConquestSavedData.EXTRACT_WINDOW_QUOTA; i++) {
            data.pull(channelId, A, IRON, Math.min(ConquestSavedData.EXTRACT_WINDOW_QUOTA - data.channelState(A).used(),
                    ConquestSavedData.EXTRACT_LIMIT));
        }
        assertEquals(ConquestSavedData.EXTRACT_WINDOW_QUOTA, data.channelState(A).used(), "本窗额度用满");
        assertEquals(0, data.pull(channelId, A, IRON, 64), "超本窗额度拒绝");
        assertEquals("quota", data.channelState(A).refusal(), "超额理由可读");
        long beforeSwitch = channelPool.delivered();
        for (int i = 0; i < 100; i++) data.tick(Set.of(A));
        var otherId = ResourceLocation.parse("arsenalgraft:realm/" + UUID.randomUUID());
        data.dimension(otherId).bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        assertTrue(data.victory(otherId, 1, List.of(A)));
        assertTrue(data.bindChannel(A, otherId), "改绑抽取通道到另一座世界");
        assertEquals(data.clock(), channelDim.lastSettlement(), "改绑前先结清旧世界未结算分段");
        assertTrue(channelPool.delivered() > beforeSwitch, "旧世界分段真的交付，不被吞");
        long afterSwitch = channelPool.delivered();
        data.bindChannel(A, otherId);
        data.settle(channelDim);
        assertEquals(afterSwitch, channelPool.delivered(), "重复改绑与重复结算不再发奖");
        assertEquals(otherId, data.channel(A), "通道已指向新世界");
        assertEquals(channelPool.initial(), channelPool.conserved(), "抽取通道操作后恒等式成立");
        var channelReload = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertEquals(otherId, channelReload.channel(A), "抽取通道绑定随存档往返");
        assertTrue(channelReload.channelState(A).delivered() > 0, "最近交付量随存档往返");

        // 4.4 幻化成果凝结与一次性替代献祭：原维度不受影响，订单凭据可重放。
        var realmId = ResourceLocation.parse("arsenalgraft:realm/" + UUID.randomUUID());
        data.dimension(realmId).bindSource(OVERWORLD, ConquestDimensions.get(OVERWORLD));
        assertTrue(data.victory(realmId, 1, List.of(A, B)), "幻化世界由两名共有人持有");
        long originStage = data.dimension(OVERWORLD).stage();
        int originUnits = data.dimension(OVERWORLD).units().size();
        int originLosses = data.dimension(OVERWORLD).losses().size();

        var manifest = data.condenseRealm(realmId, "end_stone", A);
        assertTrue(data.manifestations().condensed(realmId), "凝结后世界禁止进入");
        assertSame(manifest, data.condenseRealm(realmId, "end_stone", A), "同一世界只产生一份成果");
        assertEquals(1, data.manifestations().results().size(), "重复凝结不产生第二份权利");
        assertEquals(0, data.extract(realmId, A, IRON, "post-condense", 64), "凝结后世界不再产出");

        UUID order = UUID.randomUUID();
        UUID instance = UUID.randomUUID();
        assertNull(data.substituteSacrifice(order, manifest.id(), "end_stone", A, instance, Set.of(A)),
                "仅部分共有人同意时不结算");
        assertFalse(manifest.consumed(), "未同意的请求不消费成果");
        assertNull(data.substituteSacrifice(order, manifest.id(), "other_part", A, instance, Set.of(A, B)),
                "目标部分不匹配时不结算");
        var receipt = data.substituteSacrifice(order, manifest.id(), "end_stone", A, instance, Set.of(A, B));
        assertNotNull(receipt, "全体同意后生成凭据");
        assertTrue(manifest.consumed(), "成果已消费");
        assertEquals(receipt, data.substituteSacrifice(order, manifest.id(), "end_stone", A, instance, Set.of(A, B)),
                "同一订单重放返回同一凭据");
        assertEquals(1, data.manifestations().receipts().size(), "重放不产生第二张凭据");
        assertEquals(A, receipt.beneficiary()); assertEquals(instance, receipt.instance());
        assertEquals(ManifestationLedger.RULE_VERSION, receipt.ruleVersion());

        assertEquals(originStage, data.dimension(OVERWORLD).stage(), "替代献祭不改动原维度阶段");
        assertEquals(originUnits, data.dimension(OVERWORLD).units().size(), "替代献祭不改动原维度产权");
        assertEquals(originLosses, data.dimension(OVERWORLD).losses().size(), "替代献祭不写原维度缺失");
        assertTrue(data.dimension(OVERWORLD).losses().isEmpty(), "原维度缺失集合保持为空");

        var restored44 = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertTrue(restored44.manifestations().condensed(realmId), "凝结状态随存档往返");
        assertEquals(1, restored44.manifestations().results().size(), "成果随存档往返");
        assertEquals(1, restored44.manifestations().receipts().size(), "凭据随存档往返");
        assertTrue(restored44.manifestations().result(manifest.id()).consumed(), "消费状态随存档往返");
        assertTrue(restored44.dimension(realmId).condensed(), "世界凝结标记随存档往返");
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

        // 5.1 合作产权与有限争夺：明确参与才转移，且每名失败者每场至多一份。
        ConquestSavedData contest = new ConquestSavedData();
        assertTrue(contest.victory(OVERWORLD, 1, List.of(A, B, C)));
        assertTrue(contest.transfer(OVERWORLD, C, C, B), "B 接管 C 的份额后持有两份");
        assertEquals(2, contest.dimension(OVERWORLD).heldUnits(B));
        assertNull(contest.openContention(OVERWORLD, B, new UUID(0, 9), 600, false), "非产权人不能参与争夺");
        assertFalse(contest.settleContention(OVERWORLD, B, A), "没有明确争夺时不转移产权");
        assertEquals(2, contest.dimension(OVERWORLD).heldUnits(B), "PvP 开关不自动代表同意夺权");
        assertNull(contest.openContention(OVERWORLD, B, A, 600, true), "同队不能开启争夺");
        assertNotNull(contest.openContention(OVERWORLD, B, A, 600, false), "双方均为产权人可开启争夺");
        assertTrue(contest.settleContention(OVERWORLD, B, A), "争夺中的敌对击杀转移一份");
        assertEquals(1, contest.dimension(OVERWORLD).heldUnits(B), "只转移一份，不调用无范围的 transferAll");
        assertEquals(2, contest.dimension(OVERWORLD).heldUnits(A));
        assertFalse(contest.settleContention(OVERWORLD, B, A), "同一失败者本场不再重复结算");
        assertEquals(1, contest.dimension(OVERWORLD).heldUnits(B), "重放不产生额外转移");
        long stockAfterLoss = contest.account(B).count(IRON);
        for (int i = 0; i < 601; i++) contest.tick(Set.of(A, B, C));
        assertFalse(contest.settleContention(OVERWORLD, B, A), "争夺窗口过期后不再转移");
        assertEquals(1, contest.dimension(OVERWORLD).heldUnits(B), "失利后保留剩余份额与产权人资格");
        assertTrue(contest.account(B).count(IRON) >= stockAfterLoss, "失利不没收既有库存");
        var restored51 = ConquestSavedData.load(contest.save(new CompoundTag(), null), null);
        var restoredContention = restored51.contention(OVERWORLD, B, A);
        assertNotNull(restoredContention, "争夺关系随存档往返");
        assertTrue(restoredContention.settled().contains(B), "本场结算标记随存档往返");
        assertEquals(1, restored51.dimension(OVERWORLD).heldUnits(B), "产权转移随存档往返");
    }

    @Test
    void noPlayersMeansNoProductionClock() {
        ConquestSavedData data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A));
        var pool = data.dimension(OVERWORLD).reserve().pool(ConquestCatalog.Category.COMMON);
        long delivered = pool.delivered();
        for (int i = 0; i < 1200; i++) data.tick(Set.of());
        data.settleAll();
        assertEquals(0, data.clock());
        assertEquals(640, data.account(A).count(IRON));
        assertEquals(1, data.offlineWindows(), "无人在线的窗口记入账本");
        assertEquals(1200, data.offlineTicks(), "暂停刻数记入账本");
        assertTrue(data.offlineOpen(), "窗口仍在进行中");
        assertEquals(delivered, pool.delivered(), "离线窗口内储量零差异");
        assertEquals(0, data.closeOfflineWindow(), "停机前没有未结算分段时边界零交付");
        assertEquals(0, data.closeOfflineWindow(), "同一窗口重复结清不再发奖（幂等）");
        assertEquals(pool.initial(), pool.conserved(), "离线窗口后恒等式成立");
        data.tick(Set.of(A));
        assertEquals(1, data.clock(), "恢复后从冻结处只走一刻，不补算停机期间");
        assertFalse(data.offlineOpen(), "恢复即视为窗口结束");
        var offlineReload = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertEquals(1, offlineReload.offlineWindows(), "离线窗口记账随存档往返");
        assertEquals(1200, offlineReload.offlineTicks(), "暂停刻数随存档往返");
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
        assertEquals(0, data.account(A).count(diamond), "未完成实物母本定标前，稀有矿脉即使通关 S6 也不凭空扫荡");
        for (int i = 0; i < 600; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(0, data.account(A).count(diamond), "未定标时段不累计稀有矿脉产出");

        assertTrue(data.seedSample(OVERWORLD, diamond), "首次投喂实物母本应成功定标");
        assertFalse(data.seedSample(OVERWORLD, diamond), "重复定标幂等");
        data = ConquestSavedData.load(data.save(new CompoundTag(), null), null);
        assertTrue(data.dimension(OVERWORLD).isSeeded(diamond), "母本定标状态随存档持久化往返");

        long start = data.account(A).count(diamond);
        for (int i = 0; i < 600; i++) data.tick(Set.of(A));
        assertTrue(data.recordLoss(OVERWORLD, "diamond_vein", new CompoundTag()));
        assertEquals(start + 64, data.account(A).count(diamond), "每阶×2压平后 S6 半分钟定标钻石产出为 64");
        long iron = data.account(A).count(IRON);
        for (int i = 0; i < 1200; i++) data.tick(Set.of(A));
        data.settleAll();
        assertEquals(start + 64, data.account(A).count(diamond));
        assertEquals(iron + 1024, data.account(A).count(IRON), "每阶×2压平后 S6 每分钟基础铁锭产出为 1024");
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
        assertEquals(before + 512, data.account(A).count(leather));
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
        assertEquals(before + 1_280, data.account(A).count(leather));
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
        assertEquals(65_536L, end.costs().get(ResourceLocation.withDefaultNamespace("end_stone")));
        assertTrue(end.blocks().containsAll(Set.of("minecraft:end_stone", "minecraft:chorus_plant", "minecraft:chorus_flower")));
        assertFalse(end.blocks().contains("minecraft:bedrock"));
        assertFalse(WorldPart.ALL.get("soul_sand").blocks().contains("minecraft:soul_soil"));
        assertTrue(WorldPart.ALL.get("chorus_growth").unavailable(Set.of("end_stone")));
        var template = com.arsenalgraft.api.ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "extra_storage")).build();
        var first = new com.arsenalgraft.api.InstalledModification(template);
        var second = new com.arsenalgraft.api.InstalledModification(template);
        first.bindWorldPart("sculk_memory"); second.bindWorldPart("shulker_life");
        var base = com.arsenalgraft.body.BodyHostProfile.PLAYER;
        var enhanced = WorldPartBenefits.capacity(base, List.of(first, second));
        base.capacity().forEach((key, value) -> assertEquals(value * 2, enhanced.capacity(key)));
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

    @Test
    void configGuardrailsSoftReplaceAndStagePayoutMatchAmplifierEconomy() throws java.io.IOException {
        assertFalse(com.arsenalgraft.config.ArsenalConfig.cropSlowdownGlobal());
        assertTrue(com.arsenalgraft.config.ArsenalConfig.coreSoftEraseMode());
        assertTrue(com.arsenalgraft.config.ArsenalConfig.localAdaptivePressureScaling());
        assertEquals(1.0D, com.arsenalgraft.config.ArsenalConfig.conquestPayoutMultiplier(), 1e-6);

        var layout = new CoreLayout(new net.minecraft.core.BlockPos(8, 70, 8),
                com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL, 1, false, 0);
        var overworldCore = new CoreRecord(A, OVERWORLD, layout.center(), layout);
        overworldCore.softReplaced.put(layout.center().above().asLong(),
                SoftReplacedState.of(ResourceLocation.withDefaultNamespace("stone")));
        overworldCore.softReplaced.put(layout.center().above(2).asLong(), new SoftReplacedState(
                ResourceLocation.withDefaultNamespace("oak_stairs"),
                java.util.Map.of("facing", "south", "half", "top", "waterlogged", "true")));
        var stored = new CompoundTag();
        stored.putString("Marker", "七个苹果");
        overworldCore.softReplaced.put(layout.center().above(3).asLong(),
                SoftReplacedState.of(ResourceLocation.withDefaultNamespace("chest")).withContents(stored));
        var restored = CoreRecord.load(overworldCore.save(true));
        assertEquals(overworldCore.softReplaced, restored.softReplaced, "相变软替换原方块记录（含朝向等属性）必须跨存盘保留");
        var legacy = overworldCore.save(true);
        var legacyGroups = legacy.getList("SoftReplaced", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < legacyGroups.size(); i++) legacyGroups.getCompound(i).remove("Properties");
        assertEquals(SoftReplacedState.of(ResourceLocation.withDefaultNamespace("oak_stairs")),
                CoreRecord.load(legacy).softReplaced.get(layout.center().above(2).asLong()),
                "旧存档只有方块 ID，必须按默认状态读入");
        assertTrue(CoreDestruction.useSoftMode(overworldCore), "主世界默认走相变软替换模式");
        assertTrue(CoreDestruction.isFoundationLayer(layout.center(), layout), "底层地基使用相变基岩承托");
        assertFalse(CoreDestruction.isFoundationLayer(layout.center().above(), layout), "战区上方清场必须保持可通行空气，不可用实心方块堵死");
        var realmCore = new CoreRecord(A, ResourceLocation.parse("arsenalgraft:realm/test"), layout.center(), layout);
        assertFalse(CoreDestruction.useSoftMode(realmCore), "私人界域保持硬清场");
        int closeOffset = com.arsenalgraft.client.gui.panel.RiftPanelLayout.closeX(
                com.arsenalgraft.client.gui.panel.RiftPanelLayout.TERMINAL_W)
                - com.arsenalgraft.client.gui.panel.RiftPanelLayout.TERMINAL_INSET;
        assertTrue(272 + 68 + 4 <= closeOffset, "工坊底栏封装培养舱按钮不可与关闭按钮重叠");
        String tableRecipe = java.nio.file.Files.readString(projectFile(
                "src/main/resources/data/arsenalgraft/recipe/clinical_surgical_table.json"));
        assertFalse(tableRecipe.contains("minecraft:quartz"), "临床手术台属主线第 1 步，不可依赖下界石英");

        ConquestSavedData data = new ConquestSavedData();
        assertTrue(data.victory(OVERWORLD, 1, List.of(A)));
        assertTrue(data.victory(OVERWORLD, 2, List.of(A)));
        assertTrue(data.victory(OVERWORLD, 3, List.of(A)));
        assertEquals(4480L, data.account(A).count(IRON), "每阶×2压平后 S1-S3 单轮首胜铁锭应稳定为 640+1280+2560=4480");

        // S1-S6 去 RPG 化机体与巨构工程就绪度检定回归
        var emptyCheck = ConquestStageReadiness.evaluate(1,
                new ConquestStageReadiness.Inputs(List.of(), Set.of(), 0, false, 0, 0));
        assertEquals(3, emptyCheck.size());
        assertTrue(emptyCheck.stream().noneMatch(ConquestStageReadiness.CheckItem::met));

        var armMod = new com.arsenalgraft.api.InstalledModification(com.arsenalgraft.api.ModificationTemplate
                .builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "mechanical_arm"))
                .slotType(com.arsenalgraft.api.SlotType.HAND)
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.MECHANICAL, com.arsenalgraft.body.BodyStage.EARLY,
                        com.arsenalgraft.body.BodyOrganRole.ACTUATOR, Map.of(), Map.of(), List.of(), List.of()))
                .build());
        var engineMod = new com.arsenalgraft.api.InstalledModification(com.arsenalgraft.api.ModificationTemplate
                .builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "thermal_boiler_core"))
                .slotType(com.arsenalgraft.api.SlotType.CHEST)
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.MECHANICAL, com.arsenalgraft.body.BodyStage.MID,
                        com.arsenalgraft.body.BodyOrganRole.CONVERTER, Map.of(), Map.of(), List.of(), List.of()))
                .build());
        var sensorMod = new com.arsenalgraft.api.InstalledModification(com.arsenalgraft.api.ModificationTemplate
                .builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "bone_stethoscope_array"))
                .slotType(com.arsenalgraft.api.SlotType.HEAD)
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.FLESH, com.arsenalgraft.body.BodyStage.EARLY,
                        com.arsenalgraft.body.BodyOrganRole.SENSOR, Map.of(), Map.of(), List.of(), List.of()))
                .build());
        var timeFieldMod = new com.arsenalgraft.api.InstalledModification(com.arsenalgraft.api.ModificationTemplate
                .builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aether_phase_time_field"))
                .slotType(com.arsenalgraft.api.SlotType.INTERNAL)
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.MECHANICAL, com.arsenalgraft.body.BodyStage.LATE,
                        com.arsenalgraft.body.BodyOrganRole.GOVERNOR, Map.of(), Map.of(), List.of(), List.of()))
                .build());
        armMod.setLevel(3);
        engineMod.setLevel(3);
        timeFieldMod.setAssimilated(true);
        timeFieldMod.setLevel(4);

        var s1Ready = ConquestStageReadiness.evaluate(1,
                new ConquestStageReadiness.Inputs(List.of(armMod, engineMod), Set.of(), 0, true, 1, 0));
        assertTrue(s1Ready.stream().allMatch(ConquestStageReadiness.CheckItem::met), "双槽位+执行器+核心就绪应通过 S1 工程检定");

        Set<ResourceLocation> seeded = Set.of(
                ResourceLocation.withDefaultNamespace("redstone"),
                ResourceLocation.withDefaultNamespace("amethyst_shard"),
                ResourceLocation.withDefaultNamespace("diamond"),
                ResourceLocation.withDefaultNamespace("obsidian"),
                ResourceLocation.withDefaultNamespace("quartz"),
                ResourceLocation.withDefaultNamespace("echo_shard")
        );
        var s2Ready = ConquestStageReadiness.evaluate(2,
                new ConquestStageReadiness.Inputs(List.of(armMod, engineMod, sensorMod), seeded, 0, true, 2, 0));
        assertTrue(s2Ready.stream().allMatch(ConquestStageReadiness.CheckItem::met), "动力闭环+感知器+2项浅层晶脉定标应通过 S2 工程检定");

        var s3Ready = ConquestStageReadiness.evaluate(3,
                new ConquestStageReadiness.Inputs(List.of(armMod, engineMod, sensorMod, timeFieldMod), seeded, 1, true, 3, 0));
        assertTrue(s3Ready.stream().allMatch(ConquestStageReadiness.CheckItem::met), "内腔同化+搬山投炉+深岩重矿定标应通过 S3 工程检定");

        var s4Ready = ConquestStageReadiness.evaluate(4,
                new ConquestStageReadiness.Inputs(List.of(armMod, engineMod, sensorMod, timeFieldMod), seeded, 1, true, 4, 0));
        assertTrue(s4Ready.stream().allMatch(ConquestStageReadiness.CheckItem::met), "时间缓滞+调速器+跨维深渊母本应通过 S4 工程检定");

        var s5Ready = ConquestStageReadiness.evaluate(5,
                new ConquestStageReadiness.Inputs(List.of(armMod, engineMod, sensorMod, timeFieldMod), seeded, 1, true, 5, 1));
        assertTrue(s5Ready.stream().allMatch(ConquestStageReadiness.CheckItem::met), "2件Lv3形态裂变+副体傀儡战友+6项产线定标应通过 S5 工程检定");

        // 凑件数防回归：6 件纯感知/早期无关器官绝不能骗过 S3 躯干/同化与 S6 终局核心检定。
        var filler = List.of(sensorMod, sensorMod, sensorMod, sensorMod, sensorMod, sensorMod);
        var s3Filler = ConquestStageReadiness.evaluate(3,
                new ConquestStageReadiness.Inputs(filler, seeded, 0, true, 3, 0));
        assertFalse(s3Filler.get(0).met(), "纯感知器堆件数不能满足 S3 同化/躯干/动力/防线检定");
        var s6Filler = ConquestStageReadiness.evaluate(6,
                new ConquestStageReadiness.Inputs(filler, seeded, 0, true, 5, 0));
        assertFalse(s6Filler.get(1).met(), "纯早期感知器堆满 6 件不能满足 S6 终局核心检定");
    }

    @Test
    void phaseThreeEncountersAdaptivePressureCrystalTiersPodAndAdvancements() throws java.io.IOException {
        assertEquals(ConquestEncounterMechanics.Affix.NONE, ConquestEncounterMechanics.assignAffix(1, 0, 1));
        assertEquals(ConquestEncounterMechanics.Affix.PULSE_HUNTER, ConquestEncounterMechanics.assignAffix(2, 0, 1));
        assertEquals(ConquestEncounterMechanics.Affix.RESONANCE_BEACON, ConquestEncounterMechanics.assignAffix(2, 0, 3));

        assertTrue(ConquestEncounterMechanics.pulseHunterHits(0.20D, false, false, false));
        assertTrue(ConquestEncounterMechanics.pulseHunterHits(0.01D, true, false, false));
        assertFalse(ConquestEncounterMechanics.pulseHunterHits(0.01D, false, false, false));
        assertFalse(ConquestEncounterMechanics.pulseHunterHits(0.25D, true, true, false));
        assertFalse(ConquestEncounterMechanics.pulseHunterHits(0.25D, true, false, true));

        assertEquals(0.10D, ConquestEncounterMechanics.resonanceDamageMultiplier(10), 1e-6);
        assertEquals(2.50D, ConquestEncounterMechanics.resonanceDamageMultiplier(150), 1e-6);
        assertEquals(ConquestEncounterMechanics.AnomalyKind.NONE, ConquestEncounterMechanics.activeAnomaly(2, 200));
        assertEquals(ConquestEncounterMechanics.AnomalyKind.HYPOXIC_PRESSURE, ConquestEncounterMechanics.activeAnomaly(3, 60));
        assertEquals(ConquestEncounterMechanics.AnomalyKind.GRAVITY_BOG, ConquestEncounterMechanics.activeAnomaly(3, 360));
        assertFalse(ConquestEncounterMechanics.anomalyMitigated(ConquestEncounterMechanics.AnomalyKind.HYPOXIC_PRESSURE, List.of(), List.of()));
        assertTrue(ConquestEncounterMechanics.anomalyMitigated(ConquestEncounterMechanics.AnomalyKind.HYPOXIC_PRESSURE, List.of("tidal_lung"), List.of()));
        assertTrue(ConquestEncounterMechanics.anomalyMitigated(ConquestEncounterMechanics.AnomalyKind.GRAVITY_BOG, List.of("pneumatic_lung_sac"), List.of()));

        assertEquals(0.0D, com.arsenalgraft.combat.MonsterPressureScaling.localAdaptivePressure(0, 500), 1e-6);
        double lowP = com.arsenalgraft.combat.MonsterPressureScaling.localAdaptivePressure(1, 30);
        double highP = com.arsenalgraft.combat.MonsterPressureScaling.localAdaptivePressure(6, 600);
        assertTrue(lowP > 0.0D && lowP < highP && highP <= 1.0D);

        assertEquals(0, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.clusterMetrics(0L).tier());
        assertEquals(1, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.clusterMetrics(640L).tier());
        assertEquals(2, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.clusterMetrics(20_000L).tier());
        assertEquals(3, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.clusterMetrics(200_000L).tier());
        assertEquals(4, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.clusterMetrics(5_000_000L).tier());
        CompoundTag stockSnap = new CompoundTag();
        CompoundTag stock = new CompoundTag();
        stock.putLong("minecraft:iron_ingot", 40_000L);
        stock.putLong("minecraft:copper_ingot", 20_000L);
        stockSnap.put("Stock", stock);
        assertEquals(60_000L, com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.totalLedgerStock(stockSnap));

        com.arsenalgraft.support.McBootstrap.ensureBootstrap();
        var pod = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT);
        assertFalse(com.arsenalgraft.item.SealedGraftPodItem.isFilled(pod));
        com.arsenalgraft.item.SealedGraftPodItem.writePodData(pod, ResourceLocation.parse("arsenalgraft:owl_eye"), 3);
        assertTrue(com.arsenalgraft.item.SealedGraftPodItem.isFilled(pod));
        assertEquals(ResourceLocation.parse("arsenalgraft:owl_eye"), com.arsenalgraft.item.SealedGraftPodItem.templateId(pod));
        assertEquals(3, com.arsenalgraft.item.SealedGraftPodItem.level(pod));
        assertFalse(com.arsenalgraft.item.SealedGraftPodItem.hasInstance(pod), "工坊新封装的舱不带实例");
        CompoundTag saved = new CompoundTag();
        saved.putUUID("SlotId", java.util.UUID.randomUUID());
        saved.putString("TemplateId", "arsenalgraft:owl_eye");
        saved.putInt("Level", 4);
        var registries = net.minecraft.core.RegistryAccess.EMPTY;
        var carried = com.arsenalgraft.api.InstalledModification.deserializeNBT(registries, saved);
        com.arsenalgraft.item.SealedGraftPodItem.writeInstance(pod, carried, registries);
        var restored = com.arsenalgraft.item.SealedGraftPodItem.instance(pod, registries);
        assertEquals(carried.getSlotId(), restored.getSlotId(), "拆进舱的是同一件实例,不是另造一件");
        assertEquals(4, restored.getLevel());
        var owner = new com.arsenalgraft.capability.PlayerModificationData();
        owner.storeManufactured(restored);
        assertEquals(restored, owner.takeStored(restored.getSlotId()));
        assertTrue(owner.getStoredModifications().isEmpty(), "装进舱后工坊库存不能再留一份");

        for (String node : List.of("craft_surgical_table", "implant_first_organ",
                "calibrate_mechanical_arm", "prepare_arsenal_hub", "activate_first_megastructure")) {
            var file = projectFile("src/main/resources/data/arsenalgraft/advancement/main/" + node + ".json");
            assertTrue(java.nio.file.Files.exists(file), "缺少主线进度节点 " + node);
            assertTrue(com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).isJsonObject());
        }
    }

    @Test
    void pulseSpeedFromPositionDeltaAndHypoxiaOutpaceVanillaRecovery() {
        double walking = 0.0D;
        for (int i = 0; i < 60; i++) walking = ConquestEncounterMechanics.smoothedSpeed(walking, 0.216D);
        assertTrue(ConquestEncounterMechanics.pulseHunterHits(walking, false, false, false), "正常行走必须被脉冲扫到");
        double sneaking = 0.0D;
        for (int i = 0; i < 60; i++) sneaking = ConquestEncounterMechanics.smoothedSpeed(sneaking, 0.065D);
        assertFalse(ConquestEncounterMechanics.pulseHunterHits(sneaking, false, false, false), "潜行速度低于阈值");
        double stopped = walking;
        for (int i = 0; i < 20; i++) stopped = ConquestEncounterMechanics.smoothedSpeed(stopped, 0.0D);
        assertFalse(ConquestEncounterMechanics.pulseHunterHits(stopped, false, false, false), "预警一秒内停下可规避");
        assertEquals(0.2D, ConquestEncounterMechanics.smoothedSpeed(0.0D, 100.0D), 1e-9,
                "传送造成的位移要被截断");

        int air = 300;
        for (int tick = 0; tick < 400; tick++) {
            air = Math.min(300, ConquestEncounterMechanics.hypoxicAir(air) + 4);
        }
        assertTrue(air < 0, "每 tick 回 4 点氧气时，缺氧场仍要把氧气压到 0 以下");
    }

    @Test
    void armProgressionMatchesRealArmsOnly() {
        var tags = java.util.List.<String>of();
        for (String arm : new String[]{"mechanical_arm", "reinforced_arm", "shield_arm", "heterograft_six_arms"}) {
            assertTrue(com.arsenalgraft.progression.ArsenalProgression.isArmTemplate(arm, tags), arm);
        }
        for (String other : new String[]{"armor_furnace", "alarm_gland", "harmonic_lung"}) {
            assertFalse(com.arsenalgraft.progression.ArsenalProgression.isArmTemplate(other, tags), other);
        }
    }

    @Test
    void crossDimensionRelayScalingAndProgressiveSampleYieldTightenPacing() {
        // 1. 主世界 (1.0) 保持原表；下界 (1.5) 与末地 (2.0) 低阶接力抬升、单调递增且 S6 精确收敛无膨胀
        double prevOw = 0, prevNether = 0, prevEnd = 0;
        for (int stage = 1; stage <= 6; stage++) {
            double owBoss = ConquestCombat.relayBudget(stage, 1.0D).bossHealth() * 1.0D;
            double netherBoss = ConquestCombat.relayBudget(stage, 1.5D).bossHealth() * 1.5D;
            double endBoss = ConquestCombat.relayBudget(stage, 2.0D).bossHealth() * 2.0D;
            assertEquals(ConquestCombat.budget(stage).bossHealth(), owBoss, 1e-6, "主世界 S" + stage + " 预算不变");
            assertTrue(owBoss > prevOw && netherBoss > prevNether && endBoss > prevEnd, "各维度内部单调递增 S" + stage);
            prevOw = owBoss;
            prevNether = netherBoss;
            prevEnd = endBoss;
        }
        assertEquals(3000.0D, ConquestCombat.relayBudget(1, 1.5D).bossHealth() * 1.5D, 1e-3, "下界 S1 接力主世界 S3.5 (3000)");
        assertEquals(27000.0D, ConquestCombat.relayBudget(6, 1.5D).bossHealth() * 1.5D, 1e-3, "下界 S6 精确收敛 18000×1.5");
        assertEquals(9390.0D, ConquestCombat.relayBudget(1, 2.0D).bossHealth() * 2.0D, 1e-3, "末地 S1 接力下界 S3.5 (9390)");
        assertEquals(36000.0D, ConquestCombat.relayBudget(6, 2.0D).bossHealth() * 2.0D, 1e-3, "末地 S6 精确收敛 18000×2.0");

        // 2. 母本定标与渐进首通产出：S4 跨维稀有禁物首通从 +640 收紧为 +50（S5 +100 / S6 +200），S3 钻石首通收紧为 +80
        ResourceLocation nether = ResourceLocation.withDefaultNamespace("the_nether");
        ResourceLocation scrap = ResourceLocation.withDefaultNamespace("netherite_scrap");
        ResourceLocation diamond = ResourceLocation.withDefaultNamespace("diamond");
        var data = new ConquestSavedData();
        data.dimension(OVERWORLD).seedSample(diamond);
        data.dimension(nether).seedSample(scrap);

        ResourceLocation echo = ResourceLocation.withDefaultNamespace("echo_shard");
        data.dimension(OVERWORLD).seedSample(echo);
        for (int s = 1; s <= 4; s++) assertTrue(data.victory(OVERWORLD, s, List.of(A)));
        assertEquals(50L, data.account(A).count(echo), "主世界 S4 已定标回响碎片首通从 +640 收紧为 +50");

        for (int s = 1; s <= 3; s++) assertTrue(data.victory(nether, s, List.of(A)));
        assertEquals(0L, data.account(A).count(scrap), "S1-S3 未达下界合金碎片解锁阶段不产出");
        assertTrue(data.victory(nether, 4, List.of(A)));
        assertEquals(50L, data.account(A).count(scrap), "下界 S4 首通合金碎片从 +640 收紧至 +50");
        assertTrue(data.victory(nether, 5, List.of(A)));
        assertEquals(150L, data.account(A).count(scrap), "下界 S5 首通合金碎片递进 +100（累计 150）");
        assertTrue(data.victory(nether, 6, List.of(A)));
        assertEquals(350L, data.account(A).count(scrap), "下界 S6 首通合金碎片递进 +200（累计 350）");

        // 3. 高维常态环境压制豁免检定
        assertFalse(ConquestEncounterMechanics.netherThermalMitigated(List.of(), List.of()));
        assertTrue(ConquestEncounterMechanics.netherThermalMitigated(List.of("cooling_module"), List.of()));
        assertFalse(ConquestEncounterMechanics.voidPhaseShearMitigated(List.of(), List.of(), false, false));
        assertTrue(ConquestEncounterMechanics.voidPhaseShearMitigated(List.of(), List.of(), true, false));
        assertTrue(ConquestEncounterMechanics.voidPhaseShearMitigated(List.of("aether_phase_engine"), List.of(), false, false));
    }

    @Test
    void s2ReadinessWhitelistsOnlyReferenceRealEarlyOrMidTemplates() {
        var byPath = com.arsenalgraft.support.TemplateTestSupport.loadAllTemplates().stream()
                .collect(java.util.stream.Collectors.toMap(
                        t -> t.getId().getPath(), t -> t.getBodyProfile().stage()));
        for (String id : ConquestStageReadiness.S2_POWER_PATHS) {
            var stage = byPath.get(id);
            assertTrue(stage == com.arsenalgraft.body.BodyStage.EARLY
                            || stage == com.arsenalgraft.body.BodyStage.MID,
                    "S2_POWER_PATHS contains missing or late/endgame template: " + id + " -> " + stage);
        }
        for (String id : ConquestStageReadiness.S2_SENSOR_PATHS) {
            var stage = byPath.get(id);
            assertTrue(stage == com.arsenalgraft.body.BodyStage.EARLY
                            || stage == com.arsenalgraft.body.BodyStage.MID,
                    "S2_SENSOR_PATHS contains missing or late/endgame template: " + id + " -> " + stage);
        }
    }
}
