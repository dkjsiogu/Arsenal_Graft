package com.arsenalgraft.network;

import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualState;
import com.arsenalgraft.rift.RiftRitualStructure;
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

    // ---------- codec round-trip ----------

    @Test
    void selectBodyHostRoundTrip() {
        SelectBodyHostPacket original = new SelectBodyHostPacket(BodyHostType.MECHANICAL_AUTOMATON);
        assertEquals(original, roundTrip(original, SelectBodyHostPacket.STREAM_CODEC));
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
        CombatModePacket original = new CombatModePacket(true);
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
        RiftRitualState state = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "the_end"),
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL,
                144,
                0.93F,
                0.82F,
                0.97F,
                0.55F,
                0.75F,
                0.41F,
                18,
                27,
                12,
                3,
                new RiftRitualStructure(25, 13, 1, 4, 4, 2, 1, 1)
        );
        SyncRiftRitualStatePacket original = new SyncRiftRitualStatePacket(state);

        assertEquals(original, roundTrip(original, SyncRiftRitualStatePacket.STREAM_CODEC));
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
