package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * CatalogPanel - 改造库：按槽位分组浏览全部已注册模板，查看材料需求并安装。
 *
 * 数据来源是客户端缓存 {@link ClientModificationCatalog}（由服务端 SyncCatalogPacket 下发）。
 */
public class CatalogPanel extends ArsenalPanel {

    private static final int LEFT_W = 150;
    private static final int GAP = 6;
    private static final int ENTRY_H = 13;
    private static final ResourceLocation VOID_ASPECT_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_aspect");

    private enum AspectGroup {
        MECHANICAL("gui.arsenalgraft.aspect_mechanical"),
        MAGIC("gui.arsenalgraft.aspect_magic"),
        GENERAL("gui.arsenalgraft.aspect_general");

        final String key;

        AspectGroup(String key) {
            this.key = key;
        }
    }

    private record Row(AspectGroup aspect, SlotType slot, TemplateSummary summary) {}

    private final List<Row> rows = new ArrayList<>();
    private ResourceLocation selectedId = null;
    private int scroll = 0;
    private int maxScroll = 0;
    private long catalogRevision = Long.MIN_VALUE;
    private int cachedListHeight = -1;
    private long materialCountTick = Long.MIN_VALUE;
    private int cachedGrafts = 0;

    private Button installBtn;

    public CatalogPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        installBtn = screen.addWidget(ArsenalButton.of(rightX, y + h - ArsenalScreenStyle.BUTTON_H, rightW,
                ArsenalScreenStyle.BUTTON_H, Component.translatable("gui.arsenalgraft.install"),
                b -> installSelected(), ArsenalScreenStyle.OK));
        installBtn.visible = false;
    }

    private void rebuildRows() {
        long revision = ClientModificationCatalog.revision();
        if (revision == catalogRevision && cachedListHeight == h) {
            return;
        }
        rows.clear();
        for (AspectGroup aspect : AspectGroup.values()) {
            boolean wroteAspect = false;
            for (SlotType slot : SlotType.values()) {
                List<TemplateSummary> inSlot = byAspectAndSlot(aspect, slot);
                if (!inSlot.isEmpty()) {
                    if (!wroteAspect) {
                        rows.add(new Row(aspect, null, null));
                        wroteAspect = true;
                    }
                    rows.add(new Row(null, slot, null));
                    for (TemplateSummary s : inSlot) {
                        rows.add(new Row(null, null, s));
                    }
                }
            }
        }
        int listH = h;
        maxScroll = Math.max(0, rows.size() * ENTRY_H - listH);
        if (selectedId == null) {
            selectDefaultVoidAspect(listH);
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        catalogRevision = revision;
        cachedListHeight = h;
    }

    private void selectDefaultVoidAspect(int listH) {
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.summary != null && VOID_ASPECT_ID.equals(row.summary.id())) {
                selectedId = VOID_ASPECT_ID;
                scroll = Math.max(0, i * ENTRY_H - listH / 2);
                return;
            }
        }
    }

    private TemplateSummary selected() {
        if (selectedId == null) return null;
        return ClientModificationCatalog.get(selectedId);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        rebuildRows();
        renderList(g, mouseX, mouseY);

        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        renderDetail(g, rightX, y, rightW);
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY) {
        int listX = x, listY = y, listW = LEFT_W, listH = h;
        ArsenalScreenStyle.drawInset(g, listX, listY, listW, listH);

        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.catalog_empty"),
                    listX + listW / 2, listY + listH / 2 - 4, ArsenalScreenStyle.TEXT_FAINT);
            return;
        }

        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int ry = listY + 2 - scroll;
        for (Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < listY + listH) {
                if (row.aspect != null) {
                    g.drawString(font, Component.translatable(row.aspect.key).getString().toUpperCase(),
                            listX + 4, ry + 3, ArsenalScreenStyle.ACCENT, false);
                } else if (row.slot != null) {
                    g.drawString(font, Component.translatable(row.slot.getTranslationKey()).getString().toUpperCase(),
                            listX + 4, ry + 3, ArsenalScreenStyle.ACCENT_DIM, false);
                } else {
                    TemplateSummary s = row.summary;
                    boolean isSel = s.id().equals(selectedId);
                    boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ENTRY_H;
                    int statusColor = s.requiresAxiomCore() ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_DIM;
                    ArsenalScreenStyle.drawListRow(g, listX + 1, ry, listW - 2, ENTRY_H - 1, isSel, hov, statusColor);
                    g.drawString(font, ClientTextUtil.trimToWidth(font, s.name(), listW - 16), listX + 7, ry + 2, ArsenalScreenStyle.TEXT, false);
                }
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(listX + listW - 3, barY, listX + listW - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    private void renderDetail(GuiGraphics g, int dx, int dy, int dw) {
        TemplateSummary s = selected();
        if (s == null) {
            installBtn.visible = false;
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_to_install"),
                    dx, dy, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }

        g.drawString(font, ClientTextUtil.trimToWidth(font, s.name(), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(s.slot().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);

        int ly = dy + 24;
        for (String line : s.description()) {
            for (var fLine : font.split(Component.literal(line), dw)) {
                g.drawString(font, fLine, dx, ly, ArsenalScreenStyle.TEXT_DIM, false);
                ly += 10;
            }
        }

        // 组件
        ly += 2;
        g.drawString(font, Component.translatable("gui.arsenalgraft.components"), dx, ly, ArsenalScreenStyle.ACCENT, false);
        ly += 10;
        for (String type : s.componentTypes()) {
            g.drawString(font, "· " + type, dx + 4, ly, ArsenalScreenStyle.TEXT_DIM, false);
            ly += 10;
        }

        // 材料需求
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        int grafts = cachedCount(ArsenalGraft.GRAFT.get());
        boolean requirementsOk = s.hasRequiredMods();

        int costY = y + h - ArsenalScreenStyle.BUTTON_H - 24;
        g.drawString(font, Component.translatable("gui.arsenalgraft.materials"), dx, costY, ArsenalScreenStyle.ACCENT, false);
        costY += 10;
        boolean chipOk = creative || grafts >= s.chipCost();
        g.drawString(font, materialLine("item.arsenalgraft.graft", s.chipCost(), grafts),
                dx + 4, costY, chipOk ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        if (!requirementsOk) {
            costY += 10;
            g.drawString(font, Component.translatable("tooltip.arsenalgraft.requires_mods", s.missingRequiredMods()),
                    dx + 4, costY, ArsenalScreenStyle.DANGER, false);
        }

        installBtn.visible = true;
        installBtn.active = requirementsOk && (creative || chipOk);
    }

    private String materialLine(String itemKey, int need, int have) {
        return Component.translatable(itemKey).getString() + "  " + have + " / " + need;
    }

    private int count(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        int c = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(item)) {
                c += inv.getItem(i).getCount();
            }
        }
        return c;
    }

    private int cachedCount(Item item) {
        Minecraft mc = Minecraft.getInstance();
        long tick = mc.level != null ? mc.level.getGameTime() : 0;
        if (tick == materialCountTick) {
            return cachedGrafts;
        }
        cachedGrafts = count(item);
        materialCountTick = tick;
        return cachedGrafts;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int listX = x, listY = y, listW = LEFT_W, listH = h;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            int idx = (int) ((mouseY - listY - 2 + scroll) / ENTRY_H);
            if (idx >= 0 && idx < rows.size()) {
                Row row = rows.get(idx);
                if (row.summary != null) {
                    selectedId = row.summary.id();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listX = x, listY = y, listW = LEFT_W, listH = h;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (scrollY * 12)));
            return true;
        }
        return false;
    }

    private void installSelected() {
        TemplateSummary s = selected();
        if (s != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.install(s.id()));
        }
    }

    private List<TemplateSummary> byAspectAndSlot(AspectGroup aspect, SlotType slot) {
        List<TemplateSummary> result = new ArrayList<>();
        for (TemplateSummary summary : ClientModificationCatalog.bySlot(slot)) {
            if (aspectOf(summary) == aspect) {
                result.add(summary);
            }
        }
        return result;
    }

    private AspectGroup aspectOf(TemplateSummary summary) {
        boolean mechanical = false;
        boolean magic = false;
        for (String type : summary.componentTypes()) {
            if ("heterograft".equals(type) || "auto_attack".equals(type)) {
                mechanical = true;
            }
            if ("hex_core".equals(type) || "void_aspect".equals(type) || "spell_targeting".equals(type)) {
                magic = true;
            }
        }
        if (magic && !mechanical) {
            return AspectGroup.MAGIC;
        }
        if (mechanical) {
            return AspectGroup.MECHANICAL;
        }
        return AspectGroup.GENERAL;
    }
}
