package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalShape;
import net.neoforged.neoforge.event.EventHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 私人下界的黑曜石框架按原版形状点燃，继续尊重 NeoForge 的建门事件。 */
@Mixin(BaseFireBlock.class)
public abstract class RealmNativeFireMixin {
    @Inject(method = "onPlace", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$igniteReturn(BlockState state, Level level, BlockPos pos, BlockState previous,
                                           boolean moving, CallbackInfo callback) {
        if (!(level instanceof RealmServerLevel realm) || previous.is(state.getBlock())
                || realm.realm().kind() != RealmRecord.Kind.MANIFESTATION || !realm.realm().source().equals(Level.NETHER.location())) return;
        var shape = EventHooks.onTrySpawnPortal(level, pos, PortalShape.findEmptyPortalShape(level, pos, Direction.Axis.X));
        if (shape.isPresent()) { shape.get().createPortalBlocks(); callback.cancel(); }
    }
}
