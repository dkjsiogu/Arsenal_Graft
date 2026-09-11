package com.arsenalgraft.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** 自生构件不掉资源；交互口使用核心的共享控制台，无逐块 tick。 */
public final class CorePartBlock extends Block {
    public CorePartBlock(Properties properties) { super(properties); }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, net.minecraft.core.Direction direction) {
        return !state.canOcclude() && adjacent.is(this) || super.skipRendering(state, adjacent, direction);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            com.arsenalgraft.rift.conquest.ConquestRuntime.selectCore(serverPlayer, pos);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer,
                    new com.arsenalgraft.network.OpenRiftConsolePacket());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
