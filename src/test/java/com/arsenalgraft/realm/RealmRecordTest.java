package com.arsenalgraft.realm;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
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
    }

    private RealmRecord record() {
        CompoundTag stem = new CompoundTag(), state = new CompoundTag();
        stem.putString("generator", "frozen"); state.putLong("DayTime", 12345);
        return new RealmRecord(UUID.randomUUID(), UUID.randomUUID(), ResourceLocation.parse("minecraft:overworld"),
                RealmRecord.Kind.MANIFESTATION, 17, stem, state);
    }
}
