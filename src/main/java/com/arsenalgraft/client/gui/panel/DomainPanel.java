package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.CastVoidAspectSpellPacket;
import com.arsenalgraft.network.ChangeVoidAspectSpellPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DomainPanel extends ArsenalPanel {

    public enum Domain {
        MECHANICAL("gui.arsenalgraft.domain_mechanical"),
        MAGIC("gui.arsenalgraft.domain_magic");

        final String titleKey;

        Domain(String titleKey) {
            this.titleKey = titleKey;
        }
    }

    private static final int LEFT_W = 152;
    private static final int GAP = 6;
    private static final int ENTRY_H = 13;

    private final Domain domain;
    private final List<Row> rows = new ArrayList<>();
    private String selectedInstalledId;
    private net.minecraft.resources.ResourceLocation selectedTemplateId;
    private int scroll;
    private int maxScroll;
    private long signature = Long.MIN_VALUE;
    private int cachedHeight = -1;
    private long materialCountTick = Long.MIN_VALUE;
    private int cachedGrafts;

    private Button primaryBtn;
    private Button toggleBtn;
    private Button uninstallBtn;
    private Button castBtn;
    private Button prevSpellBtn;
    private Button nextSpellBtn;
    private Button nextBookBtn;
    private boolean hasVoidAspectBook;
    private int voidAspectBookCount;
    private int voidAspectSpellCount;

    private record Row(boolean installed, @Nullable InstalledModification mod, @Nullable TemplateSummary summary) {}

    /** Template id for a row's icon, whether it is an installed modification or a catalog entry. */
    private static net.minecraft.resources.ResourceLocation rowTemplateId(Row row) {
        if (row.installed() && row.mod() != null) {
            return row.mod().getTemplateId();
        }
        return row.summary() != null ? row.summary().id() : null;
    }

    public DomainPanel(ArsenalTerminalScreen screen, Domain domain) {
        super(screen);
        this.domain = domain;
    }

    @Override
    public void init() {
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        int btnY = y + h - ArsenalScreenStyle.BUTTON_H;
        int third = (rightW - 8) / 3;

        int actionAccent = domain == Domain.MAGIC ? ArsenalScreenStyle.MAGIC_GOLD : ArsenalScreenStyle.OK;
        int dangerAccent = domain == Domain.MAGIC ? ArsenalScreenStyle.MAGIC_LINE_SOFT : ArsenalScreenStyle.DANGER;
        primaryBtn = screen.addWidget(ArsenalButton.of(rightX, btnY, third, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.install"), b -> primaryAction(), actionAccent));
        toggleBtn = screen.addWidget(ArsenalButton.of(rightX + third + 4, btnY, third, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.activate"), b -> toggleSelected()));
        uninstallBtn = screen.addWidget(ArsenalButton.of(rightX + (third + 4) * 2, btnY, third, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.uninstall"), b -> uninstallSelected(), dangerAccent));

        int magicY = y + h - ArsenalScreenStyle.BUTTON_H * 2 - 6;
        int magicW = (rightW - 12) / 4;
        castBtn = screen.addWidget(ArsenalButton.of(rightX, magicY, magicW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.cast"),
                b -> PacketDistributor.sendToServer(new CastVoidAspectSpellPacket()), ArsenalScreenStyle.MAGIC_ACCENT));
        prevSpellBtn = screen.addWidget(ArsenalButton.of(rightX + magicW + 4, magicY, magicW,
                ArsenalScreenStyle.BUTTON_H, Component.literal("<"),
                b -> PacketDistributor.sendToServer(new ChangeVoidAspectSpellPacket(-1, false))));
        nextSpellBtn = screen.addWidget(ArsenalButton.of(rightX + (magicW + 4) * 2, magicY, magicW,
                ArsenalScreenStyle.BUTTON_H, Component.literal(">"),
                b -> PacketDistributor.sendToServer(new ChangeVoidAspectSpellPacket(1, false))));
        nextBookBtn = screen.addWidget(ArsenalButton.of(rightX + (magicW + 4) * 3, magicY, magicW,
                ArsenalScreenStyle.BUTTON_H, Component.translatable("gui.arsenalgraft.next_book"),
                b -> PacketDistributor.sendToServer(new ChangeVoidAspectSpellPacket(1, true))));
        updateButtons(null);
    }

    private void refresh() {
        Minecraft mc = Minecraft.getInstance();
        List<InstalledModification> installed = new ArrayList<>();
        if (mc.player != null) {
            PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            for (InstalledModification mod : data.getAllModifications()) {
                if (belongsToDomain(mod)) {
                    installed.add(mod);
                }
            }
        }
        List<TemplateSummary> templates = new ArrayList<>();
        for (TemplateSummary summary : ClientModificationCatalog.all()) {
            if (belongsToDomain(summary)) {
                templates.add(summary);
            }
        }

        long nextSignature = signature(installed, templates);
        if (nextSignature == signature && cachedHeight == h) {
            return;
        }
        rows.clear();
        for (InstalledModification mod : installed) {
            rows.add(new Row(true, mod, null));
        }
        for (TemplateSummary summary : templates) {
            rows.add(new Row(false, null, summary));
        }
        if (selectedInstalledId != null && selectedInstalled() == null) {
            selectedInstalledId = null;
        }
        if (selectedTemplateId != null && selectedTemplate() == null) {
            selectedTemplateId = null;
        }
        maxScroll = Math.max(0, rows.size() * ENTRY_H - h);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        signature = nextSignature;
        cachedHeight = h;
    }

    private long signature(List<InstalledModification> installed, List<TemplateSummary> templates) {
        long result = domain.ordinal();
        result = 31 * result + ClientModificationCatalog.revision();
        result = 31 * result + installed.size();
        for (InstalledModification mod : installed) {
            result = 31 * result + mod.getSlotId().hashCode();
            result = 31 * result + mod.getTemplateId().hashCode();
            result = 31 * result + (mod.isActive() ? 1 : 0);
        }
        result = 31 * result + templates.size();
        return result;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();
        if (domain == Domain.MAGIC) {
            renderMagicList(g, mouseX, mouseY);
            renderMagicDetail(g, x + LEFT_W + GAP, y, w - LEFT_W - GAP);
        } else {
            renderList(g, mouseX, mouseY);
            renderDetail(g, x + LEFT_W + GAP, y, w - LEFT_W - GAP);
        }
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY) {
        ArsenalScreenStyle.drawInset(g, x, y, LEFT_W, h);
        g.drawString(font, Component.translatable(domain.titleKey), x + 5, y + 4, ArsenalScreenStyle.ACCENT, false);
        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.domain_empty"),
                    x + LEFT_W / 2, y + h / 2 - 4, ArsenalScreenStyle.TEXT_FAINT);
            return;
        }

        int listY = domain == Domain.MAGIC ? y + 21 : y + 18;
        int listH = h - 20;
        g.enableScissor(x + 1, listY, x + LEFT_W - 1, y + h - 1);
        int ry = listY + 2 - scroll;
        for (Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < y + h) {
                boolean selected = isSelected(row);
                boolean hovered = mouseX >= x && mouseX < x + LEFT_W && mouseY >= ry && mouseY < ry + ENTRY_H;
                int statusColor = row.installed()
                        ? row.mod().isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE
                        : ArsenalScreenStyle.ACCENT_DIM;
                ArsenalScreenStyle.drawListRow(g, x + 1, ry, LEFT_W - 2, ENTRY_H - 1, selected, hovered, statusColor);
                String label = row.installed() ? displayName(row.mod()) : row.summary().name();
                boolean hasIcon = com.arsenalgraft.client.gui.ModificationIcons.draw(
                        g, rowTemplateId(row), x + 2, ry + (ENTRY_H - 12) / 2, 12);
                int textX = hasIcon ? x + 16 : x + 7;
                String prefix = hasIcon ? "" : row.installed() ? "* " : "+ ";
                g.drawString(font, prefix + ClientTextUtil.trimToWidth(font, label, LEFT_W - (textX - x) - 6),
                        textX, ry + 2, ArsenalScreenStyle.TEXT, false);
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(x + LEFT_W - 3, barY, x + LEFT_W - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    private void renderMagicList(GuiGraphics g, int mouseX, int mouseY) {
        ArsenalScreenStyle.drawMagicInset(g, x, y, LEFT_W, h);
        g.drawString(font, Component.translatable(domain.titleKey), x + 7, y + 5,
                ArsenalScreenStyle.MAGIC_ACCENT, false);
        g.fill(x + 7, y + 16, x + LEFT_W - 8, y + 17, ArsenalScreenStyle.MAGIC_LINE);
        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.domain_empty"),
                    x + LEFT_W / 2, y + h / 2 - 4, ArsenalScreenStyle.TEXT_FAINT);
            return;
        }

        int listY = y + 21;
        int listH = h - 24;
        g.enableScissor(x + 1, listY, x + LEFT_W - 1, y + h - 1);
        int ry = listY + 2 - scroll;
        for (Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < y + h) {
                boolean selected = isSelected(row);
                boolean hovered = mouseX >= x && mouseX < x + LEFT_W && mouseY >= ry && mouseY < ry + ENTRY_H;
                int statusColor = row.installed()
                        ? row.mod().isActive() ? ArsenalScreenStyle.MAGIC_RUNE : ArsenalScreenStyle.INACTIVE
                        : ArsenalScreenStyle.MAGIC_GOLD;
                ArsenalScreenStyle.drawMagicListRow(g, x + 1, ry, LEFT_W - 2, ENTRY_H - 1,
                        selected, hovered, statusColor);
                String label = row.installed() ? displayName(row.mod()) : row.summary().name();
                boolean hasIcon = com.arsenalgraft.client.gui.ModificationIcons.draw(
                        g, rowTemplateId(row), x + 2, ry + (ENTRY_H - 12) / 2, 12);
                int textX = hasIcon ? x + 16 : x + 8;
                String prefix = hasIcon ? "" : row.installed() ? "◆ " : "＋ ";
                g.drawString(font, prefix + ClientTextUtil.trimToWidth(font, label, LEFT_W - (textX - x) - 6),
                        textX, ry + 2, ArsenalScreenStyle.MAGIC_TEXT, false);
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(x + LEFT_W - 3, barY, x + LEFT_W - 1, barY + barH, ArsenalScreenStyle.MAGIC_ACCENT);
        }
    }

    private void renderDetail(GuiGraphics g, int dx, int dy, int dw) {
        ArsenalScreenStyle.drawInset(g, dx, dy, dw, h - ArsenalScreenStyle.BUTTON_H - 4);
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        BodyHostProfile host = BodyProfilePanelSupport.selectedHostProfile();
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(allInstalledModifications(), host);
        int loadBottom = BodyProfilePanelSupport.renderLoad(g, font, dx + 6, dy + 6, dw - 12, snapshot, host);
        ArsenalScreenStyle.drawSeparator(g, dx + 6, loadBottom + 2, dw - 12);

        int detailY = loadBottom + 10;
        if (installed != null) {
            renderInstalledDetail(g, installed, dx + 6, detailY, dw - 12);
        } else if (template != null) {
            renderTemplateDetail(g, template, dx + 6, detailY, dw - 12);
        } else {
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_modification"),
                    dx + 6, detailY, ArsenalScreenStyle.TEXT_FAINT, false);
        }
        updateButtons(installed);
    }

    private void renderMagicDetail(GuiGraphics g, int dx, int dy, int dw) {
        int detailH = h - ArsenalScreenStyle.BUTTON_H * 2 - 10;
        ArsenalScreenStyle.drawMagicInset(g, dx, dy, dw, detailH);
        renderVoidAspectStatus(g, dx + 8, dy + 8, dw - 16);
        BodyHostProfile host = BodyProfilePanelSupport.selectedHostProfile();
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(allInstalledModifications(), host);
        int loadBottom = BodyProfilePanelSupport.renderLoad(g, font, dx + 8, dy + 70, dw - 16, snapshot, host,
                ArsenalScreenStyle.MAGIC_ACCENT);

        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        int detailY = loadBottom + 4;
        g.fill(dx + 8, detailY - 6, dx + dw - 8, detailY - 5, ArsenalScreenStyle.MAGIC_LINE);
        int detailBottom = dy + detailH - 2;
        if (detailY < detailBottom) {
            g.enableScissor(dx + 8, detailY, dx + dw - 8, detailBottom);
            if (installed != null) {
                renderMagicInstalledDetail(g, installed, dx + 8, detailY, dw - 16);
            } else if (template != null) {
                renderMagicTemplateDetail(g, template, dx + 8, detailY, dw - 16);
            } else {
                g.drawString(font, Component.translatable("gui.arsenalgraft.select_magic_modification"),
                        dx + 8, detailY, ArsenalScreenStyle.TEXT_FAINT, false);
            }
            g.disableScissor();
        }
        updateButtons(installed);
    }

    private void renderVoidAspectStatus(GuiGraphics g, int dx, int dy, int dw) {
        boolean magic = domain == Domain.MAGIC;
        g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_status"),
                dx, dy, magic ? ArsenalScreenStyle.MAGIC_ACCENT : ArsenalScreenStyle.ACCENT, false);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            hasVoidAspectBook = false;
            voidAspectBookCount = 0;
            voidAspectSpellCount = 0;
            return;
        }
        var instance = VoidAspectAccess.findFirst(mc.player).orElse(null);
        if (instance == null) {
            hasVoidAspectBook = false;
            voidAspectBookCount = 0;
            voidAspectSpellCount = 0;
            g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_missing"),
                    dx, dy + 12, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        var books = VoidAspectAccess.availableBookSlots(instance.inventory());
        int selectedSlot = VoidAspectAccess.selectedBookSlot(instance);
        var book = VoidAspectAccess.selectedBook(instance);
        var spells = SpellBridge.getActiveSpells(book);
        int spellIndex = selectedSlot < 0 ? 0 : instance.aspect().getSpellIndexForSlot(selectedSlot);
        hasVoidAspectBook = !book.isEmpty();
        voidAspectBookCount = books.size();
        voidAspectSpellCount = spells.size();
        String bookName = book.isEmpty() ? "-" : book.getHoverName().getString();
        if (magic) {
            int slotX = dx;
            int slotY = dy + 18;
            g.fill(slotX, slotY, slotX + 26, slotY + 26, 0x80302258);
            ArsenalScreenStyle.border1px(g, slotX, slotY, 26, 26, ArsenalScreenStyle.MAGIC_LINE_SOFT);
            if (!book.isEmpty()) {
                g.renderItem(book, slotX + 5, slotY + 5);
            }
            int textX = dx + 34;
            g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_book",
                            instance.aspect().getActiveBookIndex() + 1, Math.max(books.size(), 1),
                            ClientTextUtil.trimToWidth(font, bookName, dw - 96)),
                    textX, dy + 18, ArsenalScreenStyle.MAGIC_DIM, false);
            g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_spell",
                            spells.isEmpty() ? 0 : spellIndex + 1,
                            spells.size()),
                    textX, dy + 31, spells.isEmpty() ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.MAGIC_TEXT, false);
            if (!spells.isEmpty()) {
                var spell = spells.get(Math.min(spellIndex, spells.size() - 1));
                g.drawString(font, ClientTextUtil.trimToWidth(font, readableSpellName(spell.spellId()), dw - 34),
                        dx, dy + 52, ArsenalScreenStyle.MAGIC_RUNE, false);
            }
            return;
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_book",
                        instance.aspect().getActiveBookIndex() + 1, Math.max(books.size(), 1),
                        ClientTextUtil.trimToWidth(font, bookName, dw - 70)),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.void_aspect_spell",
                        spells.isEmpty() ? 0 : spellIndex + 1,
                        spells.size()),
                dx, dy + 24, spells.isEmpty() ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.TEXT, false);
        if (!spells.isEmpty()) {
            var spell = spells.get(Math.min(spellIndex, spells.size() - 1));
            g.drawString(font, ClientTextUtil.trimToWidth(font, readableSpellName(spell.spellId()), dw),
                    dx, dy + 36, ArsenalScreenStyle.ACCENT, false);
        }
    }

    private String readableSpellName(ResourceLocation spellId) {
        String key = "spell." + spellId.getNamespace() + "." + spellId.getPath();
        String translated = Component.translatable(key).getString();
        if (!key.equals(translated)) {
            return translated;
        }
        String path = spellId.getPath().replace('_', ' ');
        if (path.isBlank()) {
            return spellId.toString();
        }
        return path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
    }

    private void renderMagicInstalledDetail(GuiGraphics g, InstalledModification mod, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, displayName(mod), dw),
                dx, dy, ArsenalScreenStyle.MAGIC_TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(mod.getSlotType().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.MAGIC_DIM, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.status",
                        Component.translatable(mod.isActive() ? "gui.arsenalgraft.status_active" : "gui.arsenalgraft.status_inactive")),
                dx, dy + 24, mod.isActive() ? ArsenalScreenStyle.MAGIC_RUNE : ArsenalScreenStyle.INACTIVE, false);
        BodyProfilePanelSupport.renderProfile(g, font, BodyProfilePanelSupport.profileFor(mod),
                dx, dy + 38, dw, ArsenalScreenStyle.MAGIC_ACCENT);
    }

    private void renderMagicTemplateDetail(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(), dw),
                dx, dy, ArsenalScreenStyle.MAGIC_TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(summary.slot().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.MAGIC_DIM, false);
        int cy = dy + 26;
        for (String line : summary.description()) {
            for (var split : font.split(Component.literal(line), dw)) {
                g.drawString(font, split, dx, cy, ArsenalScreenStyle.MAGIC_DIM, false);
                cy += 10;
                if (cy > y + h - ArsenalScreenStyle.BUTTON_H * 2 - 16) {
                    return;
                }
            }
        }
        BodyProfilePanelSupport.renderProfile(g, font, summary.bodyProfile(), dx, cy + 2, dw,
                ArsenalScreenStyle.MAGIC_ACCENT);
    }

    private void renderInstalledDetail(GuiGraphics g, InstalledModification mod, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, displayName(mod), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(mod.getSlotType().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.status",
                        Component.translatable(mod.isActive() ? "gui.arsenalgraft.status_active" : "gui.arsenalgraft.status_inactive")),
                dx, dy + 24, mod.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE, false);
        int cy = dy + 38;
        for (String type : mod.getComponents().keySet()) {
            g.drawString(font, "- " + type, dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        BodyProfilePanelSupport.renderProfile(g, font, BodyProfilePanelSupport.profileFor(mod),
                dx, cy + 2, dw, ArsenalScreenStyle.ACCENT);
    }

    private void renderTemplateDetail(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(summary.slot().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        int cy = dy + 26;
        for (String line : summary.description()) {
            for (var split : font.split(Component.literal(line), dw)) {
                g.drawString(font, split, dx, cy, ArsenalScreenStyle.TEXT_DIM, false);
                cy += 10;
            }
        }
        cy = BodyProfilePanelSupport.renderProfile(g, font, summary.bodyProfile(), dx, cy + 2, dw,
                ArsenalScreenStyle.ACCENT);
        cy = renderTemplateComponents(g, summary, dx, cy + 2);
        renderMaterials(g, summary, dx, dw);
    }

    private List<InstalledModification> allInstalledModifications() {
        Minecraft mc = Minecraft.getInstance();
        List<InstalledModification> installed = new ArrayList<>();
        if (mc.player == null) {
            return installed;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        installed.addAll(data.getAllModifications());
        return installed;
    }

    private int renderTemplateComponents(GuiGraphics g, TemplateSummary summary, int dx, int cy) {
        g.drawString(font, Component.translatable("gui.arsenalgraft.components"), dx, cy, ArsenalScreenStyle.ACCENT, false);
        cy += 10;
        for (String type : summary.componentTypes()) {
            g.drawString(font, "- " + type, dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        return cy;
    }

    private void renderMaterials(GuiGraphics g, TemplateSummary summary, int dx, int dw) {
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        int grafts = cachedCount(ArsenalGraft.GRAFT.get());
        boolean modsOk = summary.hasRequiredMods();
        int materialLines = 1 + summary.requirements().size() + (modsOk ? 0 : 1);
        int costY = y + h - ArsenalScreenStyle.BUTTON_H - 14 - materialLines * 10;

        g.drawString(font, Component.translatable("gui.arsenalgraft.materials"), dx, costY, ArsenalScreenStyle.ACCENT, false);
        costY += 10;
        boolean chipOk = creative || grafts >= summary.chipCost();
        g.drawString(font, materialLine("item.arsenalgraft.graft", summary.chipCost(), grafts),
                dx + 4, costY, chipOk ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        for (TemplateRequirement requirement : summary.requirements()) {
            int have = count(requirement.itemId());
            boolean ok = creative || have >= requirement.count();
            costY += 10;
            g.drawString(font, materialLine(requirement.itemId(), requirement.count(), have),
                    dx + 4, costY, ok ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        }
        if (!modsOk) {
            costY += 10;
            g.drawString(font, Component.translatable("tooltip.arsenalgraft.requires_mods", summary.missingRequiredMods()),
                    dx + 4, costY, ArsenalScreenStyle.DANGER, false);
        }
    }

    private void updateButtons(@Nullable InstalledModification installed) {
        TemplateSummary template = selectedTemplate();
        boolean hasInstalled = installed != null;
        boolean hasTemplate = template != null;
        boolean creative = Minecraft.getInstance().player != null && Minecraft.getInstance().player.isCreative();
        boolean canInstall = hasTemplate
                && template.hasRequiredMods()
                && (creative || hasItemRequirements(template))
                && (creative || cachedCount(ArsenalGraft.GRAFT.get()) >= template.chipCost());

        primaryBtn.visible = hasTemplate || hasInstalled;
        primaryBtn.active = canInstall || (hasInstalled && ModificationComponentMenu.hasConfigurableComponent(installed));
        primaryBtn.setMessage(hasInstalled
                ? Component.translatable("gui.arsenalgraft.configure")
                : Component.translatable("gui.arsenalgraft.install"));
        toggleBtn.visible = hasInstalled;
        toggleBtn.active = hasInstalled;
        if (hasInstalled) {
            toggleBtn.setMessage(Component.translatable(installed.isActive()
                    ? "gui.arsenalgraft.deactivate" : "gui.arsenalgraft.activate"));
        }
        uninstallBtn.visible = hasInstalled;
        uninstallBtn.active = hasInstalled;

        boolean magic = domain == Domain.MAGIC;
        castBtn.visible = magic;
        prevSpellBtn.visible = magic;
        nextSpellBtn.visible = magic;
        nextBookBtn.visible = magic;
        castBtn.active = magic && hasVoidAspectBook && voidAspectSpellCount > 0;
        prevSpellBtn.active = magic && voidAspectSpellCount > 1;
        nextSpellBtn.active = magic && voidAspectSpellCount > 1;
        nextBookBtn.active = magic && voidAspectBookCount > 1;
    }

    private void primaryAction() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            if (ModificationComponentMenu.hasConfigurableComponent(installed)) {
                PacketDistributor.sendToServer(new OpenModificationConfigPacket(installed.getId()));
            }
            return;
        }
        TemplateSummary template = selectedTemplate();
        if (template != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.install(template.id()));
        }
    }

    private void toggleSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.toggle(installed.getId()));
        }
    }

    private void uninstallSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.uninstall(installed.getId()));
            selectedInstalledId = null;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        int listY = listStartY();
        if (mouseX >= x && mouseX < x + LEFT_W && mouseY >= listY && mouseY < y + h) {
            int idx = (int) ((mouseY - listY - 2 + scroll) / ENTRY_H);
            if (idx >= 0 && idx < rows.size()) {
                Row row = rows.get(idx);
                if (row.installed()) {
                    selectedInstalledId = row.mod().getId();
                    selectedTemplateId = null;
                } else {
                    selectedTemplateId = row.summary().id();
                    selectedInstalledId = null;
                }
                return true;
            }
        }
        return false;
    }

    private int listStartY() {
        return domain == Domain.MAGIC ? y + 21 : y + 18;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= x && mouseX < x + LEFT_W && mouseY >= y && mouseY < y + h) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (scrollY * 12)));
            return true;
        }
        return false;
    }

    private boolean isSelected(Row row) {
        return row.installed()
                ? row.mod().getId().equals(selectedInstalledId)
                : row.summary().id().equals(selectedTemplateId);
    }

    @Nullable
    private InstalledModification selectedInstalled() {
        if (selectedInstalledId == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getId().equals(selectedInstalledId) && belongsToDomain(mod)) {
                return mod;
            }
        }
        return null;
    }

    @Nullable
    private TemplateSummary selectedTemplate() {
        if (selectedTemplateId == null) {
            return null;
        }
        TemplateSummary summary = ClientModificationCatalog.get(selectedTemplateId);
        return summary != null && belongsToDomain(summary) ? summary : null;
    }

    private boolean belongsToDomain(InstalledModification mod) {
        return DomainClassifier.belongsTo(domain, mod);
    }

    private boolean belongsToDomain(TemplateSummary summary) {
        return DomainClassifier.belongsTo(domain, summary);
    }

    private String displayName(InstalledModification mod) {
        ModificationTemplate template = mod.getTemplate();
        return template != null ? template.getDisplayName().getString()
                : ClientModificationCatalog.displayName(mod.getTemplateId());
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

    private int count(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(item)) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    private int count(ResourceLocation itemId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(inventory.getItem(i).getItem()))) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }
}
