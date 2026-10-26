package com.arsenalgraft.client.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 兼容性锚点：真正绘制由 {@link com.arsenalgraft.client.VanillaHealthCompression}
 * 在 {@code RenderGuiLayerEvent.Pre} 里完成（画完直接取消整层，连吸收心也不会再画一次）。
 *
 * <p>这里保留一个 HEAD 注入点，是为了让 {@code HealthMixinCompatibility} 仍能在 Mixin 合并后
 * 扫描 {@code Gui} 的第三方血条注入；检测到第三方时插件会把自绘整套关掉。方法本身不再绘制。</p>
 */
@Mixin(value = Gui.class, priority = 100)
public abstract class CompactHealthMixin {

    /** 兼容插件在全部 Mixin 合并后关闭此入口；第三方血条 Mixin 存在时自动置 false。 */
    @Unique
    private boolean arsenalgraft$ownsHealthRenderer() {
        return true;
    }

    @Inject(method = "renderHealthLevel", at = @At("HEAD"), require = 0)
    private void arsenalgraft$compatibilityHook(GuiGraphics graphics, CallbackInfo callback) {
        // 渲染在 RenderGuiLayerEvent.Pre 中完成；此注入只保留给兼容插件做归属检测。
    }
}
