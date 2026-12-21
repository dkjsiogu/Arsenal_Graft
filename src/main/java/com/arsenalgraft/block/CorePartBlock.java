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
    private final boolean modelProxy;

    public CorePartBlock(Properties properties) { this(properties, false); }

    public CorePartBlock(Properties properties, boolean modelProxy) {
        super(properties);
        this.modelProxy = modelProxy;
    }

    @Override
    protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return modelProxy ? net.minecraft.world.level.block.RenderShape.INVISIBLE : super.getRenderShape(state);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos) {
        return modelProxy || super.propagatesSkylightDown(state, world, pos);
    }

    @Override
    protected int getLightBlock(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos) {
        // 代理只用于碰撞；光照线程不能为每条光线展开精细模型形状。
        return modelProxy ? 0 : super.getLightBlock(state, world, pos);
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter world, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) {
        return modelProxy ? com.arsenalgraft.rift.model.CoreModelCollision.shape(world, pos)
                : super.getShape(state, world, pos, context);
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state,
            net.minecraft.world.level.BlockGetter world, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) {
        return modelProxy ? getShape(state, world, pos, context) : super.getCollisionShape(state, world, pos, context);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, net.minecraft.core.Direction direction) {
        return !state.canOcclude() && adjacent.is(this) || super.skipRendering(state, adjacent, direction);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        boolean blockedByHeldItem = !player.getMainHandItem().isEmpty()
                || (!player.getOffhandItem().isEmpty() && !player.isSecondaryUseActive());
        if (blockedByHeldItem) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (com.arsenalgraft.rift.conquest.ConquestRuntime.battle(serverPlayer.getUUID()) != null) {
                return InteractionResult.PASS;
            }
            com.arsenalgraft.rift.conquest.ConquestRuntime.selectCore(serverPlayer, pos);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer,
                    new com.arsenalgraft.network.OpenRiftConsolePacket());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
