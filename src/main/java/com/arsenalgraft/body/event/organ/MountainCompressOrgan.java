package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.energy.MountainScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nonnull;

/**
 * 搬山压缩:在 MINE 事件上扫描地形并压缩成物品。
 * 消耗 30 魔能,扫描半径 24 的球形区域,生成 compressed_mountain 物品。
 */
public final class MountainCompressOrgan implements BodyEventOrgan {

    private static final int SCAN_RADIUS = 24;
    private static final double ENERGY_COST = 30.0;
    private static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "mountain_compress");

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.MINE;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        if (player == null || event.origin() == null) return false;
        return canCompress(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA),
                player.isShiftKeyDown(), ArcaneEnergy.current(player));
    }

    static boolean canCompress(PlayerModificationData data, boolean explicitIntent, double energy) {
        return explicitIntent && data.hasActiveModification(TEMPLATE) && energy >= ENERGY_COST;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) return;

        var level = player.serverLevel();
        var owner = player.getUUID();
        BlockPos anchor = origin.immutable();
        com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                com.arsenalgraft.network.WorldVfxPacket.Kind.MOUNTAIN_COMPRESS,
                anchor.getX() + 0.5D, anchor.getY() + 0.5D, anchor.getZ() + 0.5D,
                0.0F, 1.0F, 0.0F, SCAN_RADIUS, 1.0F, 0x7CE8FF, 0, 26);
        level.playSound(null, anchor, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.05F, 0.65F);
        MountainScanner.capture(level, anchor, SCAN_RADIUS, result -> {
            ServerPlayer finisher = level.getServer().getPlayerList().getPlayer(owner);
            if (finisher != null && finisher.serverLevel() == level && finisher.isAlive()
                    && canCompress(finisher.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA), true, ArcaneEnergy.current(finisher))) {
                finish(finisher, anchor, result);
            }
        });
    }

    private static void finish(ServerPlayer player, BlockPos origin, MountainScanner.ScanResult result) {
        byte[] compressed = result.data();
        ArcaneEnergy.consume(player, ENERGY_COST);
        player.serverLevel().playSound(null, origin, net.minecraft.sounds.SoundEvents.END_PORTAL_FRAME_FILL,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.1F, 1.25F);
        // 生成物品
        ItemStack stack = new ItemStack(ArsenalGraft.COMPRESSED_STRUCTURE.get());
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("mountain_data", compressed);
        tag.putString("mountain_digest", MountainScanner.digest(compressed));
        tag.putInt("mountain_version", 1);
        tag.putInt("radius", SCAN_RADIUS);
        tag.putInt("blocks", result.count());
        // 记录锚点位置用于缩略图渲染
        tag.putInt("originX", origin.getX());
        tag.putInt("originY", origin.getY());
        tag.putInt("originZ", origin.getZ());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        // 给玩家
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }

        // 写入信号网络
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 5.0, "mountain_compress", null);

        ArsenalGraft.LOGGER.info("[mountainCompress] 压缩了 {} 字节的山体数据到物品", compressed.length);
    }
}
