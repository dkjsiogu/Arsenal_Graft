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
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.energy.MountainScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;

/**
 * 搬山压缩:在 MINE 事件上扫描地形并压缩成物品。
 * 消耗 30 魔能,扫描半径 24 的球形区域,生成 compressed_mountain 物品。
 */
public final class MountainCompressOrgan implements BodyEventOrgan {

    private static final int SCAN_RADIUS = 24;
    private static final double ENERGY_COST = 30.0;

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
        // 检查魔能是否足够
        return ArcaneEnergy.current(player) >= ENERGY_COST;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) return;

        // 消耗魔能
        double spent = ArcaneEnergy.consume(player, ENERGY_COST);
        if (spent < ENERGY_COST) return;

        // 扫描地形
        byte[] compressed = MountainScanner.scan(player.serverLevel(), origin, SCAN_RADIUS);
        if (compressed == null || compressed.length == 0) {
            ArsenalGraft.LOGGER.warn("[mountainCompress] 扫描区域为空或未包含任何方块");
            return;
        }

        // 生成物品
        ItemStack stack = new ItemStack(ArsenalGraft.COMPRESSED_STRUCTURE.get());
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("mountain_data", compressed);
        tag.putInt("radius", SCAN_RADIUS);
        tag.putInt("blocks", compressed.length);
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