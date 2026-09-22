package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.VanillaHealthCompression;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** 保留原版心形、状态图标和闪烁，压缩高生命值的显示参数，并在心形上方补一行带标签的真实数值。 */
@Mixin(value = Gui.class, priority = 100)
public abstract class CompactHealthMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private int tickCount;
    @Shadow public int leftHeight;
    @Unique private Component arsenalgraft$healthText;
    @Unique private int arsenalgraft$textX;
    @Unique private int arsenalgraft$textY;

    /** 兼容插件在全部 Mixin 合并后关闭此入口，避免叠改第三方心形渲染。 */
    @Unique
    private boolean arsenalgraft$ownsHealthRenderer() {
        return true;
    }

    @Inject(method = "renderHealthLevel", at = @At("HEAD"), require = 0)
    private void arsenalgraft$beginHealth(GuiGraphics graphics, CallbackInfo callback) {
        arsenalgraft$healthText = null;
    }

    @ModifyArgs(method = "renderHealthLevel", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;renderHearts(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/entity/player/Player;IIIIFIIIZ)V"))
    private void arsenalgraft$compressHealth(Args args) {
        if (!arsenalgraft$ownsHealthRenderer() || !VanillaHealthCompression.ownsLayer()) return;
        Player player = args.get(1);
        float maximum = args.get(6);
        int absorption = args.get(9);
        var display = VanillaHealthCompression.display(maximum, player.getHealth(), args.get(8), absorption);
        if (!display.compressed()) return;

        int originalRows = Mth.ceil((maximum + absorption) / 20.0F);
        int originalHeight = (originalRows - 1) * (int) args.get(4) + 10;
        leftHeight += display.reservedHeight() - originalHeight;
        arsenalgraft$textX = args.get(2);
        arsenalgraft$textY = (int) args.get(3) - display.rows() * 10;
        arsenalgraft$healthText = Component.translatable("gui.arsenalgraft.hud_health",
                VanillaHealthCompression.healthValue(player.getHealth(), player.getMaxHealth(), absorption));
        args.set(4, 10);
        args.set(5, player.hasEffect(MobEffects.REGENERATION) ? tickCount % Mth.ceil(display.maximum() + 5) : -1);
        args.set(6, display.maximum());
        args.set(7, display.health());
        args.set(8, display.previous());
        args.set(9, display.absorption());
    }

    @Inject(method = "renderHealthLevel", at = @At("TAIL"), require = 0)
    private void arsenalgraft$drawHealthValue(GuiGraphics graphics, CallbackInfo callback) {
        if (arsenalgraft$healthText == null) return;
        int width = Math.max(1, minecraft.font.width(arsenalgraft$healthText));
        float scale = Math.min(1.0F, 81.0F / width);
        graphics.pose().pushPose();
        graphics.pose().translate(arsenalgraft$textX, arsenalgraft$textY, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(minecraft.font, arsenalgraft$healthText, 0, 0, 0xFFFFFFFF, true);
        graphics.pose().popPose();
    }
}
