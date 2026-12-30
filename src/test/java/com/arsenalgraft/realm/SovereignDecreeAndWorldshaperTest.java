package com.arsenalgraft.realm;

import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.network.SyncWillWorldPacket;
import com.arsenalgraft.network.WillWorldPacket;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.support.McBootstrap;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 维度主权法令权限/持久化与意志塑世安全守卫/回溯栈回归单测。 */
class SovereignDecreeAndWorldshaperTest {

    @Test
    void decreePermissionMatrixEnforcesMultiplayerSafety() {
        // HOME 维度授权建设者无条件放行
        assertTrue(SovereignDecree.canIssue(true, false, false, 0));
        // 单人需本维 S1+ 才放行（不再有任何假指标阶梯绕过）
        assertTrue(SovereignDecree.canIssue(false, true, false, 1));
        assertFalse(SovereignDecree.canIssue(false, true, false, 0));
        // 多人唯一产权人 + S1+ 放行；非唯一产权人永远拒绝
        assertTrue(SovereignDecree.canIssue(false, false, true, 1));
        assertFalse(SovereignDecree.canIssue(false, false, true, 0));
        assertFalse(SovereignDecree.canIssue(false, false, false, 6));

        // 统一维度权限矩阵：HOME 访客即便单人/唯一产权也绝不允许；MANIFESTATION S0 拒非创造；死亡/旁观恒拒
        assertTrue(SovereignDecree.canIssueInDimension(true, false, false, RealmRecord.Kind.HOME, true, false, false, 0));
        assertFalse(SovereignDecree.canIssueInDimension(true, false, false, RealmRecord.Kind.HOME, false, true, true, 6));
        assertFalse(SovereignDecree.canIssueInDimension(true, false, false, RealmRecord.Kind.MANIFESTATION, true, true, true, 0));
        assertTrue(SovereignDecree.canIssueInDimension(true, false, false, RealmRecord.Kind.MANIFESTATION, true, false, false, 1));
        assertFalse(SovereignDecree.canIssueInDimension(true, false, false, RealmRecord.Kind.MANIFESTATION, false, true, true, 6));
        assertFalse(SovereignDecree.canIssueInDimension(false, false, true, RealmRecord.Kind.HOME, true, true, true, 6));
        assertFalse(SovereignDecree.canIssueInDimension(true, true, true, RealmRecord.Kind.HOME, true, true, true, 6));

        // 协议版本号必须升级为 28（SyncWillWorldPacket 字段已扩充）
        assertEquals("28", com.arsenalgraft.network.ArsenalNetwork.PROTOCOL_VERSION);
    }

    @Test
    void clientWillWorldStateDisablesProjectionOnAuthorityLossAndDimensionChange() {
        com.arsenalgraft.client.ClientWillWorldState.reset();
        com.arsenalgraft.client.ClientWillWorldState.accept(new SyncWillWorldPacket(
                "minecraft:overworld", SovereignDecree.SkyMode.NATURAL, SovereignDecree.GravityMode.NORMAL,
                false, true, 0, true, true, false, false, 16, false, 1));
        com.arsenalgraft.client.ClientWillWorldState.setPreviewMode(
                com.arsenalgraft.client.ClientWillWorldState.PreviewMode.BRIDGE);
        assertTrue(com.arsenalgraft.client.ClientWillWorldState.projectionEnabled());

        com.arsenalgraft.client.ClientWillWorldState.accept(new SyncWillWorldPacket(
                "minecraft:the_nether", SovereignDecree.SkyMode.NATURAL, SovereignDecree.GravityMode.NORMAL,
                false, false, 0, true, true, false, false, 16, false, 0));
        assertFalse(com.arsenalgraft.client.ClientWillWorldState.projectionEnabled(),
                "Dimension change must auto-disable projection");

        com.arsenalgraft.client.ClientWillWorldState.setPreviewMode(
                com.arsenalgraft.client.ClientWillWorldState.PreviewMode.PLATFORM);
        com.arsenalgraft.client.ClientWillWorldState.accept(new SyncWillWorldPacket(
                "minecraft:the_nether", SovereignDecree.SkyMode.NATURAL, SovereignDecree.GravityMode.NORMAL,
                false, false, 0, false, false, false, false, 16, false, 0));
        assertFalse(com.arsenalgraft.client.ClientWillWorldState.projectionEnabled(),
                "Losing project authority must auto-disable projection");
        com.arsenalgraft.client.ClientWillWorldState.reset();
    }

    @Test
    void conquestSavedDataPersistsDecreesAndPrunesDefaults() {
        McBootstrap.ensureBootstrap();
        ConquestSavedData data = new ConquestSavedData();
        ResourceLocation overworld = ResourceLocation.withDefaultNamespace("overworld");
        ResourceLocation nether = ResourceLocation.withDefaultNamespace("the_nether");

        var custom = new SovereignDecree.Decree(
                SovereignDecree.SkyMode.ETERNAL_DAY,
                SovereignDecree.GravityMode.LOW_GRAVITY,
                true);
        data.setDecree(overworld, custom);
        data.setDecree(nether, SovereignDecree.Decree.DEFAULT);

        CompoundTag saved = data.save(new CompoundTag(), McBootstrap.provider());
        assertEquals(1, saved.getList("SovereignDecrees", 10).size(), "Default decrees must be pruned");

        ConquestSavedData loaded = ConquestSavedData.load(saved, McBootstrap.provider());
        assertEquals(custom, loaded.decree(overworld));
        assertEquals(SovereignDecree.Decree.DEFAULT, loaded.decree(nether));
    }

