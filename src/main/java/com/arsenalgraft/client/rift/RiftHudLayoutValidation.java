package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.rift.RiftRitualPhase;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Pure layout checks for the rift HUD acceptance screenshot. */
public final class RiftHudLayoutValidation {
    private static final float FULL_VESSEL_THRESHOLD = 0.90F;
    private static final float DAMAGED_ALTAR_THRESHOLD = 0.52F;
    private static final int CRITICAL_THREAT_THRESHOLD = 10;
    private static final int TITLE_MAX_W = RiftHudRenderer.PHASE_X - RiftHudRenderer.TEXT_X - 4;
    private static final int PHASE_MAX_W = RiftHudRenderer.HUD_W - RiftHudRenderer.PHASE_X - 4;
    private static final int METRIC_LABEL_MAX_W = RiftHudRenderer.METRIC_BAR_X - RiftHudRenderer.TEXT_X - 2;
    private static final int THREAT_MAX_W = RiftHudRenderer.BOTTOM_RIGHT_X - RiftHudRenderer.TEXT_X - 4;
    private static final int DEPLETION_MAX_W = RiftHudRenderer.HUD_W - RiftHudRenderer.BOTTOM_RIGHT_X - 4;
    // 单一来源:直接引用运行时 HUD 的公开布局常量,避免验证坐标与实际渲染漂移。
    private static final int ARSENAL_HUD_X = com.arsenalgraft.client.ArsenalHudRenderer.HUD_X;
    private static final int ARSENAL_HUD_W = com.arsenalgraft.client.ArsenalHudRenderer.HUD_W;
    private static final int ARSENAL_HUD_H = com.arsenalgraft.client.ArsenalHudRenderer.HUD_H;

    private RiftHudLayoutValidation() {
    }

    public record TextFit(String label, int width, int maxWidth) {
    }

    private record Box(String label, int x, int y, int w, int h) {
        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }

        boolean overlaps(Box other) {
            return x < other.right() && right() > other.x
                    && y < other.bottom() && bottom() > other.y;
        }

