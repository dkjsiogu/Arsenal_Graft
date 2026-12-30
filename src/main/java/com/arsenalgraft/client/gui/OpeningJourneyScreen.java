package com.arsenalgraft.client.gui;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.client.guidance.OpeningCatalog;
import com.arsenalgraft.client.guidance.OpeningCatalog.Choice;
import com.arsenalgraft.client.guidance.OpeningPlan;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.config.ArsenalConfig;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.progression.OpeningJourney.Offer;
import com.arsenalgraft.api.GraftTier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.arsenalgraft.client.gui.ArsenalScreenStyle.*;

/** 从首件配方到 S2 突破。普通工坊仍然独立可用。 */
public final class OpeningJourneyScreen extends ArsenalSubScreen {
    private static final int ROW = 21;
    private static final String[] RECIPES = {"graft", "clinical_surgical_table", "rift_mechanical_altar"};
    private static final String PREFIX = "opening.arsenalgraft.";
    private enum Page {
        GUIDE(null), START(null), FIELD(Offer.PROTOTYPE), RETURN(Offer.REINVEST), SUPPORT(Offer.SUPPORT), S2(Offer.S2);
        final Offer offer;
        Page(Offer offer) { this.offer = offer; }

        String claimed(OpeningJourney state) {
            return switch (this) {
                case GUIDE, START -> "";
                case FIELD -> state.prototype();
                case RETURN -> state.reinvested();
                case SUPPORT -> state.support();
                case S2 -> state.s2Reward();
            };
        }
    }

    private Page page;
    private final List<ArsenalButton> tabs = new ArrayList<>();
    private List<Choice> rows = List.of();
    private List<BodyRoute> routes = List.of();
    private BodyRoute route;
    private Choice selected;
    private int scroll;
    private Button action;
    private Button filter;
    private Button track;
    private long revision = -1;
    private int inventoryRevision = -1;
    private Object snapshot;
    private List<Component> tooltip = List.of();

    public OpeningJourneyScreen(ArsenalTerminalScreen parent) {
        super(GuidedObjectives.chapter(GuidedObjectives.journey(), false), parent);
        var state = GuidedObjectives.journey();
        page = state.available(Offer.S2) ? Page.S2 : state.available(Offer.REINVEST) ? Page.RETURN
                : state.available(Offer.PROTOTYPE) && !state.graduated() && !state.s2Won() ? Page.FIELD : Page.GUIDE;
        var pin = OpeningPlan.tracked();
        if (pin != null && page != Page.RETURN && page != Page.S2) {
            for (var p : Page.values()) if (p != Page.GUIDE && p.offer == pin.offer()) page = p;
        }
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }

    @Override protected void init() {
        layoutPanel();
        tabs.clear();
        int tw = (contentW() - 3 * (Page.values().length - 1)) / Page.values().length;
        for (Page p : Page.values()) {
            var btn = ArsenalButton.of(contentX() + p.ordinal() * (tw + 3), contentY(), tw, 17, Component.empty(),
                    b -> change(p));
            tabs.add(addRenderableWidget(btn));
        }
        int fw = (contentW() - 12) / 4;
        addRenderableWidget(ArsenalButton.of(contentX(), footerY(), fw, 18,
                Component.translatable("gui.arsenalgraft.conquest.back"), b -> onClose()));
        filter = addRenderableWidget(ArsenalButton.of(contentX() + fw + 4, footerY(), fw, 18,
                Component.empty(), b -> cycleRoute()));
        track = addRenderableWidget(ArsenalButton.of(contentX() + (fw + 4) * 2, footerY(), fw, 18,
                Component.empty(), b -> {
                    if (page == Page.GUIDE) minecraft.setScreen(new ConquestStorageScreen(this));
                    else if (selected != null) plan().toggle(minecraft.player);
                }));
        action = addRenderableWidget(ArsenalButton.primary(contentX() + (fw + 4) * 3, footerY(), fw, 18,
                Component.empty(), b -> review()));
        refresh();
    }

    private void change(Page next) {
        page = next;
        selected = null;
        route = null;
        scroll = 0;
        refresh();
    }

    private void toTab(ArsenalTerminalScreen.Tab tab) {
        minecraft.setScreen(parent);
        ((ArsenalTerminalScreen) parent).switchTab(tab);
    }

