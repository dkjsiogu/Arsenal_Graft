package com.arsenalgraft.block;

import com.arsenalgraft.network.OpenRiftConsolePacket;
import com.arsenalgraft.rift.RiftRitualRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Mechanical-side rift pump altar. */
public class RiftMechanicalAltarBlock extends Block implements EntityBlock {
    protected RiftMechanicalAltarBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        // 右键 = 打开镇守控制台(选流派/启动/维护统一走控制台按钮)。无活动仪式时先同步该
        // 祭坛的结构扫描,面板打开即显示外设在位情况;仪式运行中则保持 tick 同步的实时状态,
        // 避免预备态覆盖运行态造成 HUD/面板闪断。
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (!RiftRitualRuntime.current(serverPlayer).visible()) {
                RiftRitualRuntime.syncPreparedStructure(serverPlayer, pos);
            }
            PacketDistributor.sendToPlayer(serverPlayer, new OpenRiftConsolePacket());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RiftMechanicalAltarBlockEntity(pos, state);
    }
}
