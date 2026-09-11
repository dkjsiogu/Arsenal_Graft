package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.rift.ConquestTerrainVisibility;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NeoForge 只提供编译入队事件；这里观察实际完成，避免在异步任务结束前刷新。 */
@Mixin(LevelRenderer.class)
public abstract class ConquestTerrainVisibilityMixin {
    @Shadow private ClientLevel level;

    @Inject(method = "addRecentlyCompiledSection", at = @At("TAIL"))
    private void arsenalgraft$compiledCoreSection(SectionRenderDispatcher.RenderSection section, CallbackInfo callback) {
        ConquestTerrainVisibility.compiled(level, section.getOrigin());
    }
}