    private void cycleRoute() {
        if (page == Page.GUIDE) {
            toTab(ArsenalTerminalScreen.Tab.WORKSHOP);
            return;
        }
        int next = route == null ? 0 : routes.indexOf(route) + 1;
        route = next < routes.size() ? routes.get(next) : null;
        selected = null;
        scroll = 0;
        refresh();
    }

    private int listY() { return contentY() + 51; }
    private int listW() { return Math.max(98, contentW() * 38 / 100); }
    private int listH() { return Math.max(ROW, footerY() - 7 - listY()); }
    private int shown() { return Math.max(1, listH() / ROW); }
    private int maxScroll() { return Math.max(0, rows.size() - shown()); }

    private void refresh() {
        if (minecraft.player == null) return;
        revision = ClientModificationCatalog.revision();
        inventoryRevision = minecraft.player.getInventory().getTimesChanged();
        snapshot = ClientConquestState.snapshot();
        List<Choice> all = page == Page.GUIDE ? List.of() : OpeningCatalog.list(minecraft.player, page.offer, null);
        routes = all.stream().map(row -> row.template().bodyProfile().route()).distinct().sorted().toList();
        if (route != null && !routes.contains(route)) route = null;
        rows = route == null ? all : all.stream().filter(row -> row.template().bodyProfile().route() == route).toList();
        var previous = selected;
        var pin = OpeningPlan.tracked();
        var state = GuidedObjectives.journey();
        String claimed = page.claimed(state);
        selected = rows.stream().filter(row -> previous != null
                ? row.matches(previous.template().id(), previous.upgrade())
                : !claimed.isEmpty() ? row.template().id().toString().equals(claimed)
                : pin != null && pin.offer() == page.offer && row.matches(pin.id(), null)).findFirst()
                .orElse(rows.isEmpty() ? null : rows.getFirst());
        if (previous != null && !claimed.isEmpty() && previous.upgrade() != null && !rows.contains(previous)) {
            selected = rows.stream().filter(row -> row.template().id().toString().equals(claimed))
                    .findFirst().orElse(selected);
        }
        if (selected != null && (previous == null || !previous.matches(selected.template().id(), selected.upgrade()))) {
            scroll = Math.min(maxScroll(), rows.indexOf(selected));
        }
        scroll = Math.clamp(scroll, 0, maxScroll());
        updateActions();
    }

    @Override public void tick() {
        if (minecraft.player == null) return;
        if (revision != ClientModificationCatalog.revision() || snapshot != ClientConquestState.snapshot()
                || inventoryRevision != minecraft.player.getInventory().getTimesChanged()) refresh();
        else updateActions();
    }

    private OpeningPlan plan() { return new OpeningPlan(selected.template().id(), page.offer); }

    private void review() {
        if (page == Page.GUIDE) {
            int current = GuidedObjectives.currentObjective();
            if (current == -1 || current == 8) change(Page.S2);
            else if (current == 5 || current == 4 || current == 7) toTab(ArsenalTerminalScreen.Tab.RIFT);
            else change(current == 6 ? Page.RETURN : current == 2 || current == 3 ? Page.FIELD : Page.START);
        } else if (selected != null && action.active) {
            minecraft.setScreen(new ModificationOrderScreen(this, selected.template(), selected.upgrade(), false,
                    page.offer, selected.supply()));
        }
    }

