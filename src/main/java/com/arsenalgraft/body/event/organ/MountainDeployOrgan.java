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

import javax.annotation.Nonnull;

/**
 * 搬山还原:在 PLACE 事件上把压缩的山物品还原到世界中。
 * 手持 compressed_structure 右键,消耗 10 魔能,把山放置在目标位置。
 */
public final class MountainDeployOrgan implements BodyEventOrgan {

    private static final double ENERGY_COST = 10.0;
    private static final net.minecraft.resources.ResourceLocation COMPRESSED_STRUCTURE_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("arsenalgraft", "compressed_structure");

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.PLACE;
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
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return false;
        return ArcaneEnergy.current(player) >= ENERGY_COST;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) return;

        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return;

        // 读取压缩数据
        CustomData data = held.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CompoundTag tag = data.copyTag();
        if (!tag.contains("mountain_data")) return;

        byte[] compressed = tag.getByteArray("mountain_data");
        if (compressed.length == 0) return;

        // 消耗魔能
        double spent = ArcaneEnergy.consume(player, ENERGY_COST);
        if (spent < ENERGY_COST) return;

        // 消耗物品
        held.shrink(1);

        // 还原地形
        int placed = MountainScanner.decompress(player.serverLevel(), origin.above(1), compressed);

        // 写入信号
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 3.0, "mountain_deploy", null);

        ArsenalGraft.LOGGER.info("[mountainDeploy] 还原了 {} 个方块的山体", placed);
    }
}