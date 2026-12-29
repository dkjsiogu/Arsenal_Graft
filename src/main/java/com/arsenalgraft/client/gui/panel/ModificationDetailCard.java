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
import java.util.function.ToLongFunction;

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
                              ToLongFunction<GraftTier> chipCount,
                              ToLongFunction<ResourceLocation> itemCount) {
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        if (summary == null) {
            ArsenalScreenStyle.drawEmptyState(g, font, x, y, w, h,
                    Component.translatable("gui.arsenalgraft.select_to_install").getString(),
                    Component.translatable("gui.arsenalgraft.select_to_install_hint").getString());
            return;
        }

        int cx = x + PAD;
        int cy = y + PAD;
        int innerW = w - PAD * 2;

        ModificationIcons.draw(g, summary.id(), cx, cy, ModificationIcons.SIZE);
        Status status = status(summary, installed, data, creative, chipCount, itemCount);
        int statusTextW = font.width(status.label());
        int pillW = statusTextW + 8;
        int pillX = x + w - PAD - pillW;
        int pillBg = status.color() == ArsenalScreenStyle.OK ? 0xFF102720
                : status.color() == ArsenalScreenStyle.DANGER ? 0xFF281515
                : status.color() == ArsenalScreenStyle.ACCENT ? 0xFF12262E
                                                              : 0xFF171E22;
        g.fill(pillX, cy + 2, pillX + pillW, cy + 14, pillBg);
        ArsenalScreenStyle.border1px(g, pillX, cy + 2, pillW, 12,
                (status.color() & 0x00FFFFFF) | 0x88000000);
        g.drawString(font, status.label(), pillX + 4, cy + 4, status.color(), false);

        int nameX = cx + ICON_ROW_H + 4;
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(),
                        Math.max(8, pillX - 6 - nameX)),
                nameX, cy + 4, ArsenalScreenStyle.TEXT, true);
        cy += ICON_ROW_H + 2;

        var description = font.split(Component.literal(String.join(" ", summary.description())), innerW);
        int descLineH = 9;
        for (int i = 0; i < Math.min(2, description.size()); i++) {
            g.drawString(font, description.get(i), cx, cy + i * descLineH, ArsenalScreenStyle.TEXT_DIM, false);
        }
        cy += descLineH * 2 + 2;

        int slotEnd = drawSlotLine(g, font, cx, cy, innerW, summary, data);
        drawLoadLine(g, font, slotEnd + 6, cy, Math.max(0, cx + innerW - (slotEnd + 6)),
                summary, installed != null, data);
        cy += LINE_H + 1;

        drawCostLine(g, font, cx, cy, innerW, summary, creative, chipCount, itemCount);
    }

    private static int drawSlotLine(GuiGraphics g, Font font, int x, int y, int w,
                                    TemplateSummary summary, @Nullable PlayerModificationData data) {
        String slotName = Component.translatable(summary.slot().getTranslationKey()).getString();
        String text = slotName;
        int color = ArsenalScreenStyle.ACCENT;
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
        String full = ClientTextUtil.trimToWidth(font, text + " · " + route + " " + stage, Math.min(w, 152));
        g.drawString(font, full, x, y, color, false);
        return x + font.width(full);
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

    /** 材料行:芯片 + 各项需求横排；一行放不下时换到第二行，不再把名字裁成省略号。 */
    private static void drawCostLine(GuiGraphics g, Font font, int x, int y, int w,
                                     TemplateSummary summary, boolean creative,
                                     ToLongFunction<GraftTier> chipCount,
                                     ToLongFunction<ResourceLocation> itemCount) {
        GraftTier required = GraftTier.requiredFor(summary.id(), summary.bodyProfile().stage(), 1);
        List<CostSegment> segments = new ArrayList<>();
        segments.add(new CostSegment(
                Component.translatable(required.translationKey()).getString(),
                chipCount.applyAsLong(required), summary.chipCost(), creative));
        for (TemplateRequirement requirement : summary.requirements()) {
            segments.add(new CostSegment(itemName(requirement.itemId()),
                    itemCount.applyAsLong(requirement.itemId()), requirement.count(), creative));
        }

        int right = x + w;
        int cursor = x;
        int line = 0;
        for (CostSegment segment : segments) {
            String text = ClientTextUtil.trimToWidth(font, segment.name(), 72)
                    + " " + segment.have() + "/" + segment.need();
            int width = font.width(text) + 6;
            if (cursor + width > right && line == 0) {
                line = 1;
                cursor = x;
            }
            if (cursor + width > right) {
                break;
            }
            g.drawString(font, text, cursor, y + line * LINE_H,
                    segment.creative() || segment.have() >= segment.need()
                            ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
            cursor += width;
        }
        if (!summary.hasRequiredMods()) {
            g.drawString(font, ClientTextUtil.trimToWidth(font,
                            Component.translatable("tooltip.arsenalgraft.requires_mods",
                                    summary.missingRequiredMods()).getString(), w),
                    x, y + LINE_H, ArsenalScreenStyle.DANGER, false);
        }
    }

    private record CostSegment(String name, long have, long need, boolean creative) {
    }

    /** 右上角状态角标:一眼看出这件是"已启用/已停用/可装/槽位满/缺料"。 */
    private record Status(Component label, int color) {
    }

    private static Status status(TemplateSummary summary, @Nullable InstalledModification installed,
                                 @Nullable PlayerModificationData data, boolean creative,
                                 ToLongFunction<GraftTier> chipCount,
                                 ToLongFunction<ResourceLocation> itemCount) {
        if (installed != null) {
            if (data != null && data.getModification(installed.getSlotId()) == null) {
                return new Status(Component.translatable("gui.arsenalgraft.detail_stored_level", installed.getLevel()), ArsenalScreenStyle.ACCENT);
            }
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
                                      ToLongFunction<GraftTier> chipCount,
                                      ToLongFunction<ResourceLocation> itemCount) {
        if (chipCount.applyAsLong(GraftTier.requiredFor(summary.id(), summary.bodyProfile().stage(), 1)) < summary.chipCost()) {
            return false;
        }
        for (TemplateRequirement requirement : summary.requirements()) {
            if (itemCount.applyAsLong(requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return summary.hasRequiredMods();
    }

    /**
     * 悬停 tooltip:精简决策板,只回答"这件是干嘛的、装在哪、什么路线"。
     *
     * <p>长描述/获得来源/协同等"读物"挪到详情卡或未来手册,不放 tooltip——
     * tooltip 一长就会横跨面板、遮住界面,这是上轮实机反馈的核心问题。</p>
     */
    public static List<Component> tooltip(TemplateSummary summary) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(summary.name()).withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable("gui.arsenalgraft.slot_type",
                Component.translatable(summary.slot().getTranslationKey())).withStyle(ChatFormatting.GRAY));

        // 只取第一条描述,并截断到 34 字(足以说清但不会霸屏)。
        String desc = summary.description().isEmpty() ? "" : summary.description().get(0);
        if (desc.length() > 34) {
            desc = desc.substring(0, 34) + "…";
        }
        if (!desc.isEmpty()) {
            lines.add(Component.literal(desc).withStyle(ChatFormatting.GRAY));
        }

        ModificationBodyProfile profile = summary.bodyProfile();
        appendSignals(lines, "gui.arsenalgraft.chain_condition", profile.listens());
        appendSignals(lines, "gui.arsenalgraft.chain_result", profile.outputs());
        appendReflexArcGrants(lines, summary.id());

        String route = Component.translatable(profile.route().shortTranslationKey()).getString();
        String stage = Component.translatable(profile.stage().translationKey()).getString();
        lines.add(Component.literal(route + " · " + stage).withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static void appendReflexArcGrants(List<Component> lines, ResourceLocation templateId) {
        var template = com.arsenalgraft.api.ModificationRegistry.getTemplate(templateId);
        if (template == null) return;
        var grants = com.arsenalgraft.magic.ProtocolGrantResolver.resolveTemplates(List.of(template));
        List<Component> tokens = new ArrayList<>();
        // 优先展示最具辨识度的动作动词与协同耦合，再补非自身投射方式，避免动词被截断
        for (var v : grants.verbs()) tokens.add(Component.translatable(v.translationKey()));
        for (var c : grants.couplings()) tokens.add(Component.literal("+").append(Component.translatable(c.translationKey())));
        for (var d : grants.deliveries()) {
            if (d != com.arsenalgraft.magic.ProtocolGrammar.Delivery.SELF) {
                tokens.add(Component.translatable(d.translationKey()));
            }
        }
        if (tokens.isEmpty()) return;
        MutableComponent line = Component.translatable("gui.arsenalgraft.tooltip.reflex_grants").append(" ");
        int limit = Math.min(5, tokens.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) line.append(" · ");
            line.append(tokens.get(i));
        }
        lines.add(line.withStyle(ChatFormatting.GOLD));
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
        var group = com.arsenalgraft.api.MaterialSubstitutes.groupName(itemId);
        if (group != null) {
            return group.getString();
        }
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            return itemId.getPath();
        }
        return BuiltInRegistries.ITEM.get(itemId).getDescription().getString();
    }
}
