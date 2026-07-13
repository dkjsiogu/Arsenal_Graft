package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyLoadAnalyzer;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public final class BodyProfilePanelSupport {

    private BodyProfilePanelSupport() {}

    /** Public entry for the HUD: active-modification load snapshot for the local player. */
    public static BodyLoadSnapshot playerLoadSnapshot(Collection<InstalledModification> modifications) {
        return loadSnapshot(modifications, BodyHostProfile.PLAYER);
    }

    static BodyLoadSnapshot loadSnapshot(Collection<InstalledModification> modifications) {
        return loadSnapshot(modifications, BodyHostProfile.PLAYER);
    }

    static BodyLoadSnapshot loadSnapshot(Collection<InstalledModification> modifications, BodyHostProfile host) {
        List<ModificationBodyProfile> profiles = new ArrayList<>();
        for (InstalledModification modification : modifications) {
            if (!modification.isActive()) {
                continue;
            }
            ModificationBodyProfile profile = profileFor(modification);
            if (profile.hasLoadData()) {
                profiles.add(profile);
            }
        }
        return BodyLoadAnalyzer.summarize(profiles, host);
    }

    static BodyHostProfile selectedHostProfile() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return BodyHostProfile.PLAYER;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.selectedBodyHostProfile();
    }

    static ModificationBodyProfile profileFor(InstalledModification modification) {
        ModificationTemplate template = modification.getTemplate();
        if (template != null) {
            return template.getBodyProfile();
        }
        TemplateSummary summary = ClientModificationCatalog.get(modification.getTemplateId());
        return summary != null ? summary.bodyProfile() : ModificationBodyProfile.EMPTY;
    }

    static int renderLoad(GuiGraphics g, Font font, int x, int y, int w, BodyLoadSnapshot snapshot) {
        return renderLoad(g, font, x, y, w, snapshot, BodyHostProfile.PLAYER, ArsenalScreenStyle.ACCENT);
    }

    static int renderLoad(GuiGraphics g, Font font, int x, int y, int w, BodyLoadSnapshot snapshot,
                          BodyHostProfile host) {
        return renderLoad(g, font, x, y, w, snapshot, host, ArsenalScreenStyle.ACCENT);
    }

    static int renderLoad(GuiGraphics g, Font font, int x, int y, int w, BodyLoadSnapshot snapshot, int accent) {
        return renderLoad(g, font, x, y, w, snapshot, BodyHostProfile.PLAYER, accent);
    }

    static int renderLoad(GuiGraphics g, Font font, int x, int y, int w, BodyLoadSnapshot snapshot,
                          BodyHostProfile host, int accent) {
        if (w < 190) {
            return renderCompactLoad(g, font, x, y, w, snapshot, host, accent);
        }
        drawLoadHeader(g, font, x, y, w, host, accent);
        int cy = y + 12;
        for (BodyResource resource : BodyResource.values()) {
            int used = snapshot.used(resource);
            int cap = snapshot.capacity(resource);
            String label = ClientTextUtil.trimToWidth(font,
                    Component.translatable(resource.translationKey()).getString(), 68);
            g.drawString(font, label, x, cy + 1,
                    snapshot.overloaded(resource) ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM, false);
            int barX = x + 72;
            int barW = Math.max(36, w - 112);
            float pct = cap > 0 ? Math.min(1.0f, (float) used / cap) : 0.0f;
            int color = snapshot.overloaded(resource) ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK;
            ArsenalScreenStyle.drawProgressBar(g, barX, cy, barW, 8, pct, color);
            g.drawString(font, used + "/" + cap, barX + barW + 4, cy + 1,
                    ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        String pressure = pressureLine(snapshot);
        int pressureColor = snapshot.hasPressure() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK;
        g.drawString(font, ClientTextUtil.trimToWidth(font, pressure, w), x, cy + 2, pressureColor, false);
        return cy + 14;
    }

    private static int renderCompactLoad(GuiGraphics g, Font font, int x, int y, int w,
                                         BodyLoadSnapshot snapshot, BodyHostProfile host, int accent) {
        drawLoadHeader(g, font, x, y, w, host, accent);
        int colW = Math.max(70, (w - 6) / 2);
        BodyResource[] resources = BodyResource.values();
        for (int i = 0; i < resources.length; i++) {
            BodyResource resource = resources[i];
            int col = i % 2;
            int row = i / 2;
            int rx = x + col * (colW + 6);
            int ry = y + 12 + row * 11;
            int used = snapshot.used(resource);
            int cap = snapshot.capacity(resource);
            String value = used + "/" + cap;
            int valueW = font.width(value);
            int labelW = Math.max(30, Math.min(44, colW - valueW - 22));
            String label = ClientTextUtil.trimToWidth(font,
                    Component.translatable(resource.translationKey()).getString(), labelW);
            int textColor = snapshot.overloaded(resource) ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM;
            g.drawString(font, label, rx, ry + 1, textColor, false);
            int barX = rx + labelW + 2;
            int barW = Math.max(14, colW - labelW - valueW - 6);
            float pct = cap > 0 ? Math.min(1.0f, (float) used / cap) : 0.0f;
            int barColor = snapshot.overloaded(resource) ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK;
            ArsenalScreenStyle.drawProgressBar(g, barX, ry, barW, 8, pct, barColor);
            g.drawString(font, value, barX + barW + 2, ry + 1, ArsenalScreenStyle.TEXT_DIM, false);
        }
        String pressure = pressureLine(snapshot);
        int pressureColor = snapshot.hasPressure() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK;
        g.drawString(font, ClientTextUtil.trimToWidth(font, pressure, w), x, y + 36, pressureColor, false);
        return y + 48;
    }

    static int renderProfile(GuiGraphics g, Font font, ModificationBodyProfile profile,
                             int x, int y, int w, int accent) {
        if (!profile.hasLoadData()) {
            return y;
        }
        int cy = y;
        g.drawString(font, Component.translatable("gui.arsenalgraft.route",
                        Component.translatable(profile.route().translationKey())),
                x, cy, accent, false);
        cy += 10;
        g.drawString(font, Component.translatable("gui.arsenalgraft.stage",
                        Component.translatable(profile.stage().translationKey())),
                x, cy, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.role",
                        Component.translatable(profile.role().translationKey())),
                x + Math.min(92, w / 2), cy, ArsenalScreenStyle.TEXT_DIM, false);
        cy += 10;
        cy = drawWrapped(g, font, resourceLine(profile.resources()), x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        if (!profile.governors().isEmpty()) {
            cy = drawWrapped(g, font, Component.translatable("gui.arsenalgraft.governors",
                    pressureMap(profile.governors())).getString(), x, cy, w, ArsenalScreenStyle.OK);
        }
        if (!profile.listens().isEmpty()) {
            cy = drawWrapped(g, font, Component.translatable("gui.arsenalgraft.listens",
                    signals(profile.listens())).getString(), x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        }
        if (!profile.outputs().isEmpty()) {
            cy = drawWrapped(g, font, Component.translatable("gui.arsenalgraft.outputs",
                    signals(profile.outputs())).getString(), x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        }
        return cy;
    }

    private static String resourceLine(Map<BodyResource, Integer> resources) {
        if (resources.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (var entry : resources.entrySet()) {
            parts.add(Component.translatable(entry.getKey().translationKey()).getString() + " " + entry.getValue());
        }
        return String.join("  ", parts);
    }

    private static String pressureLine(BodyLoadSnapshot snapshot) {
        List<String> parts = new ArrayList<>();
        for (BodyPressure pressure : BodyPressure.values()) {
            int value = snapshot.pressure(pressure);
            int relief = snapshot.relief(pressure);
            if (value > 0 || relief > 0) {
                String label = Component.translatable(pressure.translationKey()).getString();
                parts.add(relief > 0 ? label + " " + value + "(-" + relief + ")" : label + " " + value);
            }
        }
        return Component.translatable("gui.arsenalgraft.body_pressure").getString() + ": "
                + (parts.isEmpty() ? "-" : String.join("  ", parts));
    }

    private static void drawLoadHeader(GuiGraphics g, Font font, int x, int y, int w,
                                       BodyHostProfile hostProfile, int accent) {
        Component title = Component.translatable("gui.arsenalgraft.body_load");
        g.drawString(font, title, x, y, accent, false);
        int hostX = x + font.width(title) + 8;
        int hostW = w - (hostX - x);
        if (hostW <= 24) {
            return;
        }
        String host = Component.translatable("gui.arsenalgraft.body_host",
                Component.translatable(hostProfile.type().translationKey())).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, host, hostW), hostX, y,
                ArsenalScreenStyle.TEXT_DIM, false);
    }

    private static String pressureMap(Map<BodyPressure, Integer> governors) {
        List<String> parts = new ArrayList<>();
        for (var entry : governors.entrySet()) {
            parts.add(Component.translatable(entry.getKey().translationKey()).getString() + " -" + entry.getValue());
        }
        return String.join("  ", parts);
    }

    private static String signals(List<BodySignal> signals) {
        List<String> ids = new ArrayList<>();
        for (BodySignal signal : signals) {
            ids.add(signal.id());
        }
        return String.join(", ", ids);
    }

    private static int drawWrapped(GuiGraphics g, Font font, @Nullable String text, int x, int y, int w, int color) {
        if (text == null || text.isBlank()) {
            return y;
        }
        for (var line : font.split(Component.literal(text), w)) {
            g.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }
}