        boolean inside(Box parent) {
            return x >= parent.x && y >= parent.y
                    && right() <= parent.right() && bottom() <= parent.bottom();
        }
    }

    public static boolean warningStateReady(RiftRitualVisualState visual) {
        return visual.phase() == RiftRitualPhase.CRITICAL
                && visual.vesselFill() >= FULL_VESSEL_THRESHOLD
                && visual.altarIntegrity() <= DAMAGED_ALTAR_THRESHOLD
                && visual.backlashThreat() >= CRITICAL_THREAT_THRESHOLD;
    }

    public static void requireWarningState(RiftRitualVisualState visual) {
        if (visual.phase() != RiftRitualPhase.CRITICAL) {
            throw new IllegalStateException("rift HUD screenshot expected CRITICAL phase but got "
                    + visual.phase());
        }
        if (visual.vesselFill() < FULL_VESSEL_THRESHOLD) {
            throw new IllegalStateException("rift HUD screenshot expected full vessel but fill="
                    + visual.vesselFill());
        }
        if (visual.altarIntegrity() > DAMAGED_ALTAR_THRESHOLD) {
            throw new IllegalStateException("rift HUD screenshot expected damaged altar but integrity="
                    + visual.altarIntegrity());
        }
        if (visual.backlashThreat() < CRITICAL_THREAT_THRESHOLD) {
            throw new IllegalStateException("rift HUD screenshot expected critical threat but threat="
                    + visual.backlashThreat());
        }
    }

    public static void requireHudGeometry(int screenW, int screenH) {
        Box screen = new Box("screen", 0, 0, screenW, screenH);
        Box riftHud = riftHudBox(screenW, screenH);
        Box arsenalHud = new Box("arsenal_hud", ARSENAL_HUD_X, arsenalHudY(screenW, screenH),
                ARSENAL_HUD_W, ARSENAL_HUD_H);
        int centerX = screenW / 2;
        Box hotbar = new Box("vanilla_hotbar", centerX - 91, screenH - 23, 182, 23);
        Box leftVitals = new Box("vanilla_left_vitals", centerX - 91, screenH - 43, 81, 14);
        Box rightVitals = new Box("vanilla_right_vitals", centerX + 10, screenH - 43, 81, 14);
        Box actionbar = new Box("vanilla_actionbar", centerX - 170, screenH - 72, 340, 18);
        Box centerMessage = new Box("center_message", centerX - 180, Math.max(10, screenH - 92), 360, 18);

        requireInside(List.of(riftHud, arsenalHud), screen);
        requireNoOverlap(List.of(riftHud, arsenalHud, hotbar, leftVitals, rightVitals, actionbar, centerMessage));
    }

    public static List<TextFit> currentTextFits(Font font, RiftRitualVisualState visual) {
        List<TextFit> fits = new ArrayList<>();
        addFit(font, fits, "title", TITLE_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_hud_title"));
        addFit(font, fits, "phase", PHASE_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_hud_phase",
                        Component.translatable("gui.arsenalgraft.rift_phase_" + visual.phase().id())));
        addFit(font, fits, "extraction", METRIC_LABEL_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_extraction", ArsenalScreenStyle.percent(visual.extractionRate())));
        addFit(font, fits, "vessel", METRIC_LABEL_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_vessel", ArsenalScreenStyle.percent(visual.vesselFill())));
        addFit(font, fits, "integrity", METRIC_LABEL_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_hud_integrity", ArsenalScreenStyle.percent(visual.altarIntegrity())));
        addFit(font, fits, "threat", THREAT_MAX_W, threatText(visual));
        addFit(font, fits, "depletion", DEPLETION_MAX_W,
                Component.translatable("gui.arsenalgraft.rift_hud_depletion",
                        Component.translatable(visual.depletionBand().translationKey()),
                        ArsenalScreenStyle.percent(visual.dimensionDepletion())));
        return fits;
    }

    public static void requireTextFits(List<TextFit> fits) {
        for (TextFit fit : fits) {
            if (fit.width > fit.maxWidth) {
                throw new IllegalStateException("rift HUD text overflow: "
                        + fit.label + " width=" + fit.width + " max=" + fit.maxWidth);
            }
        }
    }

    public static List<TextFit> estimatedBilingualTextFits() {
        List<TextFit> fits = new ArrayList<>();
        addSamples(fits, TITLE_MAX_W, List.of("镇守", "Rift"), "title");
        addSamples(fits, PHASE_MAX_W, List.of("临界", "绷紧", "归还", "Critical", "Strained", "Returning"),
                "phase");
        addSamples(fits, METRIC_LABEL_MAX_W, List.of("抽取 100%", "瓮 100%", "坛 100%",
                "Draw 100%", "Vessel 100%", "Core 100%"), "metric");
        addSamples(fits, THREAT_MAX_W, List.of("反击 99", "开封 100%", "稳相 100%",
                "Threat 99", "Open 100%", "Gov 100%"), "threat");
        addSamples(fits, DEPLETION_MAX_W, List.of("低 100%", "荒芜 100%", "Low 100%", "Barren 100%"),
                "depletion");
        return fits;
    }

    public static int estimatedMinecraftWidth(String text) {
        return text.codePointCount(0, text.length()) * 6;
    }

    private static Box riftHudBox(int screenW, int screenH) {
        return new Box("rift_hud", RiftHudRenderer.hudX(screenW), RiftHudRenderer.hudY(screenW, screenH),
                RiftHudRenderer.HUD_W, RiftHudRenderer.HUD_H);
    }

    private static int arsenalHudY(int screenW, int screenH) {
        // 单一来源:改造 HUD 的锚点直接复用运行时公式。
        return com.arsenalgraft.client.ArsenalHudRenderer.hudY(screenW, screenH);
    }

    private static Component threatText(RiftRitualVisualState visual) {
        if (visual.governorStability() > 0.05F) {
            return Component.translatable("gui.arsenalgraft.rift_hud_stabilizing",
                    ArsenalScreenStyle.percent(visual.governorStability()));
        }
        if (visual.vesselExposure() > 0.05F) {
            return Component.translatable("gui.arsenalgraft.rift_hud_vessel_open",
                    ArsenalScreenStyle.percent(visual.vesselExposure()));
        }
        return Component.translatable("gui.arsenalgraft.rift_hud_threat", visual.backlashThreat());
    }

    private static void addFit(Font font, List<TextFit> fits, String label, int maxWidth, Component text) {
        fits.add(new TextFit(label, font.width(text), maxWidth));
    }

    private static void addSamples(List<TextFit> fits, int maxWidth, List<String> samples, String prefix) {
        for (String sample : samples) {
            fits.add(new TextFit(prefix + ":" + sample, estimatedMinecraftWidth(sample), maxWidth));
        }
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }

    private static void requireInside(List<Box> boxes, Box parent) {
        for (Box box : boxes) {
            if (!box.inside(parent)) {
                throw new IllegalStateException("rift HUD box outside " + parent.label + ": " + box.label);
            }
        }
    }

    private static void requireNoOverlap(List<Box> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            for (int j = i + 1; j < boxes.size(); j++) {
                Box first = boxes.get(i);
                Box second = boxes.get(j);
                if (first.overlaps(second)) {
                    throw new IllegalStateException("rift HUD boxes overlap: "
                            + first.label + " with " + second.label);
                }
            }
        }
    }
}
