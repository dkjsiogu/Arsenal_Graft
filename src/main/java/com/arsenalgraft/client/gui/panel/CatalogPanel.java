package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * CatalogPanel - 改造库：按身体路线与成长阶段浏览全部已注册模板。
 *
 * 数据来源是客户端缓存 {@link ClientModificationCatalog}（由服务端 SyncCatalogPacket 下发）。
 */
public class CatalogPanel extends ArsenalPanel {

    private static final int LEFT_W = 150;
    private static final int GAP = 6;
    private static final int ENTRY_H = 13;
    private static final ResourceLocation VOID_ASPECT_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_aspect");

    private final List<CatalogRouteLayout.Row> rows = new ArrayList<>();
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
        rows.addAll(CatalogRouteLayout.buildRows(ClientModificationCatalog.all()));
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
            CatalogRouteLayout.Row row = rows.get(i);
            if (row.summary() != null && VOID_ASPECT_ID.equals(row.summary().id())) {
                selectedId = VOID_ASPECT_ID;
                int routeStart = i;
                for (int j = i; j >= 0; j--) {
                    if (rows.get(j).route() != null) {
                        routeStart = j;
                        break;
                    }
                }
                scroll = Math.max(0, routeStart * ENTRY_H - 2);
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
        for (CatalogRouteLayout.Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < listY + listH) {
                if (row.route() != null) {
                    g.drawString(font, Component.translatable(row.route().translationKey()).getString().toUpperCase(),
                            listX + 4, ry + 3, ArsenalScreenStyle.ACCENT, false);
                } else if (row.stage() != null) {
                    g.drawString(font, Component.translatable(row.stage().translationKey()).getString().toUpperCase(),
                            listX + 10, ry + 3, ArsenalScreenStyle.ACCENT_DIM, false);
                } else {
                    TemplateSummary s = row.summary();
                    boolean isSel = s.id().equals(selectedId);
                    boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ENTRY_H;
                    int statusColor = s.requiresAxiomCore() ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_DIM;
                    ArsenalScreenStyle.drawListRow(g, listX + 1, ry, listW - 2, ENTRY_H - 1, isSel, hov, statusColor);
                    boolean hasIcon = com.arsenalgraft.client.gui.ModificationIcons.draw(
                            g, s.id(), listX + 2, ry + (ENTRY_H - 12) / 2, 12);
                    int textX = hasIcon ? listX + 16 : listX + 6;
                    g.drawString(font, ClientTextUtil.trimToWidth(font, s.name(), listW - (textX - listX) - 6),
                            textX, ry + 2, ArsenalScreenStyle.TEXT, false);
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
        boolean hasAcquisition = BodyRouteGuide.hasGoals(s.bodyProfile().route());
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        boolean modsOk = s.hasRequiredMods();
        boolean itemRequirementsOk = creative || hasItemRequirements(s);
        int materialLines = 2 + s.requirements().size() + (modsOk ? 0 : 1);
        int materialY = y + h - ArsenalScreenStyle.BUTTON_H - 14 - materialLines * 10;
        int acquisitionY = hasAcquisition ? materialY - 10 : -1;
        int contentMaxY = (hasAcquisition ? acquisitionY : materialY) - 4;
        ly = renderRouteGoals(g, dx, ly, dw, s.bodyProfile().route()) + 2;
        boolean canDrawMore = true;
        for (String line : s.description()) {
            for (var fLine : font.split(Component.literal(line), dw)) {
                if (ly + 10 > contentMaxY) {
                    canDrawMore = false;
                    break;
                }
                g.drawString(font, fLine, dx, ly, ArsenalScreenStyle.TEXT_DIM, false);
                ly += 10;
            }
            if (!canDrawMore) {
                break;
            }
        }
        renderCompactBodyProfile(g, dx, ly + 2, dw, s, contentMaxY);

        // 材料需求
        int grafts = cachedCount(ArsenalGraft.GRAFT.get());
        boolean requirementsOk = modsOk && itemRequirementsOk;

        int costY = materialY;
        if (hasAcquisition) {
            Component acquisition = Component.translatable("gui.arsenalgraft.acquisition",
                    Component.translatable(BodyRouteGuide.acquisitionKey(
                            s.bodyProfile().route(), s.bodyProfile().stage())));
            g.drawString(font, ClientTextUtil.trimToWidth(font, acquisition.getString(), dw),
                    dx, acquisitionY, ArsenalScreenStyle.TEXT_DIM, false);
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.materials"), dx, costY, ArsenalScreenStyle.ACCENT, false);
        costY += 10;
        boolean chipOk = creative || grafts >= s.chipCost();
        g.drawString(font, materialLine("item.arsenalgraft.graft", s.chipCost(), grafts),
                dx + 4, costY, chipOk ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        for (TemplateRequirement requirement : s.requirements()) {
            int have = count(requirement.itemId());
            boolean ok = creative || have >= requirement.count();
            costY += 10;
            g.drawString(font, materialLine(requirement.itemId(), requirement.count(), have),
                    dx + 4, costY, ok ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        }
        if (!requirementsOk) {
            costY += 10;
            g.drawString(font, Component.translatable("tooltip.arsenalgraft.requires_mods", s.missingRequiredMods()),
                    dx + 4, costY, ArsenalScreenStyle.DANGER, false);
        }

        installBtn.visible = true;
        installBtn.active = requirementsOk && (creative || chipOk);
    }

    private int renderCompactBodyProfile(GuiGraphics g, int dx, int y, int dw, TemplateSummary summary, int maxY) {
        var profile = summary.bodyProfile();
        if (y + 10 > maxY) {
            return y;
        }
        Component identity = Component.translatable("gui.arsenalgraft.body_summary",
                Component.translatable(profile.route().translationKey()),
                Component.translatable(profile.stage().translationKey()),
                Component.translatable(profile.role().translationKey()));
        g.drawString(font, ClientTextUtil.trimToWidth(font, identity.getString(), dw),
                dx, y, ArsenalScreenStyle.ACCENT, false);
        int ly = y + 10;
        if (ly + 10 > maxY) {
            return ly;
        }
        if (!profile.resources().isEmpty()) {
            String resources = profile.resources().entrySet().stream()
                    .map(entry -> Component.translatable(entry.getKey().translationKey()).getString()
                            + " " + entry.getValue())
                    .collect(java.util.stream.Collectors.joining("  "));
            g.drawString(font, ClientTextUtil.trimToWidth(font, resources, dw),
                    dx, ly, ArsenalScreenStyle.TEXT_DIM, false);
            ly += 10;
        }
        if (ly + 10 > maxY) {
            return ly;
        }
        Component signals = Component.translatable("gui.arsenalgraft.signal_contract",
                profile.listens().size(), profile.outputs().size());
        g.drawString(font, signals, dx, ly, ArsenalScreenStyle.TEXT_DIM, false);
        ly += 10;
        return ly;
    }

    private int renderRouteGoals(GuiGraphics g, int dx, int y, int dw, BodyRoute route) {
        if (!BodyRouteGuide.hasGoals(route)) {
            return y;
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.route_goals"),
                dx, y, ArsenalScreenStyle.ACCENT, false);
        int ly = y + 10;
        for (BodyStage stage : BodyRouteGuide.GOAL_STAGES) {
            Component line = Component.translatable("gui.arsenalgraft.route_goal_line",
                    Component.translatable(stage.translationKey()),
                    Component.translatable(BodyRouteGuide.goalKey(route, stage)));
            g.drawString(font, ClientTextUtil.trimToWidth(font, line.getString(), dw),
                    dx + 4, ly, ArsenalScreenStyle.TEXT_DIM, false);
            ly += 10;
        }
        return ly;
    }

    private String materialLine(String itemKey, int need, int have) {
        return Component.translatable(itemKey).getString() + "  " + have + " / " + need;
    }

    private String materialLine(ResourceLocation itemId, int need, int have) {
        return itemName(itemId) + "  " + have + " / " + need;
    }

    private String itemName(ResourceLocation itemId) {
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            return itemId.toString();
        }
        return BuiltInRegistries.ITEM.get(itemId).getDescription().getString();
    }

    private boolean hasItemRequirements(TemplateSummary summary) {
        for (TemplateRequirement requirement : summary.requirements()) {
            if (count(requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return true;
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

    private int count(ResourceLocation itemId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        int c = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(inv.getItem(i).getItem()))) {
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
                CatalogRouteLayout.Row row = rows.get(idx);
                if (row.summary() != null) {
                    selectedId = row.summary().id();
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

}
