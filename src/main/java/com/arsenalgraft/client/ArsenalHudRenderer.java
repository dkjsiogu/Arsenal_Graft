package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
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

    private static final int HUD_X = 10;
    private static final int HUD_W = 92;
    private static final int HUD_H = 36;
    private static final int CENTER_SAFE_W = 340;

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
        RiftEnvironmentVisuals.render(event.getGuiGraphics(), mc);
        renderHud(event.getGuiGraphics(), mc);
        RiftHudRenderer.render(event.getGuiGraphics(), mc);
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

        int y = hudY(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        ArsenalScreenStyle.drawInset(graphics, HUD_X, y, HUD_W, HUD_H);

        graphics.drawString(mc.font,
                Component.translatable("gui.arsenalgraft.hud_mods", cachedActiveMods, cachedTotalMods),
                HUD_X + 6, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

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

    private static int hudY(int screenW, int screenH) {
        int y = Math.max(10, screenH - 58);
        int centerX = screenW / 2;
        if (HUD_X + HUD_W > centerX - CENTER_SAFE_W / 2) {
            return Math.max(10, screenH - HUD_H - 116);
        }
        return y;
    }

}