    @Test
    void worldEditGuardRejectsAllProtectedStates() {
        assertFalse(WillWorldshaper.WorldEditGuard.isProtectedState(false, 1.5F, false, false, false));
        assertTrue(WillWorldshaper.WorldEditGuard.isProtectedState(true, 1.5F, false, false, false), "BlockEntity/container");
        assertTrue(WillWorldshaper.WorldEditGuard.isProtectedState(false, -1.0F, false, false, false), "Bedrock/unbreakable");
        assertTrue(WillWorldshaper.WorldEditGuard.isProtectedState(false, 1.5F, true, false, false), "Megastructure core");
        assertTrue(WillWorldshaper.WorldEditGuard.isProtectedState(false, 1.5F, false, true, false), "Surgical table");
        assertTrue(WillWorldshaper.WorldEditGuard.isProtectedState(false, 1.5F, false, false, true), "Construction lock");
    }

    @Test
    void undoStackCapsAtThreeAndBridgeSizeIsBounded() {
        McBootstrap.ensureBootstrap();
        var dim = ResourceLocation.withDefaultNamespace("overworld");
        var stack = new WillWorldshaper.UndoStack(WillWorldshaper.MAX_UNDO_HISTORY);
        for (int i = 0; i < 4; i++) {
            stack.push(new WillWorldshaper.UndoEntry(dim, List.of(
                    new WillWorldshaper.BlockSnapshot(
                            new BlockPos(i, 64, 0),
                            Blocks.AIR.defaultBlockState(),
                            Blocks.POLISHED_DEEPSLATE.defaultBlockState()))));
        }
        assertEquals(3, stack.size());
        assertEquals(3, stack.pop().snapshots().get(0).pos().getX());
        assertEquals(2, stack.pop().snapshots().get(0).pos().getX());
        assertEquals(1, stack.pop().snapshots().get(0).pos().getX());
        assertNull(stack.pop());

        var bridge = WillWorldshaper.bridgePositions(new BlockPos(0, 64, 0), Direction.NORTH, 99);
        assertEquals(27, bridge.size());
        assertTrue(bridge.size() <= WillWorldshaper.MAX_BLOCKS_PER_OP);
    }

    @Test
    void willWorldPacketsRoundTrip() {
        var c2s = new WillWorldPacket(WillWorldPacket.Action.BIOME, "cherry_grove");
        var buf1 = new FriendlyByteBuf(Unpooled.buffer());
        WillWorldPacket.STREAM_CODEC.encode(buf1, c2s);
        assertEquals(c2s, WillWorldPacket.STREAM_CODEC.decode(buf1));
        buf1.release();

        var s2c = new SyncWillWorldPacket("minecraft:overworld",
                SovereignDecree.SkyMode.ETERNAL_NIGHT,
                SovereignDecree.GravityMode.STRIDER,
                true, true, 2,
                true, true, false, true, 32, false, 2);
        var buf2 = new FriendlyByteBuf(Unpooled.buffer());
        SyncWillWorldPacket.STREAM_CODEC.encode(buf2, s2c);
        assertEquals(s2c, SyncWillWorldPacket.STREAM_CODEC.decode(buf2));
        buf2.release();
    }

    @Test
    void decreeModeParsersFallbackSafelyOnUnknownValues() {
        assertEquals(SovereignDecree.SkyMode.NATURAL, SovereignDecree.SkyMode.parse("unknown"));
        assertEquals(SovereignDecree.SkyMode.NATURAL, SovereignDecree.SkyMode.parse(null));
        assertEquals(SovereignDecree.SkyMode.ETERNAL_NIGHT, SovereignDecree.SkyMode.parse("eternal_night"));
        assertEquals(SovereignDecree.GravityMode.NORMAL, SovereignDecree.GravityMode.parse("unknown"));
        assertEquals(SovereignDecree.GravityMode.LOW_GRAVITY, SovereignDecree.GravityMode.parse("low_gravity"));
    }

    @Test
    void platformCenterAndUndoClearRespectBoundaries() {
        McBootstrap.ensureBootstrap();
        BlockPos center = WillWorldshaper.platformCenter(
                new net.minecraft.world.phys.Vec3(0, 65.6, 0),
                new net.minecraft.world.phys.Vec3(0, -1, 0),
                new BlockPos(10, 64, 10));
        assertEquals(63, center.getY());
        assertEquals(5, Math.abs(center.getX() - 10) + Math.abs(center.getZ() - 10));

        var stack = new WillWorldshaper.UndoStack(3);
        stack.push(new WillWorldshaper.UndoEntry(ResourceLocation.withDefaultNamespace("overworld"), List.of()));
        assertEquals(0, stack.size(), "Empty snapshots must not occupy undo history");
        stack.push(new WillWorldshaper.UndoEntry(ResourceLocation.withDefaultNamespace("overworld"),
                List.of(new WillWorldshaper.BlockSnapshot(
                        center, Blocks.AIR.defaultBlockState(), Blocks.POLISHED_DEEPSLATE.defaultBlockState()))));
        stack.clear();
        assertEquals(0, stack.size());
    }

