package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.rift.RiftEnvironmentVisuals;
import com.arsenalgraft.client.rift.RiftHudRenderer;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.data.VoidAspectColorLoader;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public class ArsenalHudRenderer {

    // 公开为布局单一来源:RiftHudLayoutValidation 直接引用,避免两份坐标漂移。
    public static final int HUD_X = 10;
    public static final int HUD_W = 92;
    public static final int HUD_H = 48;
    private static final int CENTER_SAFE_W = 340;
    private static final int BOTTOM_MARGIN = 22;

    private static VoidAspectHudEntry cachedVoidAspect = new VoidAspectHudEntry(
            null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
    private static int cachedActiveMods = 0;
    private static int cachedTotalMods = 0;
    @Nullable
    private static com.arsenalgraft.body.BodyPressure cachedTopPressure = null;
    private static int cachedTopPressureValue = 0;
    private static long lastCacheUpdate = -100;

    private record VoidAspectHudEntry(@Nullable ResourceLocation spellId, ItemStack bookStack, boolean ready,
                                      int bookIndex, int spellIndex, VoidAspectColorLoader.Color color) {}

    public static void invalidateCache() {
        cachedVoidAspect = new VoidAspectHudEntry(
                null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
        cachedActiveMods = 0;
        cachedTotalMods = 0;
        cachedTopPressure = null;
        cachedTopPressureValue = 0;
        lastCacheUpdate = -100;
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        updateCache(mc.player);
        RiftEnvironmentVisuals.render(event.getGuiGraphics(), mc);
        if (mc.screen != null) {
            return;
        }
        renderHud(event.getGuiGraphics(), mc);
        RiftHudRenderer.render(event.getGuiGraphics(), mc);
        // 战斗浮字:格挡/蓄能重击/过热的关键时刻反馈。
        com.arsenalgraft.client.renderer.CombatFeedbackRenderer.render(event.getGuiGraphics());
    }

    private static void updateCache(LocalPlayer player) {
        long now = player.tickCount;
        if (!shouldRefreshCache(now)) {
            return;
        }
        lastCacheUpdate = now;

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        cachedTotalMods = data.getInstalledCount();
        cachedActiveMods = 0;
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive()) {
                cachedActiveMods++;
            }
        }

        // 身体压力摘要:取超载后的最高压力,给玩家 HUD 级的"要不要压压力"信号。
        cachedTopPressure = null;
        cachedTopPressureValue = 0;
        var snapshot = com.arsenalgraft.client.gui.panel.BodyProfilePanelSupport
                .playerLoadSnapshot(data.getAllModifications());
        for (com.arsenalgraft.body.BodyPressure pressure : com.arsenalgraft.body.BodyPressure.values()) {
            int value = snapshot.pressure(pressure);
            if (value > cachedTopPressureValue) {
                cachedTopPressureValue = value;
                cachedTopPressure = pressure;
            }
        }

        cachedVoidAspect = new VoidAspectHudEntry(
                null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
        var instance = VoidAspectAccess.findFirst(player).orElse(null);
        if (instance != null) {
            ItemStack selectedBook = VoidAspectAccess.selectedBook(instance);
            int selectedSlot = VoidAspectAccess.selectedBookSlot(instance);
            VoidAspectComponent aspect = instance.aspect();
            int spellIndex = selectedSlot < 0 ? 0 : aspect.getSpellIndexForSlot(selectedSlot);
            IronsSpellsCompat.SpellEntry spell = selectedBook.isEmpty()
                    ? null
                    : SpellBridge.getActiveSpell(selectedBook, spellIndex);
            cachedVoidAspect = new VoidAspectHudEntry(
                    spell != null ? spell.spellId() : null,
                    selectedBook.copy(),
                    spell != null,
                    aspect.getActiveBookIndex(),
                    spellIndex,
                    spell != null
                            ? VoidAspectColorLoader.colorFor(spell.schoolId(), spell.spellId())
                            : VoidAspectColorLoader.colorFor(null, null)
            );
        }
    }

    static boolean shouldRefreshCache(long tick) {
        return lastCacheUpdate < 0 || tick - lastCacheUpdate >= 2;
    }

    static void setLastCacheUpdateForTest(long tick) {
        lastCacheUpdate = tick;
    }

    private static void renderHud(GuiGraphics graphics, Minecraft mc) {
        if (cachedTotalMods <= 0) {
            return;
        }

        int y = hudY(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        ArsenalScreenStyle.drawInset(graphics, HUD_X, y, HUD_W, HUD_H);

        graphics.drawString(mc.font,
                Component.translatable("gui.arsenalgraft.hud_mods", cachedActiveMods, cachedTotalMods),
                HUD_X + 6, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

        renderPressureLine(graphics, mc, y + 17);
        renderVoidAspectLine(graphics, mc, y + 29);
        renderVoidAspectBook(graphics, y);
    }

    /** 最高身体压力摘要;无压力时显示"稳定"。压力越高越偏危险色。 */
    private static void renderPressureLine(GuiGraphics graphics, Minecraft mc, int y) {
        Component text;
        int color;
        if (cachedTopPressure == null) {
            text = Component.translatable("gui.arsenalgraft.hud_pressure_stable");
            color = ArsenalScreenStyle.OK;
        } else {
            text = Component.translatable("gui.arsenalgraft.hud_pressure",
                    Component.translatable(cachedTopPressure.translationKey()), cachedTopPressureValue);
            color = cachedTopPressureValue >= 60 ? ArsenalScreenStyle.DANGER
                    : cachedTopPressureValue >= 30 ? ArsenalScreenStyle.ACCENT
                    : ArsenalScreenStyle.TEXT_DIM;
        }
        graphics.drawString(mc.font, trimmedHudText(mc, text, false), HUD_X + 6, y, color, false);
    }

    private static void renderVoidAspectLine(GuiGraphics graphics, Minecraft mc, int y) {
        ResourceLocation spellId = cachedVoidAspect.spellId();
        if (spellId == null) {
            graphics.drawString(mc.font, trimmedHudText(mc,
                            Component.translatable("gui.arsenalgraft.hud_void_aspect_empty"), false),
                    HUD_X + 6, y, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        Component text = Component.translatable("gui.arsenalgraft.hud_void_aspect",
                cachedVoidAspect.spellIndex() + 1, translatedSpellName(spellId));
        graphics.drawString(mc.font, trimmedHudText(mc, text, !cachedVoidAspect.bookStack().isEmpty()),
                HUD_X + 6, y, cachedVoidAspect.ready() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM, false);
    }

    static String trimmedHudText(Minecraft mc, Component text, boolean reserveBookIcon) {
        return ClientTextUtil.trimToWidth(mc.font, text.getString(), hudTextWidth(reserveBookIcon));
    }

    static int hudTextWidth(boolean reserveBookIcon) {
        return HUD_W - 12 - (reserveBookIcon ? 18 : 0);
    }

    private static Component translatedSpellName(ResourceLocation spellId) {
        String key = "spell." + spellId.getNamespace() + "." + spellId.getPath();
        Component translated = Component.translatable(key);
        if (!key.equals(translated.getString())) {
            return translated;
        }
        return Component.literal(spellId.getPath().replace('_', ' '));
    }

    /** 虚相书图标:嵌在 HUD 框右缘、与法术行同行(此前浮在屏幕右侧中下,与主框割裂)。 */
    private static void renderVoidAspectBook(GuiGraphics graphics, int hudTop) {
        ItemStack bookStack = cachedVoidAspect.bookStack();
        if (bookStack.isEmpty()) {
            return;
        }
        graphics.renderItem(bookStack, HUD_X + HUD_W - 20, hudTop + HUD_H - 23);
    }

    /** HUD 锚点:左下,底边距 {@link #BOTTOM_MARGIN};与中心安全区冲突时上移。布局验证共用此方法。 */
    public static int hudY(int screenW, int screenH) {
        int y = Math.max(10, screenH - HUD_H - BOTTOM_MARGIN);
        int centerX = screenW / 2;
        if (HUD_X + HUD_W > centerX - CENTER_SAFE_W / 2) {
            return Math.max(10, screenH - HUD_H - 116);
        }
        return y;
    }

}
