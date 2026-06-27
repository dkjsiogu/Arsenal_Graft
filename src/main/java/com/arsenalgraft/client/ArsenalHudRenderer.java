package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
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

    private static final int HUD_X = 10;
    private static final int HUD_W = 92;
    private static final int HUD_H = 36;

    private static VoidAspectHudEntry cachedVoidAspect = new VoidAspectHudEntry(
            null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
    private static int cachedActiveMods = 0;
    private static int cachedTotalMods = 0;
    private static long lastCacheUpdate = -100;

    private record VoidAspectHudEntry(@Nullable ResourceLocation spellId, ItemStack bookStack, boolean ready,
                                      int bookIndex, int spellIndex, VoidAspectColorLoader.Color color) {}

    public static void invalidateCache() {
        cachedVoidAspect = new VoidAspectHudEntry(
                null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
        cachedActiveMods = 0;
        cachedTotalMods = 0;
        lastCacheUpdate = -100;
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        updateCache(mc.player);
        renderHud(event.getGuiGraphics(), mc);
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

        int y = Math.max(10, mc.getWindow().getGuiScaledHeight() - 58);
        ArsenalScreenStyle.drawInset(graphics, HUD_X, y, HUD_W, HUD_H);

        graphics.drawString(mc.font,
                Component.translatable("gui.arsenalgraft.hud_mods", cachedActiveMods, cachedTotalMods),
                HUD_X + 6, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

        renderFirstPersonVoidAspectBeam(graphics, mc);
        renderVoidAspectLine(graphics, mc, y + 18);
        renderVoidAspectBook(graphics, mc);
    }

    private static void renderVoidAspectLine(GuiGraphics graphics, Minecraft mc, int y) {
        ResourceLocation spellId = cachedVoidAspect.spellId();
        if (spellId == null) {
            graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.hud_void_aspect_empty"),
                    HUD_X + 6, y, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.hud_void_aspect",
                        cachedVoidAspect.spellIndex() + 1,
                        translatedSpellName(spellId)),
                HUD_X + 6, y, cachedVoidAspect.ready() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM, false);
    }

    private static Component translatedSpellName(ResourceLocation spellId) {
        String key = "spell." + spellId.getNamespace() + "." + spellId.getPath();
        Component translated = Component.translatable(key);
        if (!key.equals(translated.getString())) {
            return translated;
        }
        return Component.literal(spellId.getPath().replace('_', ' '));
    }

    private static void renderVoidAspectBook(GuiGraphics graphics, Minecraft mc) {
        ItemStack bookStack = cachedVoidAspect.bookStack();
        if (bookStack.isEmpty() || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        int x = mc.getWindow().getGuiScaledWidth() - 42;
        int y = Math.max(24, mc.getWindow().getGuiScaledHeight() - 96);
        graphics.renderItem(bookStack, x, y);
    }

    private static void renderFirstPersonVoidAspectBeam(GuiGraphics graphics, Minecraft mc) {
        if (mc.screen != null || !mc.options.getCameraType().isFirstPerson()
                || cachedVoidAspect.bookStack().isEmpty() || cachedVoidAspect.spellId() == null) {
            return;
        }

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float age = mc.player == null ? 0.0f : mc.player.tickCount;
        float sx = w - 38.0f;
        float sy = h - 92.0f;
        float cx = w - 74.0f + (float) Math.sin(age * 0.12f) * 7.0f;
        float cy = h - 116.0f + (float) Math.cos(age * 0.10f) * 3.0f;
        float ex = w - 118.0f;
        float ey = h - 58.0f;
        int main = argb(cachedVoidAspect.color(), 190);
        int glow = argb(cachedVoidAspect.color(), 96);
        int filament = argb(cachedVoidAspect.color(), 225);

        float px = sx;
        float py = sy;
        for (int i = 1; i <= 18; i++) {
            float t = i / 18.0f;
            float x = quad(sx, cx, ex, t);
            float y = quad(sy, cy, ey, t);
            drawBeamSegment(graphics, px, py, x, y, glow, 4);
            drawBeamSegment(graphics, px, py, x, y, main, 1);
            float wave = (float) Math.sin(age * 0.24f + t * 22.0f) * 3.0f;
            drawBeamSegment(graphics, px, py + wave, x, y - wave * 0.35f, filament, 1);
            drawBeamSegment(graphics, px, py - wave * 0.55f, x, y + wave * 0.25f, main, 1);
            px = x;
            py = y;
        }

        for (int i = 0; i < 4; i++) {
            float t = (age * 0.04f + i * 0.25f) % 1.0f;
            int x = Math.round(quad(sx, cx, ex, t));
            int y = Math.round(quad(sy, cy, ey, t)
                    + (float) Math.sin(age * 0.20f + i) * 3.0f);
            graphics.fill(x - 3, y - 3, x + 4, y + 4, argb(cachedVoidAspect.color(), 88));
            graphics.fill(x - 1, y - 1, x + 2, y + 2, argb(cachedVoidAspect.color(), 235));
        }
    }

    private static float quad(float a, float b, float c, float t) {
        float inv = 1.0f - t;
        return a * inv * inv + b * 2.0f * inv * t + c * t * t;
    }

    private static void drawBeamSegment(GuiGraphics graphics, float ax, float ay, float bx, float by,
                                        int color, int radius) {
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(bx - ax, by - ay) / 2.0));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int x = Math.round(ax + (bx - ax) * t);
            int y = Math.round(ay + (by - ay) * t);
            graphics.fill(x - radius, y - radius, x + radius + 1, y + radius + 1, color);
        }
    }

    private static int argb(VoidAspectColorLoader.Color color, int alpha) {
        return (alpha & 0xFF) << 24
                | (color.red() & 0xFF) << 16
                | (color.green() & 0xFF) << 8
                | (color.blue() & 0xFF);
    }
}