    @Test
    void undoBlockGuardRejectsPlayerPlacedContainerAndDayTimePreservesWorldDay() {
        McBootstrap.ensureBootstrap();
        assertTrue(WillWorldshaper.WorldEditGuard.canUndoBlock(
                Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
                Blocks.POLISHED_DEEPSLATE.defaultBlockState()));
        assertFalse(WillWorldshaper.WorldEditGuard.canUndoBlock(
                Blocks.CHEST.defaultBlockState(),
                Blocks.POLISHED_DEEPSLATE.defaultBlockState()),
                "Undo must never overwrite a chest placed after worldshaping");
        assertFalse(WillWorldshaper.WorldEditGuard.canUndoBlock(
                Blocks.AIR.defaultBlockState(),
                Blocks.POLISHED_DEEPSLATE.defaultBlockState()));

        long day42Morning = 42L * 24000L + 1234L;
        assertEquals(42L * 24000L + 6000L, SovereignDecreeRuntime.preserveDayTime(day42Morning, 6000L));
        assertEquals(42L * 24000L + 18000L, SovereignDecreeRuntime.preserveDayTime(day42Morning, 18000L));
        assertEquals(6000L, SovereignDecreeRuntime.preserveDayTime(0L, 6000L));
    }

    @Test
    void realmConstructionOnlyLocksBlockShapingModes() {
        assertTrue(RealmConstruction.isBlockShapingMode("terrain"));
        assertTrue(RealmConstruction.isBlockShapingMode("bridge"));
        assertTrue(RealmConstruction.isBlockShapingMode("platform"));
        assertTrue(RealmConstruction.isBlockShapingMode("mountain"));
        assertFalse(RealmConstruction.isBlockShapingMode("day"));
        assertFalse(RealmConstruction.isBlockShapingMode("night"));
        assertFalse(RealmConstruction.isBlockShapingMode("weather"));
        assertFalse(RealmConstruction.isBlockShapingMode("light"));
        assertFalse(RealmConstruction.isBlockShapingMode("biome:minecraft:cherry_grove"));
        assertFalse(RealmConstruction.isBlockShapingMode(null));
    }

    @Test
    void bridgePositionsRespectMinLengthClampAndPlatformFootprintWithinCap() {
        var minBridge = WillWorldshaper.bridgePositions(new BlockPos(0, 64, 0), Direction.EAST, 1);
        assertEquals(15, minBridge.size());
        assertTrue(minBridge.size() <= WillWorldshaper.MAX_BLOCKS_PER_OP);
        int platformArea = (WillWorldshaper.PLATFORM_HALF * 2 + 1) * (WillWorldshaper.PLATFORM_HALF * 2 + 1);
        assertEquals(25, platformArea);
        assertTrue(platformArea * 3 <= WillWorldshaper.MAX_BLOCKS_PER_OP);
    }

    @Test
    void equipmentAxiomSwingWaveRoundTrips() {
        var pkt = com.arsenalgraft.network.EquipmentAxiomPacket.swingWave();
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        com.arsenalgraft.network.EquipmentAxiomPacket.STREAM_CODEC.encode(buf, pkt);
        assertEquals(pkt, com.arsenalgraft.network.EquipmentAxiomPacket.STREAM_CODEC.decode(buf));
        buf.release();
    }

    @Test
    void biomeDoneTranslationTakesThreeFormatArgsAndLeavesNoPlaceholder() throws Exception {
        java.nio.file.Path root = java.nio.file.Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        for (String lang : List.of("zh_cn", "en_us")) {
            String raw = java.nio.file.Files.readString(
                    root.resolve("src/main/resources/assets/arsenalgraft/lang/" + lang + ".json"),
                    java.nio.charset.StandardCharsets.UTF_8);
            String template = com.google.gson.JsonParser.parseString(raw).getAsJsonObject()
                    .get("message.arsenalgraft.will_world.biome_done").getAsString();
            int placeholders = template.split("%s", -1).length - 1;
            assertEquals(3, placeholders, lang + " biome_done must have exactly 3 %s placeholders");
            String formatted = String.format(java.util.Locale.ROOT, template, "Cherry Grove", 16, 16);
            assertFalse(formatted.contains("%s"), lang + " formatted biome_done leaked %s: " + formatted);
        }
        String shaperSrc = java.nio.file.Files.readString(
                root.resolve("src/main/java/com/arsenalgraft/body/WillWorldshaper.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(shaperSrc.contains("span, span)"), "castBiomeGenesis must pass both width and depth span args");
    }
}
