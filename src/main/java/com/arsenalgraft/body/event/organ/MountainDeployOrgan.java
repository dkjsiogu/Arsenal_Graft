package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.CorePartBlock;
import com.arsenalgraft.block.RiftMechanicalAltarBlock;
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
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nonnull;

/**
 * 搬山还原:在非征服战状态的常规地形 PLACE 事件上把压缩的山物品还原到世界中。
 * 兼容独立 mountain_deploy 或合并后的 mountain_compress 器官；战斗中或对巨构投炉时退让给虚影砸山/搬山投炉。
 */
public final class MountainDeployOrgan implements BodyEventOrgan {

    private static final double ENERGY_COST = 10.0;
    private static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "mountain_deploy");
    private static final ResourceLocation MERGED_TEMPLATE = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "mountain_compress");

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
        BlockPos origin = event.origin();
        if (player == null || origin == null) return false;
        if (ConquestRuntime.battle(player.getUUID()) != null) return false;
        Block clicked = player.serverLevel().getBlockState(origin).getBlock();
        if (clicked instanceof RiftMechanicalAltarBlock || clicked instanceof CorePartBlock) return false;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return false;
        CustomData data = held.get(DataComponents.CUSTOM_DATA);
        PlayerModificationData modData = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data != null && data.copyTag().contains("mountain_data", net.minecraft.nbt.Tag.TAG_BYTE_ARRAY)
                && hasDeployCapability(modData)
                && ArcaneEnergy.current(player) >= ENERGY_COST;
    }

    private static boolean hasDeployCapability(PlayerModificationData data) {
        return data.hasActiveModification(TEMPLATE) || data.hasActiveModification(MERGED_TEMPLATE);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) return;

        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return;

        CustomData data = held.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CompoundTag tag = data.copyTag();
        if (!tag.contains("mountain_data")) return;

        byte[] compressed = tag.getByteArray("mountain_data");
        if (compressed.length == 0) return;

        var level = player.serverLevel();
        var owner = player.getUUID();
        BlockPos target = origin.above().immutable();
        int radius = tag.contains("radius") ? tag.getInt("radius") : 16;
        com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                com.arsenalgraft.network.WorldVfxPacket.Kind.MOUNTAIN_DEPLOY,
                target.getX() + 0.5D, target.getY() + 0.1D, target.getZ() + 0.5D,
                0.0F, 1.0F, 0.0F, Math.max(8.0F, Math.min(20.0F, radius)), 1.0F, 0x80ECFF, 0, 28);
        level.playSound(null, target, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.15F, 0.72F);
        MountainScanner.deploy(level, target, compressed, () -> {
            ServerPlayer finisher = level.getServer().getPlayerList().getPlayer(owner);
            return finisher != null && finisher.serverLevel() == level && finisher.isAlive()
                    && finisher.getMainHandItem() == held && !held.isEmpty() && held.get(DataComponents.CUSTOM_DATA) == data
                    && hasDeployCapability(finisher.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA))
                    && ArcaneEnergy.current(finisher) >= ENERGY_COST;
        }, placed -> finish(level.getServer().getPlayerList().getPlayer(owner), held, target, placed));
    }

    private static void finish(ServerPlayer player, ItemStack held, BlockPos target, int placed) {
        if (player == null) return;
        ArcaneEnergy.consume(player, ENERGY_COST);
        held.shrink(1);
        player.serverLevel().playSound(null, target, net.minecraft.sounds.SoundEvents.ANVIL_LAND,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.1F, 0.62F);

        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 3.0, "mountain_deploy", null);

        ArsenalGraft.LOGGER.info("[mountainDeploy] 还原了 {} 个方块的山体", placed);
    }
}
