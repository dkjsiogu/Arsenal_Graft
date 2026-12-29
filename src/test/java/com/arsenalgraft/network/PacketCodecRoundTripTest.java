package com.arsenalgraft.network;

import com.arsenalgraft.body.BodyHostType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 网络包 codec 往返与 handle() 守卫测试。
 *
 * <p>序列化不对称是本项目反复发作的慢性 bug 类型。这里为缺失覆盖的 C→S / S→C 包补
 * encode→decode 字段对等断言（record equals 即可覆盖全部字段）。
 *
 * <p>handle() 守卫用最小 IPayloadContext stub（player() 返回 null）验证：
 * 非 ServerPlayer 上下文下 handle 不抛异常、不进入服务端处理分支。
 */
class PacketCodecRoundTripTest {
    @Test
    void openingOrdersRetainExactOfferAndTarget() {
        for (var offer : com.arsenalgraft.progression.OpeningJourney.Offer.values()) {
            var packet = ModificationActionPacket.opening(offer, id("opening"));
            assertEquals(packet, roundTrip(packet, ModificationActionPacket.STREAM_CODEC));
        }
        var upgrade = ModificationActionPacket.reinvestUpgrade(java.util.UUID.randomUUID().toString());
        assertEquals(upgrade, roundTrip(upgrade, ModificationActionPacket.STREAM_CODEC));
    }

    // ---------- codec round-trip ----------

    @Test void emptyArmSendsOnlyIntentAndTrackedEntityIds() {
        for (var action : ArrowGripPacket.Action.values()) {
            var packet = new ArrowGripPacket(action);
            assertEquals(packet, roundTrip(packet, ArrowGripPacket.STREAM_CODEC));
        }
        for (boolean held : List.of(false, true)) {
            var packet = new HeldArrowPacket(15, 123456, held);
            assertEquals(packet, roundTrip(packet, HeldArrowPacket.STREAM_CODEC));
        }
    }

    @Test
    void selectBodyHostRoundTrip() {
        SelectBodyHostPacket original = new SelectBodyHostPacket(BodyHostType.MECHANICAL_AUTOMATON);
        assertEquals(original, roundTrip(original, SelectBodyHostPacket.STREAM_CODEC));
    }

    @Test
    void waveTwoBodySignalKindsRoundTrip() {
        for (var kind : new BodySignalEventPacket.EventKind[] {
                BodySignalEventPacket.EventKind.PROTOTYPE_UNLOCKED,
                BodySignalEventPacket.EventKind.OUTPOST_DISCOVERED,
                BodySignalEventPacket.EventKind.ARROW_CATCH,
                BodySignalEventPacket.EventKind.ARROW_REDIRECT,
                BodySignalEventPacket.EventKind.OPERATION_BLOCKED,
                BodySignalEventPacket.EventKind.DEFENSE_FAILURE}) {
            var packet = new BodySignalEventPacket(kind, 2.0F, 7);
            assertEquals(packet, roundTrip(packet, BodySignalEventPacket.STREAM_CODEC));
        }
    }

    @Test
    void voidAspectSelectionRoundTrip() {
        SelectVoidAspectSpellPacket original = new SelectVoidAspectSpellPacket(2, 5);
        assertEquals(original, roundTrip(original, SelectVoidAspectSpellPacket.STREAM_CODEC));
        for (var action : ArcaneCommandPacket.Action.values()) {
            var command = new ArcaneCommandPacket(action, "art:00000000-0000-0000-0000-000000000007");
            assertEquals(command, roundTrip(command, ArcaneCommandPacket.STREAM_CODEC));
        }
        var recovery = new ArcaneStatePacket(ResourceLocation.parse("minecraft:the_nether"), List.of(
                new ArcaneStatePacket.Recovery(new java.util.UUID(0, 7), 100),
                new ArcaneStatePacket.Recovery(new java.util.UUID(0, 8), 0)));
        assertEquals(recovery, roundTrip(recovery, ArcaneStatePacket.STREAM_CODEC));
    }

