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
    public static final int HUD_H = 72;
    public static final int ARCANE_ROW_Y = 26;
    public static final int AETHER_ROW_Y = 37;
    public static final int SPELL_ROW_Y = 48;
    public static final int SKILL_ROW_Y = 60;

    /**
     * HUD 图标边长，见 {@link com.arsenalgraft.client.gui.ModificationIcons#COMPACT}
     * （16 的整数分之一，避免 NEAREST 采样丢行把像素画糊掉）。
     */
    private static final int HUD_ICON = com.arsenalgraft.client.gui.ModificationIcons.COMPACT;
    /** 图标行的水平步进（图标 8px + 4px 间隔）。 */
    private static final int HUD_ICON_STRIDE = 12;
    private static final int CENTER_SAFE_W = 340;
    private static final int BOTTOM_MARGIN = 22;

    private static VoidAspectHudEntry cachedVoidAspect = new VoidAspectHudEntry(
            null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
    private static int cachedActiveMods = 0;
    private static int cachedTotalMods = 0;
    private static List<ResourceLocation> cachedActiveIconIds = List.of();
    private static long lastCacheUpdate = -100;
    private static double cachedArcaneCurrent = -1;
    private static double cachedArcaneMax = 0;
    private static double cachedAetherCurrent = -1;
    private static double cachedAetherMax = 0;

    private record VoidAspectHudEntry(@Nullable ResourceLocation spellId, ItemStack bookStack, boolean ready,
                                      int bookIndex, int spellIndex, VoidAspectColorLoader.Color color) {}

    public static void invalidateCache() {
        cachedVoidAspect = new VoidAspectHudEntry(
                null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
        cachedActiveMods = 0;
        cachedTotalMods = 0;
        cachedActiveIconIds = List.of();
        lastCacheUpdate = -100;
        cachedArcaneCurrent = -1;
        cachedArcaneMax = 0;
        cachedAetherCurrent = -1;
        cachedAetherMax = 0;
    }

    /** 客户端收到魔能同步包后写入 HUD 缓存。 */
    public static void acceptArcaneEnergy(double current, double max) {
        cachedArcaneCurrent = current;
        cachedArcaneMax = Math.max(0, max);
    }

    /** 客户端收到以太相能量同步包后写入 HUD 缓存。 */
    public static void acceptAetherPhaseEnergy(double current, double max) {
        cachedAetherCurrent = current;
        cachedAetherMax = Math.max(0, max);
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
        List<ResourceLocation> iconIds = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive()) {
                cachedActiveMods++;
                if (iconIds.size() < 5) {
                    iconIds.add(mod.getTemplateId());
                }
            }
        }
        cachedActiveIconIds = List.copyOf(iconIds);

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

        renderActiveModIcons(graphics, y);
        renderArcaneEnergyLine(graphics, mc, y + ARCANE_ROW_Y);
        renderVoidAspectLine(graphics, mc, y + SPELL_ROW_Y);
        renderSkillLines(graphics, mc, y + SKILL_ROW_Y);
        renderVoidAspectBook(graphics, y);
        renderAetherPhaseMarker(graphics, mc, y + AETHER_ROW_Y);
    }

    /** 技能槽:在 HUD 底部显示已绑定技能的小图标（无绑定则留空）。 */
    private static void renderSkillLines(GuiGraphics graphics, Minecraft mc, int y) {
        if (mc.player == null) {
            return;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        int x = HUD_X + 6;
        for (int slot = 0; slot < PlayerModificationData.SKILL_LOADOUT_SIZE; slot++) {
            ResourceLocation skill = data.getSkillLoadout(slot);
            if (skill == null) {
                continue;
            }
            if (!com.arsenalgraft.client.gui.SkillIcons.draw(graphics, skill, x, y - 1, HUD_ICON)) {
                graphics.drawString(mc.font,
                        Component.translatable("skill." + skill.getNamespace() + "." + skill.getPath()),
                        x, y, ArsenalScreenStyle.TEXT_DIM, false);
            }
            x += HUD_ICON_STRIDE;
        }
    }

    /** 已激活改造的紧凑图标行(最多 5 枚,8px),让 HUD 一眼能认出装了哪些身体件。 */
    private static void renderActiveModIcons(GuiGraphics graphics, int hudTop) {
        int x = HUD_X + 6;
        int y = hudTop + 15;
        for (ResourceLocation id : cachedActiveIconIds) {
            if (com.arsenalgraft.client.gui.ModificationIcons.draw(graphics, id, x, y, HUD_ICON)) {
                x += HUD_ICON_STRIDE;
            }
        }
    }

    private static void renderArcaneEnergyLine(GuiGraphics graphics, Minecraft mc, int y) {
        if (cachedArcaneCurrent < 0 || cachedArcaneMax <= 0) {
            return;
        }
        String text = Component.translatable("gui.arsenalgraft.hud_arcane_energy",
                compactEnergy(cachedArcaneCurrent), compactEnergy(cachedArcaneMax)).getString();
        graphics.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font, text, hudTextWidth(false)),
                HUD_X + 6, y, ArsenalScreenStyle.OK, false);
    }


    /** 以太相独占一行，不能依赖固定横偏移与魔能共享一行。 */
    private static void renderAetherPhaseMarker(GuiGraphics graphics, Minecraft mc, int y) {
        if (cachedAetherCurrent < 0 || cachedAetherMax <= 0) {
            return;
        }
        String text = Component.translatable("gui.arsenalgraft.hud_aether_phase_marker",
                compactEnergy(cachedAetherCurrent), compactEnergy(cachedAetherMax)).getString();
        graphics.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font, text, hudTextWidth(false)),
                HUD_X + 6, y, ArsenalScreenStyle.ACCENT, false);
    }

    static String compactEnergy(double amount) {
        if (amount >= 1_000_000) return String.format(java.util.Locale.ROOT, "%.1fm", amount / 1_000_000);
        if (amount >= 1_000) return String.format(java.util.Locale.ROOT, "%.1fk", amount / 1_000);
        return Long.toString(Math.round(amount));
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

    /** 与中心安全区冲突时 HUD 上移,顶部留出的净空(给准星/经验条让位)。 */
    private static final int CENTER_CONFLICT_TOP_MARGIN = 116;

    /** HUD 锚点:左下,底边距 {@link #BOTTOM_MARGIN};与中心安全区冲突时上移。布局验证共用此方法。 */
    public static int hudY(int screenW, int screenH) {
        int y = Math.max(10, screenH - HUD_H - BOTTOM_MARGIN);
        int centerX = screenW / 2;
        if (HUD_X + HUD_W > centerX - CENTER_SAFE_W / 2) {
            return Math.max(10, screenH - HUD_H - CENTER_CONFLICT_TOP_MARGIN);
        }
        return y;
    }

}