    private void updateActions() {
        var state = GuidedObjectives.journey();
        for (Page p : Page.values()) {
            var b = tabs.get(p.ordinal());
            b.setPrimary(p == page);
            String mark = p.offer == null ? "" : state.available(p.offer) ? " +" :
                    p == Page.FIELD && state.prototype().isEmpty() ? " " + state.count() + "/" + OpeningJourney.REQUIRED : "";
            b.setMessage(fit(tr("page." + p.name().toLowerCase(Locale.ROOT)).getString() + mark, b.getWidth()));
        }
        if (page == Page.GUIDE) {
            filter.setMessage(tr("workshop"));
            track.visible = true;
            track.setMessage(tr("stock"));
            action.setMessage(tr(GuidedObjectives.allComplete() ? "look_back" : "next"));
            action.active = true;
            return;
        }
        filter.setMessage(route == null ? tr("all_routes") : Component.translatable(route.shortTranslationKey()));
        boolean spent = !page.claimed(state).isEmpty();
        track.visible = selected != null && !spent && selected.upgrade() == null && page != Page.S2;
        if (track.visible) track.setMessage(tr(plan().equals(OpeningPlan.tracked()) ? "unpin" : "pin"));
        boolean near = !ArsenalConfig.requireSurgicalTableForImplant()
                || com.arsenalgraft.body.OrganCapabilityResolver.canFieldReconstruct(minecraft.player)
                || SurgicalTableProximityCache.isNearby(minecraft.player);
        String reason = spent ? "used" : page.offer != null && !state.available(page.offer) ? "locked"
                : selected == null ? "empty" : !selected.blocked().isEmpty() ? selected.blocked()
                : !selected.ready() ? "missing" : !near ? "table" : "";
        action.active = reason.isEmpty();
        action.setMessage(fit(tr(reason.isEmpty() ? (selected.upgrade() == null ? "implant" : "upgrade") : reason)
                .getString(), action.getWidth()));
    }

    private Component fit(String text, int width) {
        return Component.literal(ClientTextUtil.trimToWidth(font, text, width - 7));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        if (minecraft.player == null) return;
        tooltip = List.of();
        drawFrame(g);
        drawChapterHeader(g);
        boolean near = SurgicalTableProximityCache.isNearby(minecraft.player);
        Component status = tr(near ? "connected" : "away");
        g.drawString(font, status, contentX() + contentW() - font.width(status), top + 9, near ? OK : COPPER, false);
        if (page == Page.GUIDE) drawGuide(g, mx, my);
        else drawChoices(g, mx, my);
        super.render(g, mx, my, pt);
        if (!tooltip.isEmpty()) g.renderComponentTooltip(font, tooltip, mx, my);
    }

    private GraftTier pageTier() { return page == Page.S2 ? GraftTier.RESONANT : GraftTier.BASIC; }

    private void drawChapterHeader(GuiGraphics g) {
        int accent = tierAccent(pageTier());
        int bg = tierBg(pageTier());
        String code = page == Page.S2 ? "S2" : "S1";
        int boldTitleW = font.width(this.title.copy().withStyle(ChatFormatting.BOLD));
        int badgeX = left + 34 + boldTitleW + 8;
        int badgeW = Math.max(28, font.width(code) + 16);
        int maxRight = contentX() + contentW() - 78;
        if (badgeX + badgeW + 20 <= maxRight) {
            drawChapterBadge(g, font, badgeX, top + 6, code, accent, bg);
            ItemStack chip = new ItemStack(page == Page.S2 ? ArsenalGraft.GRAFT_RESONANT.get() : ArsenalGraft.GRAFT.get());
            g.renderItem(chip, badgeX + badgeW + 4, top + 4);
        }
        g.fill(left + 12, top + 22, left + panelW - 12, top + 23, accent);
    }

