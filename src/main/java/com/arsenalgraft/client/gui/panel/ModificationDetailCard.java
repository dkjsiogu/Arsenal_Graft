package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.ModificationIcons;
import com.arsenalgraft.synergy.SynergyResolver;
import com.arsenalgraft.synergy.SynergyRule;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * 选中改造的详情卡片:一屏四行,只回答"要不要装它"。
 *
 * <p>它取代的是一块纵向文字倾泻区(名称/槽位/契约链/效果描述/路线目标/材料/身体负载
 * 全部串成一列,靠滚动看)。那块东西有两个毛病:一是<b>高度算错了</b>——按 46px 切位置、
 * 按 146px 画底板,一路画到终端窗口外面;二是就算高度对,46px 里塞七个分区也只能看到头两行,
 * 剩下的要滚——而滚动详情正是"配置效率低"的老毛病换了个地方复发。</p>
 *
 * <p>所以这里只留<b>决策信息</b>:装在哪(槽位余量)、装了会不会超载(负载增量)、装不装得起
 * (材料够不够)。描述、契约链、路线目标这些"读物"移到格子的悬停 tooltip——
 * 那是零版面成本的地方,也是玩家在物品栏里已经习惯去看的地方。</p>
 */
public final class ModificationDetailCard {

    private static final int PAD = 4;
    private static final int ICON_ROW_H = ModificationIcons.SIZE;
    private static final int LINE_H = 10;

    private ModificationDetailCard() {
    }

    /**
     * @param installed  同一模板的已装实例;有则显示启用状态,没有则显示可否安装
     * @param chipCount  给定品级手里能用的芯片数(高品级顶替低品级)
     * @param itemCount  背包里某物品的数量
     */
    public static void render(GuiGraphics g, Font font, int x, int y, int w, int h,
                              @Nullable TemplateSummary summary,
                              @Nullable InstalledModification installed,
                              @Nullable PlayerModificationData data,
                              boolean creative,
                              ToIntFunction<GraftTier> chipCount,
                              ToIntFunction<ResourceLocation> itemCount) {
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        if (summary == null) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_to_install"),
                    x + PAD + 2, y + PAD + 2, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }

        int cx = x + PAD;
        int cy = y + PAD;
        int innerW = w - PAD * 2;

