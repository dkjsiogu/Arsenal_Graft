package com.arsenalgraft.realm;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RealmRecordTest {
    @Test
    void worldIdentityAndFrozenGenerationSurviveLedgerRoundTrip() {
        RealmRecord record = record();
        UUID member = UUID.randomUUID(), guest = UUID.randomUUID();
        record.invite(member, true); record.invite(guest, false);
        record.conquestProfile(com.arsenalgraft.rift.conquest.ConquestDimensions.get(record.source()).save());
        RealmSavedData ledger = new RealmSavedData();
        ledger.add(record);
        RealmSavedData restored = RealmSavedData.load(ledger.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        RealmRecord copy = restored.get(record.id());
        assertEquals(record.dimension(), copy.dimension());
        assertEquals(record.owner(), copy.owner());
        assertEquals(record.source(), copy.source());
        assertEquals(record.seed(), copy.seed());
        assertEquals(record.stem(), copy.stem());
        assertEquals(12345, copy.state().getLong("DayTime"));
        assertNotEquals(copy.source(), copy.dimension());
        assertTrue(copy.mayBuild(member)); assertTrue(copy.mayVisit(guest)); assertFalse(copy.mayBuild(guest));
        assertFalse(copy.mayVisit(UUID.randomUUID()));
        assertEquals(2, copy.permissionVersion());
        copy.revoke(member); assertFalse(copy.mayVisit(member)); assertTrue(copy.mayBuild(copy.owner()));
        assertEquals(record.conquestProfile(), copy.conquestProfile());
        assertEquals(1, restored.accessibleCount(guest));
        assertEquals(List.of(copy), restored.page(guest, 0, 2));
        assertTrue(restored.page(guest, 1, 2).isEmpty());
        RealmArrival nativePoint = new RealmArrival(ResourceLocation.parse("minecraft:overworld"), new net.minecraft.core.BlockPos(8, 72, 9));
        restored.rememberReturn(record.owner(), copy, nativePoint);
        CompoundTag homeTag = record.save(); homeTag.putUUID("Id", UUID.randomUUID()); homeTag.putString("Kind", "HOME");
        RealmRecord home = RealmRecord.load(homeTag); restored.add(home);
        restored.rememberReturn(record.owner(), home, nativePoint);
        restored.rememberReturn(record.owner(), home, new RealmArrival(copy.dimension(), new net.minecraft.core.BlockPos(1, 80, 2)));
        var reloaded = RealmSavedData.load(restored.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertEquals(nativePoint, reloaded.returnTo(record.owner(), home.dimension()), "从幻化世界返回家园不能覆盖原生回程形成环路");
        assertEquals(nativePoint, reloaded.nativeReturn(record.owner()));

        var survey = RealmSurvey.createGrid(4, 3, 0, 0);
        int water = RealmSurvey.pack(64, 7, 3, 15, RealmSurvey.WATER | RealmSurvey.GLOW);
        assertTrue(survey.put(4, 8, water));
        assertFalse(survey.put(4, 8, water), "重复写入同一格不算变更");
        assertEquals(64, RealmSurvey.height(water));
        assertEquals(7, RealmSurvey.material(water));
        assertEquals(3, RealmSurvey.tint(water));
        assertEquals(15, RealmSurvey.light(water));
        assertTrue(RealmSurvey.marked(water, RealmSurvey.WATER));
        assertTrue(RealmSurvey.marked(water, RealmSurvey.GLOW));
        assertFalse(RealmSurvey.marked(water, RealmSurvey.FOREST));
        assertEquals(water, survey.cellAt(4, 8));
        assertEquals(0, survey.cellAt(1000, 1000), "网格之外没有采样格");
        var decodedSurvey = RealmSurvey.decode(survey.encode(), 4, 3, 0, 0);
        assertEquals(water, decodedSurvey.cellAt(4, 8));
        assertEquals(1, decodedSurvey.surveyed());
        assertFalse(RealmSurvey.empty(0), "未勘测不等于空列");
        assertTrue(RealmSurvey.empty(RealmSurvey.EMPTY), "空列必须能被认出来");
        assertNotEquals(0, RealmSurvey.EMPTY, "空列必须与未勘测区分开");
        assertFalse(RealmSurvey.sampled(RealmSurvey.EMPTY), "空列没有高度／材质可读");
        assertNotEquals(RealmSurvey.pack(RealmSurvey.MAX_HEIGHT, RealmSurvey.MAX_MATERIAL, 15, 15, 7),
                RealmSurvey.EMPTY, "空列取值落在 pack 合法域之外，绝不与真实格相撞");
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(RealmSurvey.MAX_HEIGHT + 1, 0, 0, 0, 0));
        assertTrue(survey.put(8, 8, RealmSurvey.EMPTY), "已勘测的空列也要写进网格");
        assertEquals(2, survey.surveyed(), "空列计入已勘测格数，取样窗才不会因此缩小");
        assertEquals(RealmSurvey.EMPTY, RealmSurvey.decode(survey.encode(), 4, 3, 0, 0).cellAt(8, 8),
                "空列必须原样编解码");

        int[] reads = {0};
        var target = RealmSurvey.createGrid(4, 4, 0, 0);
        var sampler = new RealmSurvey.Sampler(target, (x, z) -> {
            reads[0]++;
            return (x + z) % 8 == 0 ? RealmSurvey.pack(70, 1, 0, 12, 0) : 0;
        }, 5);
        sampler.advance();
        assertTrue(reads[0] <= 5, "每次推进不得超过采样预算");
        while (!sampler.done()) sampler.advance();
        assertEquals(8, target.surveyed(), "读不到的列保持未勘测，采样器不索取区块");
        assertEquals(16, reads[0]);
        var emptyGrid = RealmSurvey.createGrid(4, 2, 0, 0);
        var emptySampler = new RealmSurvey.Sampler(emptyGrid, (x, z) -> RealmSurvey.EMPTY, 4);
        emptySampler.advance();
        assertEquals(4, emptyGrid.surveyed(), "区块已加载的空列算已勘测，不再被当成没采到");
        var markedGrid = RealmSurvey.createGrid(1, 4, 0, 0);
        int[] markedReads = {0};
        var markedSampler = new RealmSurvey.Sampler(markedGrid, (x, z) -> {
            markedReads[0]++;
            return RealmSurvey.pack(70, 1, 0, 12, 0);
        }, 2);
        markedSampler.advance();
        int markedIndex = markedGrid.indexOf(3, 3);
        assertTrue(markedSampler.mark(markedIndex), "方块变更的格必须被标记为待重采");
        assertFalse(markedSampler.mark(markedIndex), "同一格重复标记只排队一次");
        assertEquals(1, markedSampler.pending());
        int readsBeforeRefresh = markedReads[0];
        assertEquals(1, markedSampler.advancePriority(), "重采变更格后网格值必须变化");
        assertEquals(readsBeforeRefresh + 1, markedReads[0], "冷却期内只重采被标记的格，不推进全扫游标");
        assertEquals(0, markedSampler.pending());
        assertEquals(RealmSurvey.pack(70, 1, 0, 12, 0), markedGrid.cellAt(3, 3), "变更格重采后立刻反映在网格上");
        assertEquals(2, markedSampler.advance(), "全扫游标仍从原进度继续，不因变更格重复读同一列");
        assertEquals(readsBeforeRefresh + 3, markedReads[0]);
        assertThrows(IllegalArgumentException.class, () -> markedSampler.mark(16));
        var palette = new RealmSurvey.Palette<String>();
        assertEquals(palette.id("grass"), palette.id("grass"));
        assertEquals(1, palette.size());
        assertEquals("grass", palette.value(palette.id("grass")));

        for (int radius : new int[]{64, 512, 4096, 1_000_000}) {
            int step = RealmSurvey.stepFor(radius);
            assertTrue(RealmSurvey.sizeFor(radius, step) <= RealmSurvey.MAX_GRID, "范围扩张后网格边长必须封顶");
        }
        assertEquals(1, RealmSurvey.stepFor(64));
        assertTrue(RealmSurvey.stepFor(1_000_000) > RealmSurvey.stepFor(512), "范围越大采样越粗");
        assertEquals(3, RealmSurvey.nearestTint(RealmSurvey.BIOME_TINTS[3]), "染色表里的颜色必须命中自己那一档");
        assertTrue(RealmSurvey.nearestTint(0xFFFFFF) < RealmSurvey.BIOME_TINTS.length);
        for (int radius : new int[]{0, 512, 1023, 2048, 4096, 100_000}) {
            int step = RealmSurvey.stepFor(radius, 4);
            assertTrue(step >= 4, "变粗只能在基准步长之上");
            assertTrue(RealmSurvey.sizeFor(radius, step) <= RealmSurvey.MAX_GRID, "换步长之后边长仍要封顶");
        }
        assertEquals(4, RealmSurvey.stepFor(512, 4), "基准范围内不该无谓变粗");
        assertTrue(RealmSurvey.stepFor(4096, 4) > RealmSurvey.stepFor(1024, 4), "开拓越远采样越粗");
        assertEquals(512, RealmSurvey.radiusFor(256, 96, 512, 4096), "开拓范围小于基准时用基准半径");
        assertEquals(2048, RealmSurvey.radiusFor(1952, 96, 512, 4096));
        assertEquals(4096, RealmSurvey.radiusFor(1_000_000, 96, 512, 4096), "半径必须封顶");
        assertTrue(RealmSurvey.radiusFor(1200, 96, 512, 4096) >= RealmSurvey.radiusFor(600, 96, 512, 4096),
                "半径随开拓单调不减");
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.radiusFor(-1, 96, 512, 4096));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.radiusFor(100, -1, 512, 4096));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.radiusFor(100, 96, 0, 4096));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.radiusFor(100, 96, 512, 256));
        var fine = RealmSurvey.createGrid(2, 8, 0, 0);
        for (int gz = 0; gz < 8; gz++) for (int gx = 0; gx < 8; gx++)
            fine.putAt(gz * 8 + gx, RealmSurvey.pack(64 + gx + gz, gx % 4, gz % 4, 10, 0));
        assertEquals(14, RealmSurvey.exploredRadius(fine, 0, 0), "最远的采样格决定开拓半径");
        var merged = RealmSurvey.merge(fine, 4);
        assertEquals(4, merged.step(), "合并后步长＝原步长 2 × 块宽 2");
        assertEquals(4, merged.size(), "8 格、上限 4 ⇒ 模型格边长 4");
        assertEquals(0, merged.originX(), "合并不移动网格原点");
        assertEquals(65, RealmSurvey.height(merged.cell(0, 0)), "块内高度取中位数，抗单点尖刺");
        assertEquals(fine, RealmSurvey.merge(fine, 8), "上限不小于原边长时原样返回，不再复制");
        var mixed = RealmSurvey.createGrid(1, 2, 0, 0);
        mixed.putAt(0, RealmSurvey.pack(64, 1, 0, 10, 0));
        mixed.putAt(1, RealmSurvey.pack(80, 1, 0, 10, 0));
        mixed.putAt(2, RealmSurvey.pack(64, 2, 0, 10, RealmSurvey.WATER));
        mixed.putAt(3, RealmSurvey.pack(64, 2, 0, 10, RealmSurvey.WATER));
        var modelBlock = RealmSurvey.merge(mixed, 1);
        assertEquals(1, modelBlock.size(), "2 格、上限 1 ⇒ 模型格边长 1");
        assertEquals(1, RealmSurvey.material(modelBlock.cell(0, 0)), "材质取出现最多者（并列取先出现的）");
        assertTrue(RealmSurvey.marked(modelBlock.cell(0, 0), RealmSurvey.WATER), "水过半才把整格判成水");
        var untouchedBlock = RealmSurvey.merge(RealmSurvey.createGrid(1, 2, 0, 0), 1);
        assertEquals(0, untouchedBlock.cell(0, 0), "整块未勘测仍是未勘测");
        assertFalse(RealmSurvey.marked(untouchedBlock.cell(0, 0), RealmSurvey.WATER), "未勘测不冒充水面");
        var emptyBlock = RealmSurvey.createGrid(1, 2, 0, 0);
        for (int i = 0; i < 4; i++) emptyBlock.putAt(i, RealmSurvey.EMPTY);
        assertEquals(RealmSurvey.EMPTY, RealmSurvey.merge(emptyBlock, 1).cell(0, 0), "整块已勘测且为空仍是空列");
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.merge(null, 4));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.merge(mixed, 0));
        var wooded = RealmSurvey.createGrid(1, 2, 0, 0);
        wooded.putAt(0, RealmSurvey.pack(70, 5, 0, 10, RealmSurvey.FOREST));
        wooded.putAt(1, RealmSurvey.pack(64, 1, 0, 10, 0));
        wooded.putAt(2, RealmSurvey.pack(64, 1, 0, 10, 0));
        wooded.putAt(3, RealmSurvey.pack(64, 1, 0, 10, 0));
        int woodedBlock = RealmSurvey.merge(wooded, 1).cell(0, 0);
        assertEquals(5, RealmSurvey.material(woodedBlock), "四分之一的列有树叶 ⇒ 整格材质保成树叶，森林不被草压掉");
        assertTrue(RealmSurvey.marked(woodedBlock, RealmSurvey.FOREST), "森林标记同样保留");
        var patchy = RealmSurvey.createGrid(4, 9, 0, 0);
        patchy.putAt(2 * 9 + 2, RealmSurvey.pack(70, 1, 0, 10, 0));
        patchy.putAt(4 * 9 + 5, RealmSurvey.pack(70, 1, 0, 10, 0));
        var view = RealmSurvey.exploredWindow(patchy, 1);
        assertEquals(5, view.size(), "已勘测跨度 3 格 + 两侧各 1 格余量 ⇒ 取样窗边长 5");
        assertEquals(patchy.worldX(1), view.worldX(0), "取样窗以已勘测范围为中心");
        assertTrue(RealmSurvey.sampled(view.cell(1, 1)) && RealmSurvey.sampled(view.cell(4, 3)),
                "两个已勘测格都落在窗里");
        assertEquals(9, RealmSurvey.exploredWindow(patchy, 40).size(), "余量超过网格时退回整张网格");
        assertTrue(RealmSurvey.exploredWindow(RealmSurvey.createGrid(4, 4, 0, 0), 1) == null,
                "一格都没勘测时没有可取的景");
        var coarse = RealmSurvey.createGrid(4, 4, 0, 0);
        int moved = RealmSurvey.migrate(fine, coarse);
        assertEquals(16, moved, "换网格时旧采样格必须成片搬过去");
        for (int gz = 0; gz < 4; gz++) for (int gx = 0; gx < 4; gx++)
            assertTrue(RealmSurvey.sampled(coarse.cell(gx, gz)), "新网格里每一格都该有旧数据兜底");
        var surveyStore = new RealmSurveyStore();
        var surveyDimension = ResourceLocation.parse("arsenalgraft:realm/" + record.id());
        surveyStore.materials().id(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        surveyStore.materials().id(net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        surveyStore.materials().id(net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
        surveyStore.materials().id(net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
        var storedGrid = surveyStore.grid(surveyDimension, 4, 3, -8, -8);
        int surface = RealmSurvey.pack(72, 3, 5, 12, RealmSurvey.GLOW);
        assertTrue(storedGrid.put(0, 0, surface));
        assertTrue(storedGrid.put(0, -4, RealmSurvey.EMPTY));
        var reloadedSurvey = RealmSurveyStore.load(surveyStore.save(new CompoundTag(), RegistryAccess.EMPTY),
                RegistryAccess.EMPTY);
        var restoredGrid = reloadedSurvey.grid(surveyDimension, 4, 3, -8, -8);
        assertEquals(surface, restoredGrid.cellAt(0, 0), "快照必须原样落盘并读回");
        assertEquals(RealmSurvey.EMPTY, restoredGrid.cellAt(0, -4), "已勘测的空列也要原样落盘");
        assertEquals(2, restoredGrid.surveyed());
        assertEquals(-8, restoredGrid.originX());
        assertEquals(4, restoredGrid.step());
        assertEquals(3, restoredGrid.size());
        assertEquals(0, restoredGrid.cellAt(64, 64), "恢复后的网格外仍然没有格");
        CompoundTag brokenTag = new CompoundTag();
        CompoundTag brokenRow = new CompoundTag();
        brokenRow.putString("Dimension", surveyDimension.toString());
        brokenRow.putInt("Step", 4);
        brokenRow.putInt("Size", 3);
        brokenRow.putByteArray("Cells", new byte[8]);
        var brokenRows = new net.minecraft.nbt.ListTag();
        brokenRows.add(brokenRow);
        brokenTag.put("Grids", brokenRows);
        var reloadedBroken = RealmSurveyStore.load(brokenTag, RegistryAccess.EMPTY);
        assertNull(reloadedBroken.lastKnown(surveyDimension), "参数与数据长度不符的行必须整行丢弃，不能把整套快照判死");
        assertTrue(reloadedBroken.droppedRows() > 0, "丢弃了多少行要记下来，实机断言才有据可查");
        int[] sandboxPalette = {1, 7, 9};
        int[] sandboxCells = new int[9];
        sandboxCells[0] = RealmSurvey.pack(70, 7, 2, 11, RealmSurvey.WATER);
        sandboxCells[1] = RealmSurvey.EMPTY;
        var selfMarker = new com.arsenalgraft.realm.RealmMarker(-17, 71, 33, com.arsenalgraft.realm.RealmMarker.Kind.SELF);
        var playerMarker = new com.arsenalgraft.realm.RealmMarker(12, 68, -25, com.arsenalgraft.realm.RealmMarker.Kind.PLAYER);
        var structureMarker = new com.arsenalgraft.realm.RealmMarker(4, 64, 8, com.arsenalgraft.realm.RealmMarker.Kind.STRUCTURE);
        int[] sandboxMarkers = com.arsenalgraft.realm.RealmMarker.encode(
                java.util.List.of(selfMarker, playerMarker, structureMarker));
        var sandboxSky = new com.arsenalgraft.network.RealmSandboxPacket.Sky(17500, 0.75f, 0.25f, false);
        var sandbox = new com.arsenalgraft.network.RealmSandboxPacket(surveyDimension, 4, 3, -8, -8,
                sandboxPalette, sandboxCells, sandboxMarkers, sandboxSky, true);
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        com.arsenalgraft.network.RealmSandboxPacket.STREAM_CODEC.encode(wire, sandbox);
        var receivedSandbox = com.arsenalgraft.network.RealmSandboxPacket.STREAM_CODEC.decode(wire);
        assertEquals(surveyDimension, receivedSandbox.dimension());
        assertTrue(receivedSandbox.dormant(), "休眠直读的标记要随包往返");
        assertEquals(sandboxSky, receivedSandbox.sky(), "门里那片天的来源（时刻／雨／雷／有没有天空）必须原样过线");
        assertEquals(17500, receivedSandbox.sky().timeOfDay());
        assertEquals(0.75f, receivedSandbox.sky().rain(), 1e-6f);
        assertEquals(0.25f, receivedSandbox.sky().thunder(), 1e-6f);
        assertFalse(receivedSandbox.sky().ceiling());
        var day = com.arsenalgraft.client.render.SandboxSky.compute(6000, 0f, 0f, false);
        var night = com.arsenalgraft.client.render.SandboxSky.compute(18000, 0f, 0f, false);
        var rain = com.arsenalgraft.client.render.SandboxSky.compute(6000, 1f, 0f, false);
        var storm = com.arsenalgraft.client.render.SandboxSky.compute(6000, 1f, 1f, false);
        var ceiling = com.arsenalgraft.client.render.SandboxSky.compute(6000, 0f, 0f, true);
        assertTrue(com.arsenalgraft.client.render.SandboxSky.luminance(day.top())
                        > com.arsenalgraft.client.render.SandboxSky.luminance(night.top()),
                "门里那片天跟着门里那个世界的昼夜走：正午必须比午夜亮");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.luminance(rain.horizon())
                        < com.arsenalgraft.client.render.SandboxSky.luminance(day.horizon()),
                "那个世界下雨时，门里的天要跟着灰暗");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.luminance(storm.horizon())
                        <= com.arsenalgraft.client.render.SandboxSky.luminance(rain.horizon()),
                "雷雨再压一档，不能比普通雨天更亮");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.luminance(ceiling.horizon())
                        < com.arsenalgraft.client.render.SandboxSky.luminance(night.horizon()),
                "没有天空的维度整幅是暗底，不该冒充星空");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.sunHeight(6000) > 0.99f
                        && Math.abs(com.arsenalgraft.client.render.SandboxSky.sunHeight(0)) < 1e-4f
                        && com.arsenalgraft.client.render.SandboxSky.sunHeight(18000) < -0.99f,
                "时刻到太阳高度的相位：0=日出、6000=正午、18000=午夜");
        float[] east = com.arsenalgraft.client.render.SandboxSky.sunDirection(0);
        float[] overhead = com.arsenalgraft.client.render.SandboxSky.sunDirection(6000);
        float[] west = com.arsenalgraft.client.render.SandboxSky.sunDirection(12000);
        assertTrue(east[0] > 0.99f && Math.abs(east[1]) < 1e-4f && overhead[1] > 0.99f && west[0] < -0.99f,
                "门里那颗太阳的方向跟着门里那个世界的时刻走：0 刻正东、6000 刻天顶、12000 刻正西");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.sunAltitude(6000) > 89f
                        && Math.abs(com.arsenalgraft.client.render.SandboxSky.sunAltitude(0)) < 1e-3f
                        && com.arsenalgraft.client.render.SandboxSky.sunAltitude(18000) < -89f,
                "高度角与太阳高度同相：正午近天顶、日出日落压地平线、午夜在地平线以下（那时天上挂的是月亮）");
        assertTrue(com.arsenalgraft.client.render.SandboxSky.daylight(6000) > 0.99f
                        && com.arsenalgraft.client.render.SandboxSky.daylight(18000) < 1e-4f,
                "白昼系数：正午 1、午夜 0——星星只在夜里出");
        assertEquals(4, receivedSandbox.step());
        assertEquals(3, receivedSandbox.size());
        assertEquals(-8, receivedSandbox.originX());
        assertArrayEquals(sandboxPalette, receivedSandbox.palette());
        assertArrayEquals(sandboxCells, receivedSandbox.cells(), "沙盘快照压缩上线后必须原样还原");
        var receivedMarkers = com.arsenalgraft.realm.RealmMarker.decode(receivedSandbox.markers());
        assertEquals(java.util.List.of(selfMarker, playerMarker, structureMarker), receivedMarkers,
                "三类光点的世界坐标与类别必须原样过线");
        assertEquals(com.arsenalgraft.realm.RealmMarker.Kind.SELF, receivedMarkers.get(0).kind());
        assertEquals(-17, receivedMarkers.get(0).x());
        assertEquals(0, com.arsenalgraft.realm.RealmMarker.encode(java.util.List.of()).length, "没有光点时数据流为空");
        assertThrows(IllegalArgumentException.class, () -> com.arsenalgraft.realm.RealmMarker.decode(new int[]{1, 2, 3}),
                "标记数据长度不是 4 的整数倍必须拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> com.arsenalgraft.realm.RealmMarker.decode(new int[]{1, 2, 3, 99}),
                "未知的标记类别必须拒绝");

        var accounts = new com.arsenalgraft.rift.conquest.ConquestSavedData();
        var iron = ResourceLocation.parse("minecraft:iron_ingot");
        accounts.account(record.owner()).credit(iron, 128);
        UUID order = UUID.randomUUID();
        CompoundTag[] committed = {null};
        var price = java.util.Map.of(iron, 32L);
        assertSame(record, accounts.createRealm(order, record, price,
                () -> committed[0] = accounts.save(new CompoundTag(), RegistryAccess.EMPTY)));
        var recovered = com.arsenalgraft.rift.conquest.ConquestSavedData.load(committed[0], RegistryAccess.EMPTY);
        assertEquals(96, recovered.account(record.owner()).count(iron));
        assertEquals(record.id(), recovered.realmCreations().get(order).record().id());
        assertEquals(1, recovered.realmCreations().pending().size());
        CompoundTag another = record.save(); another.putUUID("Id", UUID.randomUUID());
        assertEquals(record.id(), recovered.createRealm(order, RealmRecord.load(another), price,
                () -> fail("重放已经提交的订单不能再扣费或写入另一世界")).id());
        assertEquals(96, recovered.account(record.owner()).count(iron));
        recovered.realmCreations().applied(order);
        assertTrue(com.arsenalgraft.rift.conquest.ConquestSavedData.load(recovered.save(new CompoundTag(), RegistryAccess.EMPTY),
                RegistryAccess.EMPTY).realmCreations().pending().isEmpty());

        var anchor = new net.minecraft.core.BlockPos(-16, 77, 32);
        UUID edit = UUID.randomUUID();
        int[] cells = {0, 255, 256, 767};
        var work = new RealmWorkLedger.Work(edit, record.id(), record.owner(), 1, "terrain", anchor,
                net.minecraft.core.Direction.WEST, cells, price);
        assertTrue(recovered.orderRealmWork(work, () -> committed[0] = recovered.save(new CompoundTag(), RegistryAccess.EMPTY)));
        var afterWork = com.arsenalgraft.rift.conquest.ConquestSavedData.load(committed[0], RegistryAccess.EMPTY);
        assertEquals(64, afterWork.account(record.owner()).count(iron));
        assertTrue(work.sameOrder(afterWork.realmWorks().pending(record.id())));
        assertEquals(anchor.offset(15, 2, 15), work.position(767));
        assertTrue(work.contains(anchor.offset(15, 2, 15)));
        assertFalse(work.contains(anchor.offset(16, 2, 15)));
        cells[0] = 100; work.cells()[1] = 100;
        assertEquals(0, work.cell(0)); assertEquals(255, work.cell(1));
        assertTrue(afterWork.orderRealmWork(work, () -> fail("已付款改造不能重复扣费")));
        afterWork.realmWorks().complete(edit);
        var finished = com.arsenalgraft.rift.conquest.ConquestSavedData.load(afterWork.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertTrue(finished.realmWorks().pending().isEmpty());
        assertTrue(finished.orderRealmWork(work, () -> fail("已完成改造仍需拒绝重复扣费")));
        assertEquals(64, finished.account(record.owner()).count(iron));
        record.editSequence(1);
        assertEquals(1, RealmRecord.load(record.save()).editSequence());
        var field = new RealmFields.Field(anchor, "light", net.minecraft.core.Direction.WEST);
        record.field(field);
        var shaped = RealmRecord.load(record.save());
        assertEquals(field, shaped.field(anchor.above(3)));
        assertEquals(field, shaped.field(anchor.offset(15, 34, 15)));
        assertNull(shaped.field(anchor.above(2)));
        assertNull(shaped.field(anchor.above(35)));
        assertNull(shaped.field(anchor.offset(16, 3, 0)));
        shaped.removeField(anchor); assertNull(shaped.field(anchor.above(3)));
        assertEquals(field, record.field(anchor.above(3)), "重开后的区域编辑不得改写原快照");
        assertEquals(new net.minecraft.core.BlockPos(-16, 77, -16), RealmShaping.selection(
                new net.minecraft.core.BlockPos(-1, 80, -1), net.minecraft.core.Direction.NORTH));
    }

    @Test
    void changingReturnedDataCannotRewriteWorldOrRefreshItsClock() {
        RealmRecord record = record();
        record.stem().putString("generator", "replaced");
        record.state().putLong("DayTime", 0);
        CompoundTag serialized = record.save();
        serialized.getCompound("Stem").putString("generator", "replaced");
        assertEquals("frozen", record.stem().getString("generator"));
        assertEquals(12345, record.state().getLong("DayTime"));
        var accounts = new com.arsenalgraft.rift.conquest.ConquestSavedData();
        var iron = ResourceLocation.parse("minecraft:iron_ingot");
        accounts.account(record.owner()).credit(iron, 64);
        UUID order = UUID.randomUUID();
        assertThrows(java.io.UncheckedIOException.class, () -> accounts.createRealm(order, record,
                java.util.Map.of(iron, 32L), () -> { throw new java.io.UncheckedIOException(new java.io.IOException("写盘失败")); }));
        assertEquals(64, accounts.account(record.owner()).count(iron));
        assertNull(accounts.realmCreations().get(order));
        assertTrue(accounts.realmCreations().pending().isEmpty());
        assertNull(accounts.createRealm(order, record, java.util.Map.of(iron, 65L), () -> fail("缺料不能提交")));
        assertEquals(64, accounts.account(record.owner()).count(iron));
        accounts.realmCreations().learn(record.owner(), record.source());
        assertTrue(com.arsenalgraft.rift.conquest.ConquestSavedData.load(accounts.save(new CompoundTag(), RegistryAccess.EMPTY),
                RegistryAccess.EMPTY).realmCreations().imprints(record.owner()).contains(record.source()));

        var work = new RealmWorkLedger.Work(UUID.randomUUID(), record.id(), record.owner(), 1, "terrain",
                net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.SOUTH, new int[]{0}, java.util.Map.of(iron, 32L));
        assertThrows(java.io.UncheckedIOException.class, () -> accounts.orderRealmWork(work,
                () -> { throw new java.io.UncheckedIOException(new java.io.IOException("施工订单写盘失败")); }));
        assertEquals(64, accounts.account(record.owner()).count(iron));
        assertNull(accounts.realmWorks().get(work.id()));
        assertTrue(accounts.realmWorks().pending().isEmpty());
        assertTrue(accounts.orderRealmWork(work, () -> {}));
        accounts.realmWorks().complete(work.id()); accounts.realmWorks().retry(work.id());
        assertTrue(work.sameOrder(accounts.realmWorks().pending(record.id())), "完成凭据提交失败后恢复同一施工计划");
        var tooExpensive = new RealmWorkLedger.Work(UUID.randomUUID(), UUID.randomUUID(), record.owner(), 1, "terrain",
                work.anchor(), work.direction(), new int[]{0}, java.util.Map.of(iron, 33L));
        assertFalse(accounts.orderRealmWork(tooExpensive, () -> fail("缺料不允许提交施工")));
        assertEquals(32, accounts.account(record.owner()).count(iron));
    }

    @Test
    void duplicateIdentityAndInvalidStoredIdentityAreRejected() {
        RealmSavedData ledger = new RealmSavedData();
        RealmRecord original = record();
        ledger.add(original);
        assertThrows(IllegalStateException.class, () -> ledger.add(RealmRecord.load(original.save())));
        assertSame(original, ledger.get(original.id()));
        CompoundTag invalid = original.save();
        invalid.putString("Kind", "UNKNOWN_WORLD");
        assertThrows(IllegalArgumentException.class, () -> RealmRecord.load(invalid));
        var creations = new RealmCreationLedger();
        CompoundTag homeTag = original.save(); homeTag.putString("Kind", "HOME");
        RealmRecord home = RealmRecord.load(homeTag);
        UUID order = UUID.randomUUID();
        creations.add(order, home, java.util.Map.of());
        assertThrows(IllegalStateException.class, () -> creations.add(UUID.randomUUID(), home, java.util.Map.of()));
        assertEquals(home.id(), creations.home(home.owner()));
        assertFalse(creations.get(order).matches(UUID.randomUUID(), home.source(), home.kind()));
        creations.get(order).record().invite(UUID.randomUUID(), true);
        assertEquals(original.members(), creations.get(order).record().members(), "订单中的世界快照不可从外部改写");
        long version = original.permissionVersion();
        UUID guest = UUID.randomUUID(); original.invite(guest, false); original.invite(guest, false);
        assertEquals(version + 1, original.permissionVersion(), "重复邀请不重复改变权限版本");

        var anchor = net.minecraft.core.BlockPos.ZERO;
        var direction = net.minecraft.core.Direction.NORTH;
        var work = new RealmWorkLedger.Work(UUID.randomUUID(), home.id(), home.owner(), 1, "terrain", anchor,
                direction, new int[]{0}, java.util.Map.of());
        var works = new RealmWorkLedger(); works.add(work);
        var next = new RealmWorkLedger.Work(UUID.randomUUID(), home.id(), home.owner(), 2, "terrain", anchor,
                direction, new int[]{1}, java.util.Map.of());
        assertThrows(IllegalStateException.class, () -> works.add(next));
        works.complete(work.id()); works.add(next);
        assertThrows(IllegalStateException.class, () -> works.retry(work.id()));
        assertSame(next, works.pending(home.id()));
        var accounts = new com.arsenalgraft.rift.conquest.ConquestSavedData();
        assertTrue(accounts.orderRealmWork(work, () -> {}));
        var forged = new RealmWorkLedger.Work(work.id(), home.id(), home.owner(), 1, "terrain", anchor,
                direction, new int[]{1}, java.util.Map.of());
        assertThrows(IllegalArgumentException.class, () -> accounts.orderRealmWork(forged, () -> fail("不一致的重放不能提交")));
        for (int[] invalidCells : List.of(new int[]{0, 0}, new int[]{-1}, new int[]{768}))
            assertThrows(IllegalArgumentException.class, () -> new RealmWorkLedger.Work(UUID.randomUUID(), home.id(), home.owner(),
                    1, "terrain", anchor, direction, invalidCells, java.util.Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new RealmWorkLedger.Work(UUID.randomUUID(), home.id(), home.owner(),
                0, "terrain", anchor, direction, new int[0], java.util.Map.of()));
        CompoundTag corrupt = work.save(); corrupt.putString("Direction", "up");
        assertThrows(IllegalArgumentException.class, () -> RealmWorkLedger.Work.load(corrupt));
        assertThrows(IllegalArgumentException.class, () -> new RealmFields.Field(anchor, "unknown", direction));
        assertThrows(IllegalArgumentException.class, () -> new RealmFields.Field(anchor, "flow", net.minecraft.core.Direction.UP));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(RealmSurvey.MIN_HEIGHT - 1, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(64, RealmSurvey.MAX_MATERIAL + 1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(64, 0, 16, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(64, 0, 0, 16, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.pack(64, 0, 0, 0, 8));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.createGrid(0, 4, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.createGrid(4, RealmSurvey.MAX_GRID + 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.decode(new byte[12], 4, 2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RealmSurvey.stepFor(-1));
        assertThrows(IllegalArgumentException.class, () ->
                new RealmSurvey.Sampler(RealmSurvey.createGrid(4, 2, 0, 0), (x, z) -> 0, 0));

        java.util.Map<com.arsenalgraft.rift.RiftRitualRoute, Double> tallies =
                new java.util.EnumMap<>(com.arsenalgraft.rift.RiftRitualRoute.class);
        assertEquals(0, GateStyle.of(tallies, 0), "身上一件改造都没有时，门框停在素体配比");
        tallies.put(com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL, 2d);
        tallies.put(com.arsenalgraft.rift.RiftRitualRoute.MAGIC, 2d);
        int even = GateStyle.of(tallies, 4);
        assertTrue(Math.abs(GateStyle.mechanicalWeight(even) - 128) <= 1, "五五开的身体，门框两侧各占一半");
        assertTrue(Math.abs(GateStyle.magicWeight(even) - 128) <= 1);
        assertEquals(0, GateStyle.fleshWeight(even));
        assertEquals(4, GateStyle.grafts(even));
        assertEquals(170, GateStyle.degree(even), "四件改造按六件答满折算改造度");
        tallies.clear();
        tallies.put(com.arsenalgraft.rift.RiftRitualRoute.FLESH, 3d);
        int flesh = GateStyle.of(tallies, 3);
        assertEquals(255, GateStyle.fleshWeight(flesh), "纯血肉的身体，门框整副挂在血肉侧");
        assertEquals(0, GateStyle.mechanicalWeight(flesh));
        assertEquals(0, GateStyle.magicWeight(flesh));
        assertEquals(127, GateStyle.degree(flesh));
        assertEquals(255, GateStyle.mechanicalWeight(flesh) + GateStyle.magicWeight(flesh) + GateStyle.fleshWeight(flesh),
                "三个权重之和恒为 255");
        assertEquals(255, GateStyle.mechanicalWeight(even) + GateStyle.magicWeight(even) + GateStyle.fleshWeight(even));
        assertEquals(0, GateStyle.grafts(GateStyle.pack(0, 0, 0, -3)), "负件数收成零");
        assertEquals(255, GateStyle.degree(GateStyle.pack(0, 255, 0, 400)), "件数与权重都封顶，不会溢出成别的流派");
        assertEquals(255, GateStyle.magicWeight(GateStyle.pack(0, 255, 0, 400)));
        assertEquals(0, GateStyle.mechanicalWeight(GateStyle.pack(-9, 999, 300, 1)));
        assertEquals(255, GateStyle.fleshWeight(GateStyle.pack(-9, 999, 300, 1)));
    }

    private RealmRecord record() {
        CompoundTag stem = new CompoundTag(), state = new CompoundTag();
        stem.putString("generator", "frozen"); state.putLong("DayTime", 12345);
        return new RealmRecord(UUID.randomUUID(), UUID.randomUUID(), ResourceLocation.parse("minecraft:overworld"),
                RealmRecord.Kind.MANIFESTATION, 17, stem, state);
    }
}
