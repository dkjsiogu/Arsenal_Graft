package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.ModificationIcons;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.client.hud.HudLayout;
import com.arsenalgraft.client.hud.HudSkin;
import com.arsenalgraft.client.rift.RiftEnvironmentVisuals;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.data.VoidAspectColorLoader;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 左下角“移植体”状态板。
 *
 * <p>旧版是 150×64 的四行文本框，窄屏还会为了避开中心安全区整块上跳到屏幕中间——玩家
 * 反馈“左边一个状态栏很挡视野”说的就是它。现在缩成 128×42：标题一行、激活改造图标一行、
 * 魔能/以太两条细仪表各一行；宽度随快捷栏左侧空间收缩，永不跳到画面中部。闲置 4 秒后
 * 淡到 62%，仍然可读，但不再像一块盖在世界上的黑板。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public class ArsenalHudRenderer {

    // 布局常量仍公开：RiftHudLayoutValidation 直接引用，避免验证坐标与渲染漂移。
    public static final int HUD_X = HudLayout.MARGIN;
    public static final int HUD_W = HudLayout.LEFT_W;
    public static final int HUD_H = HudLayout.LEFT_H;
    public static final int HEADER_Y = 3;
    public static final int ICON_ROW_Y = 14;
    public static final int ARCANE_ROW_Y = 24;
    public static final int AETHER_ROW_Y = 34;
    /** 法术槽并入标题行右侧，用 2px 冷却线表示就绪，不再单独占一行。 */
    public static final int SPELL_ROW_Y = HEADER_Y;

    private static final int HUD_ICON = ModificationIcons.COMPACT;
    private static final int HUD_ICON_STRIDE = 10;
    private static final float IDLE_ALPHA = 0.72F;
    private static final long ACTIVE_WINDOW_MS = 4000L;
    private static final long FADE_MS = 6000L;

    private static VoidAspectHudEntry cachedVoidAspect = new VoidAspectHudEntry(
            null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
    private static int cachedActiveMods = 0;
    private static int cachedTotalMods = 0;
    private static GraftTier cachedTier = GraftTier.BASIC;
    private static List<ResourceLocation> cachedActiveIconIds = List.of();
    private static com.arsenalgraft.magic.ArcaneArts.Choice cachedNativeArt;
    private static List<com.arsenalgraft.magic.ActiveSkills.Choice> cachedQuickSlots = List.of();
    private static int cachedTotalActiveChoices = 0;
    private static long lastCacheUpdate = -100;
    private static double cachedArcaneCurrent = -1;
    private static double cachedArcaneMax = 0;
    private static double cachedAetherCurrent = -1;
    private static double cachedAetherMax = 0;
    private static long lastActivityMillis = 0L;
    private static long lastSignature = 0L;

    private static final ResourceLocation VOID_ASPECT_ICON =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "void_aspect");
    private static final int ARCANE_COLOR = 0xFF5BE1F0;
    private static final int AETHER_COLOR = 0xFFB8A2FF;

    private record VoidAspectHudEntry(@Nullable ResourceLocation spellId, ItemStack bookStack, boolean ready,
                                      int bookIndex, int spellIndex, VoidAspectColorLoader.Color color) {
    }

    public static void invalidateModifications() {
        cachedActiveMods = 0;
        cachedTotalMods = 0;
        cachedTier = GraftTier.BASIC;
        cachedActiveIconIds = List.of();
        cachedNativeArt = null;
        cachedQuickSlots = List.of();
        cachedTotalActiveChoices = 0;
        lastCacheUpdate = -100;
        lastSignature = 0L;
    }

    public static void invalidateCache() {
        cachedVoidAspect = new VoidAspectHudEntry(
                null, ItemStack.EMPTY, false, 0, 0, VoidAspectColorLoader.colorFor(null, null));
        invalidateModifications();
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
        com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.render(event.getGuiGraphics(), mc);
        if (mc.screen != null) {
            return;
        }
        renderHud(event.getGuiGraphics(), mc);
        RangedWeaponClient.hud(event.getGuiGraphics(), mc);
        GeneticClient.hud(event.getGuiGraphics(), mc);
        com.arsenalgraft.client.rift.ConquestVisuals.hud(event.getGuiGraphics(), mc);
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
        cachedTier = GraftTier.BASIC;
        List<ResourceLocation> iconIds = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive()) {
                cachedActiveMods++;
                var template = mod.getTemplate();
                if (template != null) {
                    GraftTier required = GraftTier.requiredFor(mod.getTemplateId(),
                            template.getBodyProfile().stage(), mod.getLevel());
                    if (required.ordinal() > cachedTier.ordinal()) cachedTier = required;
                }
                if (iconIds.size() < 5) {
                    iconIds.add(mod.getTemplateId());
                }
            }
        }
        cachedActiveIconIds = List.copyOf(iconIds);
        var focus = com.arsenalgraft.magic.ArcaneArts.selected(player);
        cachedNativeArt = focus != null && focus.entry() != null ? focus : null;
        cachedTotalActiveChoices = com.arsenalgraft.magic.ActiveSkills.choices(player).size();
        List<com.arsenalgraft.magic.ActiveSkills.Choice> quick = new ArrayList<>(4);
        for (int slot = 0; slot < 4; slot++) {
            quick.add(com.arsenalgraft.magic.ActiveSkills.slotChoice(player, slot));
        }
        cachedQuickSlots = quick;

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

        long signature = signature(player);
        if (signature != lastSignature) {
            lastSignature = signature;
            lastActivityMillis = Util.getMillis();
        }
    }

    /** 只用于“最近有没有变化”的廉价指纹，不参与渲染。 */
    private static long signature(LocalPlayer player) {
        long s = cachedActiveMods * 31L + cachedTotalMods;
        s = s * 31L + Math.round(cachedArcaneCurrent) * 17L + Math.round(cachedArcaneMax);
        s = s * 31L + Math.round(cachedAetherCurrent) * 17L + Math.round(cachedAetherMax);
        s = s * 31L + (cachedNativeArt != null ? cachedNativeArt.name().hashCode() : 0);
        s = s * 31L + (cachedVoidAspect.spellId() != null ? cachedVoidAspect.spellId().hashCode() : 0);
        s = s * 31L + cachedTotalActiveChoices * 13L;
        for (var choice : cachedQuickSlots) {
            if (choice != null) {
                s = s * 31L + choice.key().hashCode();
                s = s * 31L + com.arsenalgraft.client.gui.ActiveSkillWheelScreen.cooldownTicks(choice);
            } else {
                s = s * 31L + 1;
            }
        }
        s = s * 31L + player.hurtTime + (player.swinging ? 7 : 0);
        return s;
    }

    static boolean shouldRefreshCache(long tick) {
        return lastCacheUpdate < 0 || tick - lastCacheUpdate >= 2;
    }

    static void setLastCacheUpdateForTest(long tick) {
        lastCacheUpdate = tick;
    }

    /** 闲置淡出系数；HUD 可见但让出世界对比度。 */
    static float idleAlpha() {
        long idle = Util.getMillis() - lastActivityMillis;
        if (idle <= ACTIVE_WINDOW_MS) {
            return 1.0F;
        }
        float t = Math.min(1.0F, (idle - ACTIVE_WINDOW_MS) / (float) FADE_MS);
        return 1.0F - (1.0F - IDLE_ALPHA) * t;
    }

    static void markActivityForTest() {
        lastActivityMillis = Util.getMillis();
    }

    private static void renderHud(GuiGraphics graphics, Minecraft mc) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        renderOpeningCapsule(graphics, mc, screenW);
        if (cachedTotalMods <= 0) {
            return;
        }
        float alpha = idleAlpha();
        // 快捷技能栏独立于左侧状态板宽屏阈值，确保 1600×900 GUI Scale 4 下始终清晰可见！
        renderQuickSkillBar(graphics, mc, screenW, screenH, alpha);
        if (!HudLayout.leftVisible(screenW)) {
            return;
        }
        int x = HUD_X;
        int y = hudY(screenW, screenH);
        int w = hudWidth(screenW);

        HudSkin.panel(graphics, x, y, w, HUD_H, alpha);
        graphics.fill(x + 5, y + 1, x + w - 5, y + 3,
                HudSkin.alphaColor(ArsenalScreenStyle.tierAccent(cachedTier), alpha));

        // 标题行：移植核心图标 + “移植体 7/12”；法术槽缩到右端，只留图标和冷却线。
        HudSkin.icon(graphics, HudSkin.ICON_GRAFT, x + 5, y + HEADER_Y, 8, alpha);
        int spellReserve = hasSpellChip() ? 12 : 0;
        String header = Component.translatable("gui.arsenalgraft.hud_mods",
                cachedActiveMods, cachedTotalMods).getString();
        graphics.drawString(mc.font, ClientTextUtil.trimToWidth(mc.font, header, w - 20 - spellReserve),
                x + 16, y + HEADER_Y, HudSkin.alphaColor(ArsenalScreenStyle.TEXT, alpha), false);
        graphics.fill(x + 5, y + 13, x + w - 5, y + 14,
                HudSkin.alphaColor(0x662A363C, alpha));

        renderActiveModIcons(graphics, x, y, w, alpha);
        renderEnergyRow(graphics, mc, x, y + ARCANE_ROW_Y, w, HudSkin.ICON_ARCANE,
                cachedArcaneCurrent, cachedArcaneMax, ARCANE_COLOR, alpha, "gui.arsenalgraft.hud_arcane");
        renderEnergyRow(graphics, mc, x, y + AETHER_ROW_Y, w, HudSkin.ICON_AETHER,
                cachedAetherCurrent, cachedAetherMax, AETHER_COLOR, alpha, "gui.arsenalgraft.hud_aether");
        renderSpellChip(graphics, mc, x, y, w, alpha);
    }

    /** 左上角开荒微胶囊 Y 坐标：Iron's Spellbooks 法力条位于左上角时自动下移避让，留出充足呼吸间距。 */
    public static int openingCapsuleY(boolean ironsTopLeft) {
        return ironsTopLeft ? 44 : HudLayout.MARGIN;
    }

    /** 左上角 1 行极简开荒微胶囊：S2 毕业前常驻提示终端入口与营地方位，毕业后彻底隐身。 */
    private static void renderOpeningCapsule(GuiGraphics graphics, Minecraft mc, int screenW) {
        if (mc.player == null || mc.screen != null || mc.player.isSpectator()) {
            return;
        }
        if (!mc.player.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            return;
        }
        if (!GuidedObjectives.ready() || GuidedObjectives.allComplete()) {
            return;
        }
        String raw = "[J] " + GuidedObjectives.currentTitle();
        Component bearing = GuidedObjectives.fieldOutpostBearing();
        String bearingText = bearing.getString();
        if (!bearingText.isEmpty()) {
            raw = raw + " · " + bearingText;
        }
        int maxW = Math.max(40, screenW - 16);
        String text = ClientTextUtil.trimToWidth(mc.font, raw, maxW - 10);
        int pillW = Math.min(maxW, mc.font.width(text) + 10);
        int pillX = HudLayout.MARGIN;
        int pillY = openingCapsuleY(com.arsenalgraft.integration.spell.IronsManaBarCompat.occupiesTopLeft());
        int pillH = 14;
        float pillAlpha = 0.72F;
        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, HudSkin.alphaColor(0xD80A181E, pillAlpha));
        ArsenalScreenStyle.border1px(graphics, pillX, pillY, pillW, pillH,
                HudSkin.alphaColor(0xFF3E8C96, pillAlpha));
        graphics.fill(pillX + 1, pillY + 1, pillX + 2, pillY + pillH - 1,
                HudSkin.alphaColor(0xFF5CE6F5, pillAlpha));
        graphics.drawString(mc.font, text, pillX + 5, pillY + 3,
                HudSkin.alphaColor(0xFFE4F6F8, 0.92F), false);
    }

    /** 即使只有 1 个可用主动技，也显示 [H] 轮盘角标，消除入口暗门。 */
    public static boolean shouldShowWheelBadge(int totalActiveChoices) {
        return totalActiveChoices >= 1;
    }

    public static boolean shouldRenderQuickBar(int totalMods, int screenW) {
        return totalMods > 0 && screenW / 2 + 96 + 26 <= screenW - HudLayout.MARGIN;
    }

    /**
     * 快捷栏右侧的固定槽位主动技快捷条（紧邻快捷栏右缘，完全避开左下聊天栏、中下生命条与右侧状态栈）。
     *
     * <p>R / Z / X / C 永远占据固定水平槽位坐标，中间槽为空或离线时绘制极简幽灵框，杜绝按键左右跳位。</p>
     */
    private static void renderQuickSkillBar(GuiGraphics graphics, Minecraft mc, int screenW, int screenH, float alpha) {
        if (cachedQuickSlots.isEmpty() || cachedTotalActiveChoices <= 0) return;
        int highestBound = -1;
        for (int i = 0; i < cachedQuickSlots.size(); i++) {
            if (cachedQuickSlots.get(i) != null) highestBound = i;
        }
        if (highestBound < 0) return;
        int visibleSlots = Math.min(cachedQuickSlots.size(),
                Math.max(highestBound + 1, cachedTotalActiveChoices >= 2 ? Math.min(4, cachedTotalActiveChoices) : 1));
        int chipW = 26;
        int chipH = 22;
        int gap = 3;
        int startX = screenW / 2 + 96;
        int maxRight = screenW - HudLayout.MARGIN;
        if (startX + chipW > maxRight) return;
        int barY = screenH - chipH - 4;
        int lastDrawnRight = startX;

        for (int slot = 0; slot < visibleSlots; slot++) {
            int drawX = startX + slot * (chipW + gap);
            if (drawX + chipW > maxRight) break;
            var choice = cachedQuickSlots.get(slot);
            String keyCap = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(slot));
            int kw = Math.max(9, mc.font.width(keyCap) + 3);

            if (choice == null) {
                // 空槽幽灵外框：保持右侧槽位（如 X / C）永不左移
                graphics.fill(drawX, barY, drawX + chipW, barY + chipH, HudSkin.alphaColor(0x52090E14, alpha));
                ArsenalScreenStyle.border1px(graphics, drawX, barY, chipW, chipH, HudSkin.alphaColor(0x5A2E3D4A, alpha));
                graphics.drawString(mc.font, keyCap, drawX + 3, barY + 2,
                        HudSkin.alphaColor(ArsenalScreenStyle.TEXT_FAINT, alpha), false);
                lastDrawnRight = drawX + chipW;
                continue;
            }

            var avail = choice.protocol() != null && mc.player != null ? choice.protocol().availability(mc.player) : null;
            boolean offline = avail != null && !avail.castable();
            boolean degraded = avail != null && avail.status() == com.arsenalgraft.magic.BodyProtocol.Status.DEGRADED;
            int accent = offline ? 0xFF6B7785 : com.arsenalgraft.client.gui.ProtocolIcons.accentColor(mc.player, choice);
            int cooldown = com.arsenalgraft.client.gui.ActiveSkillWheelScreen.cooldownTicks(choice);
            int maxCooldown = com.arsenalgraft.client.gui.ActiveSkillWheelScreen.maxCooldownTicks(choice);
            boolean ready = !offline && cooldown <= 0 && (choice.entry() == null || choice.entry().ready());

            graphics.fill(drawX, barY, drawX + chipW, barY + chipH,
                    HudSkin.alphaColor(offline ? 0x9C080C10 : 0xDC0B1117, alpha));
            int border = HudSkin.alphaColor(ready ? accent : ArsenalScreenStyle.LINE, alpha);
            ArsenalScreenStyle.border1px(graphics, drawX, barY, chipW, chipH, border);
            graphics.fill(drawX + 1, barY + 1, drawX + chipW - 1, barY + 2,
                    HudSkin.alphaColor(ready ? accent : ArsenalScreenStyle.LINE, alpha));

            // 复合器官/投射/耦合图标偏右下放置，避开左上角键帽角标
            graphics.setColor(1.0F, 1.0F, 1.0F, offline ? alpha * 0.38F : (ready ? alpha : alpha * 0.50F));
            com.arsenalgraft.client.gui.ProtocolIcons.drawChoice(graphics, mc.player, choice, drawX + 11, barY + 7, 12);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);

            if (degraded) {
                graphics.fill(drawX + chipW - 5, barY + 3, drawX + chipW - 2, barY + 6,
                        HudSkin.alphaColor(0xFFE6A23C, alpha));
            }
            if (offline) {
                graphics.fill(drawX + 3, barY + chipH / 2, drawX + chipW - 3, barY + chipH / 2 + 1,
                        HudSkin.alphaColor(0xCC9EA8B4, alpha));
            } else if (cooldown > 0 && maxCooldown > 0) {
                float ratio = Mth.clamp((float) cooldown / maxCooldown, 0.0F, 1.0F);
                int h = Math.max(2, Math.round((chipH - 2) * ratio));
                graphics.fill(drawX + 1, barY + chipH - 1 - h, drawX + chipW - 1, barY + chipH - 1,
                        HudSkin.alphaColor(0x98070B0F, alpha));
                String sec = String.format(java.util.Locale.ROOT, "%.0f", Math.ceil(cooldown / 20.0F));
                graphics.drawCenteredString(mc.font, sec, drawX + chipW / 2 + 2, barY + 8,
                        HudSkin.alphaColor(ArsenalScreenStyle.COPPER, alpha));
            }

            // 左上独立深底键帽角标（绝不压盖图标）
            graphics.fill(drawX + 1, barY + 1, drawX + 1 + kw, barY + 10, HudSkin.alphaColor(0xEE090E14, alpha));
            graphics.drawString(mc.font, keyCap, drawX + 3, barY + 2,
                    HudSkin.alphaColor(ready ? accent : ArsenalScreenStyle.TEXT_DIM, alpha), false);

            lastDrawnRight = drawX + chipW;
        }
        if (shouldShowWheelBadge(cachedTotalActiveChoices)) {
            String wheelKey = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.ACTIVE_SKILL_WHEEL);
            int pillW = Math.max(16, mc.font.width(wheelKey) + 6);
            int pillX = lastDrawnRight + gap;
            if (pillX + pillW <= maxRight) {
                graphics.fill(pillX, barY + 4, pillX + pillW, barY + chipH - 2, HudSkin.alphaColor(0xCC0D141B, alpha));
                ArsenalScreenStyle.border1px(graphics, pillX, barY + 4, pillW, chipH - 6,
                        HudSkin.alphaColor(ArsenalScreenStyle.ACCENT_DIM, alpha));
                graphics.drawCenteredString(mc.font, wheelKey, pillX + pillW / 2, barY + 8,
                        HudSkin.alphaColor(ArsenalScreenStyle.ACCENT, alpha));
            }
        }
    }

    /** 已激活改造的紧凑图标行(最多 5 枚,8px)。 */
    private static void renderActiveModIcons(GuiGraphics graphics, int hudX, int hudY, int width, float alpha) {
        if (cachedActiveIconIds.isEmpty()) {
            return;
        }
        int x = hudX + 5;
        int y = hudY + ICON_ROW_Y;
        int limit = Math.max(0, (width - 10) / HUD_ICON_STRIDE);
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        for (int i = 0; i < cachedActiveIconIds.size() && i < limit; i++) {
            if (ModificationIcons.drawBare(graphics, cachedActiveIconIds.get(i), x, y, HUD_ICON)) {
                x += HUD_ICON_STRIDE;
            }
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void renderEnergyRow(GuiGraphics graphics, Minecraft mc, int hudX, int y, int width,
                                        ResourceLocation icon, double current, double max, int color,
                                        float alpha, String key) {
        HudSkin.icon(graphics, icon, hudX + 5, y - 1, 8, alpha);
        boolean known = current >= 0 && max > 0;
        float ratio = known ? (float) (current / max) : 0.0F;
        String label = Component.translatable(key).getString();
        int labelW = Math.min(38, mc.font.width(label));
        int barX = hudX + 16 + labelW + 4;
        graphics.drawString(mc.font, label,
                hudX + 16, y - 1, HudSkin.alphaColor(ArsenalScreenStyle.TEXT_DIM, alpha), false);
        String value = known
                ? compactEnergy(current)
                : Component.translatable("gui.arsenalgraft.hud_unknown").getString();
        int valueColor = known ? color : ArsenalScreenStyle.TEXT_FAINT;
        String fitted = ClientTextUtil.trimToWidth(mc.font, value, 40);
        int valueW = Math.min(34, mc.font.width(fitted));
        fitted = ClientTextUtil.trimToWidth(mc.font, fitted, valueW);
        valueW = mc.font.width(fitted);
        int barW = Math.max(16, (hudX + width - 4 - valueW - 3) - barX);
        HudSkin.bar(graphics, barX, y, barW, 7, ratio, color, alpha);
        int textX = hudX + width - 4 - valueW;
        graphics.drawString(mc.font, fitted, textX, y - 1,
                HudSkin.alphaColor(valueColor, alpha), false);
    }

    /** 法术槽：原生法术走奥术图标，虚相法术走改造图标，底部 2px 线表示冷却。 */
    private static void renderSpellChip(GuiGraphics graphics, Minecraft mc, int hudX, int y, int width, float alpha) {
        if (!hasSpellChip()) {
            return;
        }
        int iconX = hudX + width - 13;
        if (cachedNativeArt != null) {
            HudSkin.icon(graphics, HudSkin.ICON_ARCANE, iconX, y + HEADER_Y, 8, alpha);
            var art = cachedNativeArt.entry().art();
            if (art.cooldown() > 0 && art.recovery() > 0) {
                float progress = Mth.clamp((float) art.cooldown() / art.recovery(), 0.0F, 1.0F);
                int lineW = Math.round((width - 10) * (1.0F - progress));
                graphics.fill(hudX + 5, y + HEADER_Y + 9, hudX + 5 + lineW, y + HEADER_Y + 10,
                        HudSkin.alphaColor(ArsenalScreenStyle.MAGIC_GOLD, alpha));
            }
            return;
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
        boolean drawn = ModificationIcons.draw(graphics, VOID_ASPECT_ICON, iconX, y + HEADER_Y, HUD_ICON);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (drawn) {
            var c = cachedVoidAspect.color();
            int color = cachedVoidAspect.ready()
                    ? 0xFF000000 | (c.red() << 16) | (c.green() << 8) | c.blue()
                    : ArsenalScreenStyle.TEXT_FAINT;
            graphics.fill(iconX, y + HEADER_Y + 9, iconX + 8, y + HEADER_Y + 10,
                    HudSkin.alphaColor(color, alpha));
        }
    }

    private static boolean hasSpellChip() {
        return cachedNativeArt != null || cachedVoidAspect.spellId() != null;
    }

    static String compactEnergy(double amount) {
        if (amount >= 1_000_000) return String.format(java.util.Locale.ROOT, "%.1fm", amount / 1_000_000);
        if (amount >= 1_000) return String.format(java.util.Locale.ROOT, "%.1fk", amount / 1_000);
        return Long.toString(Math.round(amount));
    }

    static String trimmedHudText(Minecraft mc, Component text, boolean reserveBookIcon) {
        return ClientTextUtil.trimToWidth(mc.font, text.getString(), hudTextWidth(reserveBookIcon));
    }

    static int hudTextWidth(boolean reserveBookIcon) {
        return HUD_W - 12 - (reserveBookIcon ? 18 : 0);
    }

    /** 面板宽度：不越过快捷栏左缘，窄屏缩宽度而不是上移。 */
    public static int hudWidth(int screenW) {
        return HudLayout.leftWidth(screenW);
    }

    /** HUD 锚点：左下角固定，底边距 8px；不再因中心安全区上移。 */
    public static int hudY(int screenW, int screenH) {
        return Math.max(HudLayout.MARGIN, screenH - HUD_H - HudLayout.MARGIN);
    }

    /** 供布局验证/测试读取当前行高。 */
    public static int energyRowBottom() {
        return AETHER_ROW_Y + 8;
    }

}