    private void drawGuide(GuiGraphics g, int mx, int my) {
        int x = contentX(), y = contentY() + 22;
        var state = GuidedObjectives.journey();
        int cardHeight = 78;
        int cardW = (contentW() - 8) / 3;
        int cardsY = footerY() - cardHeight - 8;
        Component title = Component.literal(GuidedObjectives.currentTitle());
        g.drawString(font, title, x + 2, y + 2, TIER_BASIC, true);
        int yText = y + 15;
        Component bodyText = GuidedObjectives.currentObjective() == 0
                ? tr("objective0_guide")
                : Component.literal(GuidedObjectives.currentBody());
        if (cardsY - yText >= 48) {
            int memoriesY = cardsY - 17;
            int milestoneY = memoriesY - 20;
            drawMilestones(g, x + 2, milestoneY, contentW() - 4);
            drawMemories(g, x, memoriesY, contentW(), mx, my, state);
            int bodyMaxY = milestoneY - 3;
            int after = wrapped(g, bodyText, x + 2, yText, contentW() - 4, bodyMaxY, TEXT);
            Component bearing = GuidedObjectives.fieldOutpostBearing();
            if (!bearing.getString().isEmpty() && after + 10 <= bodyMaxY) {
                g.drawString(font, fit(bearing.getString(), contentW() - 4), x + 2, after + 1, TIER_BASIC, false);
            } else if (after + 11 <= bodyMaxY) {
                Component note = state.s2Graduated() || state.graduated() ? tr("choice_detail", ClientModificationCatalog.displayName(
                        ResourceLocation.parse(state.s2Graduated() ? state.s2Reward() : state.reinvested())))
                        : GuidedObjectives.currentObjective() >= 3 ? tr("build_warning")
                        : !GuidedObjectives.samplingActive() ? tr("need_active")
                        : tr("guide_meter", state.count(), OpeningJourney.REQUIRED);
                g.drawString(font, fit(note.getString(), contentW() - 2), x + 2, after + 1, COPPER, false);
            }
        } else {
            wrapped(g, bodyText, x + 2, yText, contentW() - 4, cardsY - 1, TEXT);
        }
        if (inside(mx, my, x, y, font.width(title) + 5, 12)) {
            tooltip = List.of(title, bodyText);
        }
        for (int i = 0; i < RECIPES.length; i++) {
            int cx = x + (cardW + 4) * i;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, RECIPES[i]);
            boolean over = inside(mx, my, cx, cardsY, cardW, cardHeight);
            drawCard(g, cx, cardsY, cardW, cardHeight, over);
            if (over) tooltip = List.of(tr("craft_here"), tr("craft_hint"));
            String label = BuiltInRegistries.ITEM.get(id).getDescription().getString();
            g.drawCenteredString(font, fit(label, cardW), cx + cardW / 2, cardsY + 5, COPPER);
            var holder = minecraft.level.getRecipeManager().byKey(id).orElse(null);
            if (holder == null || !(holder.value() instanceof ShapedRecipe recipe)) continue;
            int startX = cx + (cardW - 57) / 2;
            for (int slot = 0; slot < recipe.getIngredients().size(); slot++) {
                int sx = startX + slot % recipe.getWidth() * 19;
                int sy = cardsY + 17 + slot / recipe.getWidth() * 19;
                g.fill(sx, sy, sx + 18, sy + 18, BG_CONTENT);
                var choices = recipe.getIngredients().get(slot).getItems();
                if (choices.length == 0) continue;
                int cycle = minecraft.player.tickCount / 25;
                ItemStack stack = choices[cycle % choices.length];
                if (choices.length >= 3 && choices[0].is(net.minecraft.tags.ItemTags.WOOL)) {
                    stack = choices[cycle % 3 == 0 ? 0 : choices.length - cycle % 3];
                }
                for (var candidate : choices) {
                    if (ClientConquestState.countExactWithInventory(candidate.getItem(), minecraft.player) > 0) {
                        stack = candidate;
                        break;
                    }
                }
                g.renderItem(stack, sx + 1, sy + 1);
                if (inside(mx, my, sx, sy, 18, 18)) tooltip = List.of(stack.getHoverName(),
                        Component.translatable(MaterialSources.keyFor(BuiltInRegistries.ITEM.getKey(stack.getItem()))),
                        tr("craft_here"));
            }
        }
    }

    private void drawMilestones(GuiGraphics g, int x, int y, int w) {
        String[] keys = {"milestone.implant", "milestone.prototype", "milestone.reinvest"};
        var state = GuidedObjectives.journey();
        boolean[] done = {
                GuidedObjectives.samplingActive() || state.count() > 0 || !state.prototype().isEmpty() || state.won(),
                !state.prototype().isEmpty() || state.won(),
                state.won() || state.graduated()
        };
        int step = Math.max(1, w / 3);
        for (int i = 0; i < keys.length; i++) {
            int cx = x + step / 2 + i * step;
            if (i < keys.length - 1) {
                g.fill(cx + 5, y + 3, x + step / 2 + (i + 1) * step - 5, y + 5,
                        done[i] ? OK : TIER_BASIC_DIM);
            }
            int color = done[i] ? OK : TIER_BASIC;
            g.fill(cx - 4, y, cx + 5, y + 8, done[i] ? TIER_BASIC : BG_CONTENT);
            border1px(g, cx - 4, y, 9, 8, done[i] ? OK : TIER_BASIC_DIM);
            g.drawCenteredString(font, fit(tr(keys[i]).getString(), step - 4), cx, y + 10, done[i] ? color : TEXT_DIM);
        }
    }

    private void drawMemories(GuiGraphics g, int x, int y, int w, int mx, int my, OpeningJourney state) {
        var events = OpeningJourney.Discovery.values();
        int sw = w / events.length;
        for (int i = 0; i < events.length; i++) {
            var entry = events[i];
            int sx = x + i * sw;
            boolean over = inside(mx, my, sx, y, sw - 2, 14);
            boolean seen = state.seen(entry);
            drawPill(g, sx, y, sw - 2, 14, seen, over, OK);
            var name = Component.translatable(entry.key());
            g.drawCenteredString(font, fit(name.getString(), sw - 2), sx + (sw - 2) / 2, y + 3, seen ? OK : TEXT_DIM);
            if (over) tooltip = !seen && state.researching() && !GuidedObjectives.samplingActive()
                    ? List.of(name, tr("need_active"), Component.translatable(entry.key() + ".tip"))
                    : List.of(name, Component.translatable(entry.key() + ".tip"));
        }
    }

    private void drawChoices(GuiGraphics g, int mx, int my) {
        int x = contentX(), y = listY(), w = listW();
        var state = GuidedObjectives.journey();
        String chosen = page.claimed(state);
        Component tip = !chosen.isEmpty() ? tr("chosen", ClientModificationCatalog.displayName(ResourceLocation.parse(chosen)))
                : page == Page.START ? tr("start_tip") : page == Page.FIELD ? tr("field_tip")
                : page == Page.RETURN ? tr(state.won() ? "return_tip" : "return_locked")
                : page == Page.SUPPORT ? tr(state.available(Offer.SUPPORT) ? "support_tip" : "support_locked",
                        state.samples(), OpeningJourney.SAMPLE_GOAL)
                : tr(state.s2Won() ? "s2_tip" : "s2_locked");
        if (page == Page.FIELD && state.researching()) {
            Component progress = GuidedObjectives.samplingActive() ? tr("try", state.count(), OpeningJourney.REQUIRED)
                    : tr("need_active");
            g.drawString(font, fit(progress.getString(), contentW()),
                    x, contentY() + 20, COPPER, false);
            drawMemories(g, x, contentY() + 32, contentW(), mx, my, state);
        } else {
            wrapped(g, tip, x + 1, contentY() + 22, contentW() - 2, y - 2, TEXT_DIM);
            if (inside(mx, my, x, contentY() + 20, contentW(), 25)) tooltip = List.of(tip);
        }
        drawInset(g, x, y, w, listH());
        for (int i = scroll; i < Math.min(rows.size(), scroll + shown()); i++) {
            var row = rows.get(i);
            int rowY = y + (i - scroll) * ROW;
            boolean over = inside(mx, my, x, rowY, w - 3, ROW);
            int tone = !row.blocked().isEmpty() ? TEXT_FAINT : row.ready() ? OK : COPPER;
            drawListRow(g, x + 1, rowY + 1, w - 5, ROW - 1, selected == row, over, tone);
            ModificationIcons.draw(g, row.template().id(), x + 5, rowY + 3, 15);
            String name = (row.upgrade() == null ? "" : "Lv.2 · ") + row.template().name();
            g.drawString(font, fit(name, w - 24), x + 24, rowY + 7,
                    row == selected ? ACCENT : row.blocked().isEmpty() ? TEXT : TEXT_FAINT, false);
            if (over) tooltip = List.of(Component.literal(name), Component.translatable(row.template().bodyProfile().route().translationKey()),
                    tr(!row.blocked().isEmpty() ? row.blocked() : row.ready() ? "materials_ready" : "missing"));
        }
        drawScrollbar(g, x + w - 3, y + 1, listH() - 2, scroll * ROW, rows.size() * ROW);
        if (selected == null) return;
        drawChoice(g, x + w + 6, y, contentW() - w - 6, mx, my);
    }

    private void drawChoice(GuiGraphics g, int x, int y, int w, int mx, int my) {
        TemplateSummary t = selected.template();
        int h = listH();
        drawCard(g, x, y, w, h, true);
        GraftTier tier = page == Page.S2 ? GraftTier.RESONANT
                : GraftTier.requiredFor(t.id(), t.bodyProfile().stage(), 1);
        border1px(g, x, y, w, h, tierAccent(tier));
        ModificationIcons.draw(g, t.id(), x + 7, y + 7, 18);
        String label = (selected.upgrade() == null ? "" : "Lv.1 → 2 · ") + t.name();
        g.drawString(font, fit(label, w - 30), x + 30, y + 5, TEXT, true);
        String meta = Component.translatable(t.bodyProfile().route().shortTranslationKey()).getString() + " · "
                + Component.translatable(t.slot().getTranslationKey()).getString() + " · "
                + Component.translatable(t.bodyProfile().role().translationKey()).getString();
        g.drawString(font, fit(meta, w - 30), x + 30, y + 17, ACCENT, false);

        int itemY = y + h - 41;
        var description = Component.literal(String.join(" ", t.description()));
        wrapped(g, description, x + 7, y + 32, w - 14, itemY - 16, TEXT_DIM);
        String helper = selected.supply() != null
                ? tr("supply", Component.translatable(selected.supply().translationKey())).getString()
                : OpeningCatalog.tryIt(t).getString();
        g.drawString(font, fit(helper, w - 9), x + 7, itemY - 12, selected.supply() != null ? COPPER : ACCENT, false);
        if (inside(mx, my, x, itemY - 14, w, 14) && selected.supply() != null) {
            tooltip = List.of(OpeningCatalog.providers(selected.supply()), OpeningCatalog.tryIt(t));
        }
        if (inside(mx, my, x, y, w, 28)) tooltip = List.of(Component.literal(label).withStyle(ChatFormatting.GOLD),
                description, Component.literal(helper).withStyle(ChatFormatting.AQUA));

        if (selected.costs().isEmpty() && page == Page.S2) {
            wrapped(g, tr("s2_paid"), x + 7, itemY + 3, w - 14, itemY + 36, OK);
            return;
        }
        int slots = Math.max(1, selected.costs().size());
        int stride = Math.min(38, (w - 12) / slots);
        for (int i = 0; i < slots && i < selected.costs().size(); i++) {
            var material = selected.costs().get(i);
            int sx = x + 6 + stride * i;
            boolean over = inside(mx, my, sx, itemY, stride, 36);
            int tint = material.enough() ? OK : COPPER;
            g.fill(sx, itemY, sx + stride - 2, itemY + 34, over ? 0xFF264453 : BG_CONTENT);
            g.fill(sx, itemY + 33, sx + stride - 2, itemY + 34, tint);
            if (material.id().getNamespace().equals(ArsenalGraft.MODID)) {
                int chipAccent = switch (material.id().getPath()) {
                    case "graft" -> TIER_BASIC;
                    case "graft_resonant" -> TIER_RESONANT;
                    case "graft_axiom" -> TIER_AXIOM;
                    default -> 0;
                };
                if (chipAccent != 0) border1px(g, sx, itemY, stride - 2, 34, chipAccent);
            }
            var item = BuiltInRegistries.ITEM.get(material.id());
            g.renderItem(new ItemStack(item), sx + (stride - 18) / 2, itemY + 2);
            String count = Math.min(material.have(), material.need()) + "/" + material.need();
            if (font.width(count) > stride - 2) count = "×" + material.need();
            g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, count, stride - 2), sx + (stride - 2) / 2, itemY + 21, tint);
            if (over) tooltip = List.of(Component.literal(material.name() + "  " + material.have() + " / " + material.need()),
                    material.hint().copy().withStyle(ChatFormatting.AQUA));
        }
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && page == Page.GUIDE) {
            int w = (contentW() - 8) / 3;
            for (int i = 0; i < RECIPES.length; i++) {
                if (inside(mx, my, contentX() + (w + 4) * i, footerY() - 86, w, 78)) {
                    minecraft.setScreen(new ConquestStorageScreen(this,
                            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, RECIPES[i])));
                    return true;
                }
            }
        }
        if (button == 0 && page != Page.GUIDE && inside(mx, my, contentX(), listY(), listW(), shown() * ROW)) {
            int i = scroll + (int) (my - listY()) / ROW;
            if (i < rows.size()) {
                selected = rows.get(i);
                updateActions();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (page == Page.GUIDE || dy == 0) return false;
        scroll = Math.clamp(scroll + (dy < 0 ? 1 : -1), 0, maxScroll());
        return true;
    }
}