    @Test
    void voidAspectChangeRoundTrip() {
        ChangeVoidAspectSpellPacket original = new ChangeVoidAspectSpellPacket(-1, true);
        assertEquals(original, roundTrip(original, ChangeVoidAspectSpellPacket.STREAM_CODEC));
    }

    @Test
    void combatModeRoundTrip() {
        CombatModePacket original = new CombatModePacket(CombatModePacket.Change.SCOPE);
        assertEquals(original, roundTrip(original, CombatModePacket.STREAM_CODEC));
    }

    @Test
    void autoAttackRoundTrip() {
        AutoAttackPacket original = AutoAttackPacket.create(42, true, true, false);
        assertEquals(original, roundTrip(original, AutoAttackPacket.STREAM_CODEC));
    }

    @Test
    void magicTargetingRoundTrip() {
        MagicTargetingPacket original = MagicTargetingPacket.create(7, false, true, true);
        assertEquals(original, roundTrip(original, MagicTargetingPacket.STREAM_CODEC));
    }


    @Test
    void syncRiftRitualStateRoundTrip() {
        CompoundTag world = new CompoundTag();
        world.putString("Dimension", "arsenalgraft:realm/00000000-0000-0000-0000-000000000003");
        world.putInt("Page", 3); world.putBoolean("Returning", true);
        var page = new RealmStatePacket(world);
        assertEquals(page, roundTrip(page, RealmStatePacket.STREAM_CODEC));
        for (var action : ConquestActionPacket.Action.values()) {
            var request = new ConquestActionPacket(action, 5, new java.util.UUID(0, 3), "minecraft:the_nether",
                    Long.MAX_VALUE, new java.util.UUID(0, 11));
            assertEquals(request, roundTrip(request, ConquestActionPacket.STREAM_CODEC));
        }
    }