        // ── 行 1:图标 + 名称 + 状态 ──
        ModificationIcons.draw(g, summary.id(), cx, cy, ModificationIcons.SIZE);
        Status status = status(summary, installed, data, creative, chipCount, itemCount);
        int statusW = font.width(status.label());
        g.drawString(font, status.label(), x + w - PAD - statusW, cy + 4, status.color(), false);
        int nameX = cx + ICON_ROW_H + 4;
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(),
                        Math.max(8, x + w - PAD - statusW - 6 - nameX)),
                nameX, cy + 4, ArsenalScreenStyle.TEXT, false);
        cy += ICON_ROW_H + 2;

        // ── 行 2:槽位余量 · 路线 ──
        drawSlotLine(g, font, cx, cy, innerW, summary, data);
        cy += LINE_H;

        // ── 行 3:负载增量(只列这件改造真正占用的资源) ──
        drawLoadLine(g, font, cx, cy, innerW, summary, installed != null, data);
        cy += LINE_H;

        // ── 行 4:材料 ──
        drawCostLine(g, font, cx, cy, innerW, summary, creative, chipCount, itemCount);
    }

    private static void drawSlotLine(GuiGraphics g, Font font, int x, int y, int w,
                                     TemplateSummary summary, @Nullable PlayerModificationData data) {
        String slotName = Component.translatable(summary.slot().getTranslationKey()).getString();
        String text = slotName;
        int color = ArsenalScreenStyle.TEXT_DIM;
        if (data != null) {
            int used = data.slotUsage(summary.slot());
            int cap = data.effectiveSlotCapacity(summary.slot());
            text = slotName + " " + used + "/" + cap;
            if (used >= cap) {
                color = ArsenalScreenStyle.DANGER;
            }
        }
        String route = Component.translatable(summary.bodyProfile().route().shortTranslationKey()).getString();
        String stage = Component.translatable(summary.bodyProfile().stage().translationKey()).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, text + "  ·  " + route + " " + stage, w),
                x, y, color, false);
    }

    /**
     * 负载行:{@code 结构 8→11/20}。
     *
     * <p>工坊原本整块搬来概览面板那份四条资源的全量负载表。那是<b>全局</b>信息,
     * 跟"选中的这件"无关,占三行还答不上真正的问题——装上它会不会超。
     * 换成只列这件改造声明占用的那一两项,并把安装后的值一起写出来。</p>
     */
    private static void drawLoadLine(GuiGraphics g, Font font, int x, int y, int w,
                                     TemplateSummary summary, boolean alreadyInstalled,
                                     @Nullable PlayerModificationData data) {
        Map<BodyResource, Integer> costs = summary.bodyProfile().resources();
        if (costs.isEmpty() || data == null) {
            return;
        }
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(
                data.getAllModifications(), BodyProfilePanelSupport.selectedHostProfile());
        int cursor = x;
        for (Map.Entry<BodyResource, Integer> e : costs.entrySet()) {
            BodyResource resource = e.getKey();
            int used = snapshot.used(resource);
            int cap = snapshot.capacity(resource);
            // 已装的话代价已经算在 used 里了,再加一遍就是重复计数。
            int after = alreadyInstalled ? used : used + e.getValue();
            String label = ClientTextUtil.trimToWidth(font,
                    Component.translatable(resource.translationKey()).getString(), 40);
            String value = alreadyInstalled
                    ? " " + used + "/" + cap
                    : " " + used + "→" + after + "/" + cap;
            int color = after > cap ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM;
            int segW = font.width(label) + font.width(value) + 8;
            if (cursor + segW > x + w) {
                break;
            }
            g.drawString(font, label, cursor, y, ArsenalScreenStyle.TEXT_FAINT, false);
            g.drawString(font, value, cursor + font.width(label), y, color, false);
            cursor += segW;
        }
    }

    /** 材料行:芯片 + 各项需求横排,每项按够不够单独上色。 */
    private static void drawCostLine(GuiGraphics g, Font font, int x, int y, int w,
                                     TemplateSummary summary, boolean creative,
                                     ToIntFunction<GraftTier> chipCount,
                                     ToIntFunction<ResourceLocation> itemCount) {
        GraftTier required = GraftTier.requiredFor(summary.bodyProfile().stage());
        int cursor = drawCostSegment(g, font, x, y, x + w,
                Component.translatable(required.translationKey()).getString(),
                chipCount.applyAsInt(required), summary.chipCost(), creative);
        for (TemplateRequirement requirement : summary.requirements()) {
            cursor = drawCostSegment(g, font, cursor, y, x + w,
                    itemName(requirement.itemId()),
                    itemCount.applyAsInt(requirement.itemId()), requirement.count(), creative);
        }
        if (!summary.hasRequiredMods()) {
            g.drawString(font, ClientTextUtil.trimToWidth(font,
                            Component.translatable("tooltip.arsenalgraft.requires_mods",
                                    summary.missingRequiredMods()).getString(), x + w - cursor),
                    cursor, y, ArsenalScreenStyle.DANGER, false);
        }
    }

    private static int drawCostSegment(GuiGraphics g, Font font, int x, int y, int right,
                                       String name, int have, int need, boolean creative) {
        String text = ClientTextUtil.trimToWidth(font, name, 52) + " " + have + "/" + need;
        int width = font.width(text) + 6;
        if (x + width > right) {
            return x;
        }
        g.drawString(font, text, x, y,
                creative || have >= need ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        return x + width;
    }

    /** 右上角状态角标:一眼看出这件是"已启用/已停用/可装/槽位满/缺料"。 */
    private record Status(Component label, int color) {
    }

    private static Status status(TemplateSummary summary, @Nullable InstalledModification installed,
                                 @Nullable PlayerModificationData data, boolean creative,
                                 ToIntFunction<GraftTier> chipCount,
                                 ToIntFunction<ResourceLocation> itemCount) {
        if (installed != null) {
            return installed.isActive()
                    ? new Status(Component.translatable("gui.arsenalgraft.status_active"),
                            ArsenalScreenStyle.OK)
                    : new Status(Component.translatable("gui.arsenalgraft.status_inactive"),
                            ArsenalScreenStyle.INACTIVE);
        }
        if (data != null && data.slotUsage(summary.slot()) >= data.effectiveSlotCapacity(summary.slot())) {
            return new Status(Component.translatable("gui.arsenalgraft.detail_slot_full"),
                    ArsenalScreenStyle.DANGER);
        }
        if (!creative && !affordable(summary, chipCount, itemCount)) {
            return new Status(Component.translatable("gui.arsenalgraft.detail_missing_material"),
                    ArsenalScreenStyle.DANGER);
        }
        return new Status(Component.translatable("gui.arsenalgraft.detail_installable"),
                ArsenalScreenStyle.OK);
    }

    private static boolean affordable(TemplateSummary summary,
                                      ToIntFunction<GraftTier> chipCount,
                                      ToIntFunction<ResourceLocation> itemCount) {
        if (chipCount.applyAsInt(GraftTier.requiredFor(summary.bodyProfile().stage())) < summary.chipCost()) {
            return false;
        }
        for (TemplateRequirement requirement : summary.requirements()) {
            if (itemCount.applyAsInt(requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return summary.hasRequiredMods();
    }

    /**
     * 悬停 tooltip:卡片放不下的"读物"。
     *
     * <p>效果描述、契约链、协同、路线目标都在这里。它们是<b>了解</b>用的,不是<b>决策</b>用的——
     * 玩家不会每选一件就把六个分区读一遍,但会在某件看不懂时想问一句"这到底干嘛的"。
     * tooltip 正好是这种按需信息的位置,而且不占版面。</p>
     */
    public static List<Component> tooltip(TemplateSummary summary) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(summary.name()).withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable("gui.arsenalgraft.slot_type",
                Component.translatable(summary.slot().getTranslationKey())).withStyle(ChatFormatting.GRAY));

        for (String line : summary.description()) {
            lines.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }

        ModificationBodyProfile profile = summary.bodyProfile();
        appendSignals(lines, "gui.arsenalgraft.chain_condition", profile.listens());
        appendSignals(lines, "gui.arsenalgraft.chain_result", profile.outputs());

        if (!summary.tags().isEmpty()) {
            List<SynergyRule> matched = SynergyResolver.resolve(new HashSet<>(summary.tags()));
            for (SynergyRule rule : matched) {
                lines.add(Component.translatable(rule.descriptionKey()).withStyle(ChatFormatting.DARK_AQUA));
            }
        }

        if (BodyRouteGuide.hasGoals(profile.route())) {
            lines.add(Component.translatable("gui.arsenalgraft.route_goal_line",
                            Component.translatable(profile.stage().translationKey()),
                            Component.translatable(BodyRouteGuide.goalKey(profile.route(), profile.stage())))
                    .withStyle(ChatFormatting.DARK_GRAY));
            lines.add(Component.translatable("gui.arsenalgraft.acquisition",
                            Component.translatable(BodyRouteGuide.acquisitionKey(profile.route(), profile.stage())))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    private static void appendSignals(List<Component> lines, String labelKey, List<BodySignal> signals) {
        if (signals.isEmpty()) {
            return;
        }
        MutableComponent line = Component.translatable(labelKey).append(" ");
        for (int i = 0; i < signals.size(); i++) {
            if (i > 0) {
                line.append(" · ");
            }
            line.append(Component.translatable(signals.get(i).translationKey()));
        }
        lines.add(line.withStyle(ChatFormatting.AQUA));
    }

    private static String itemName(ResourceLocation itemId) {
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            return itemId.getPath();
        }
        return BuiltInRegistries.ITEM.get(itemId).getDescription().getString();
    }
}