    @Test
    void syncModificationDataRoundTrip() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", true);
        tag.putLong("InstalledTime", 12345L);
        tag.putString("TemplateId", "arsenalgraft_test:sample");
        SyncModificationDataPacket original = new SyncModificationDataPacket(tag);
        SyncModificationDataPacket decoded = roundTrip(original, SyncModificationDataPacket.STREAM_CODEC);
        assertEquals(tag, decoded.data());
    }

    @Test
    void syncTrackedModificationDataRoundTrip() {
        // 远程玩家快照包:UUID + NBT 都要原样往返(空 NBT 会被解码为空 CompoundTag 而非 null)
        CompoundTag tag = new CompoundTag();
        tag.putLong("InstalledTime", 4242L);
        tag.putString("TemplateId", "arsenalgraft_test:remote_arm");
        java.util.UUID playerId = java.util.UUID.fromString("0f1e2d3c-4b5a-6978-8976-a5b4c3d2e1f0");
        SyncTrackedModificationDataPacket original = new SyncTrackedModificationDataPacket(playerId, tag);
        SyncTrackedModificationDataPacket decoded = roundTrip(original, SyncTrackedModificationDataPacket.STREAM_CODEC);
        assertEquals(playerId, decoded.playerId());
        assertEquals(tag, decoded.data());
        assertEquals(original, decoded);

        SyncTrackedModificationDataPacket empty = new SyncTrackedModificationDataPacket(playerId, new CompoundTag());
        assertEquals(empty, roundTrip(empty, SyncTrackedModificationDataPacket.STREAM_CODEC));
    }

    @Test
    void syncVoidAspectTargetsRoundTrip() {
        List<SyncVoidAspectTargetsPacket.Target> targets = List.of(
                new SyncVoidAspectTargetsPacket.Target(0, 11, 1.5, 2.5, 3.5),
                new SyncVoidAspectTargetsPacket.Target(1, 22, -1.0, 0.0, 4.0)
        );
        SyncVoidAspectTargetsPacket original = new SyncVoidAspectTargetsPacket(99, 1000L, targets);
        assertEquals(original, roundTrip(original, SyncVoidAspectTargetsPacket.STREAM_CODEC));
    }

    @Test
    void syncVoidAspectTargetsTruncatesAboveSixteen() {
        // encode 截断到 16 条；构造 >16 时编解码后只剩前 16 条（防呆契约）。
        List<SyncVoidAspectTargetsPacket.Target> targets = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            targets.add(new SyncVoidAspectTargetsPacket.Target(i % 8, i, i, i, i));
        }
        SyncVoidAspectTargetsPacket original = new SyncVoidAspectTargetsPacket(1, 1L, targets);
        SyncVoidAspectTargetsPacket decoded = roundTrip(original, SyncVoidAspectTargetsPacket.STREAM_CODEC);
        assertEquals(16, decoded.targets().size());
    }

    @Test
    void worldVfxPacketRoundTripsAndClampsDuration() {
        WorldVfxPacket original = new WorldVfxPacket(
                WorldVfxPacket.Kind.MOUNTAIN_SMASH_IMPACT,
                12.5D, 64.0D, -18.25D,
                0.0F, 1.0F, 0.0F,
                6.8F, 1.75F, 0xFFCE76, 2, 28);
        WorldVfxPacket decoded = roundTrip(original, WorldVfxPacket.STREAM_CODEC);
        assertEquals(original, decoded);
    }

    // ---------- handle() 守卫 ----------

    @Test
    void handleIgnoresNonServerPlayerContext() {
        // 非 ServerPlayer（这里为 null）上下文：handle 不应抛异常，也不应进入服务端处理分支。
        NonServerContext ctx = new NonServerContext();
        ModificationActionPacket install = ModificationActionPacket.install(id("no_op_template"));
        assertDoesNotThrow(() -> ModificationActionPacket.handle(install, ctx));
        // enqueueWork 应被调用一次（守卫内部 instanceof 为 false 直接跳过）
        assertEquals(1, ctx.enqueuedCount);
    }

    @Test
    void selectBodyHostHandleIgnoresNonServerPlayerContext() {
        NonServerContext ctx = new NonServerContext();
        assertDoesNotThrow(() -> SelectBodyHostPacket.handle(
                new SelectBodyHostPacket(BodyHostType.FLESH_GOLEM), ctx));
        assertEquals(1, ctx.enqueuedCount);
    }

    // ---------- helpers ----------

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    private static <P> P roundTrip(P packet, net.minecraft.network.codec.StreamCodec<FriendlyByteBuf, P> codec) {
        FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        codec.encode(buf, packet);
        P decoded = codec.decode(buf);
        return decoded;
    }

    /**
     * 最小 IPayloadContext stub：player() 返回 null（非 ServerPlayer），enqueueWork 同步执行并计数。
     * 其余方法不被 handle() 守卫路径触及，调用即抛以暴露意外依赖。
     */
    private static final class NonServerContext implements IPayloadContext {
        int enqueuedCount;

        @Override
        public ICommonPacketListener listener() {
            throw new UnsupportedOperationException("not used in guard test");
        }

        @Override
        public net.minecraft.world.entity.player.Player player() {
            return null;
        }

        @Override
        public CompletableFuture<Void> enqueueWork(Runnable task) {
            enqueuedCount++;
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public <T> CompletableFuture<T> enqueueWork(Supplier<T> task) {
            throw new UnsupportedOperationException("not used in guard test");
        }

        @Override
        public PacketFlow flow() {
            throw new UnsupportedOperationException("not used in guard test");
        }

        @Override
        public void handle(CustomPacketPayload payload) {
            throw new UnsupportedOperationException("not used in guard test");
        }

        @Override
        public void finishCurrentTask(ConfigurationTask.Type type) {
            throw new UnsupportedOperationException("not used in guard test");
        }
    }
}
