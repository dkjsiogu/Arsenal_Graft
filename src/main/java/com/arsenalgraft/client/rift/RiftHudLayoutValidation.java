package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.ArsenalHudRenderer;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.hud.HudLayout;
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
    private static final int TITLE_MAX_W = RiftHudRenderer.PHASE_X - 27 - 4;
    private static final int PHASE_MAX_W = RiftHudRenderer.HUD_W - RiftHudRenderer.PHASE_X - 4;
    private static final int METRIC_LABEL_MAX_W = RiftHudRenderer.METRIC_BAR_X - RiftHudRenderer.TEXT_X - 2;
    private static final int THREAT_MAX_W = RiftHudRenderer.BOTTOM_RIGHT_X - RiftHudRenderer.TEXT_X - 4;
    private static final int DEPLETION_MAX_W = RiftHudRenderer.HUD_W - RiftHudRenderer.BOTTOM_RIGHT_X - 4;
    // 单一来源:直接引用运行时 HUD 的公开布局常量,避免验证坐标与实际渲染漂移。
    private static final int ARSENAL_HUD_H = ArsenalHudRenderer.HUD_H;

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

    /** 基础几何：没有武器/基因面板时，镇守 + 移植体两个常驻块不越界、不压原版 HUD。 */
    public static void requireHudGeometry(int screenW, int screenH) {
        requireHudGeometry(screenW, screenH, 0, false);
    }

    /**
     * 完整几何：按实际在场面板数从右下方往上叠，逐块断言不越界、不互相压。
     *
     * @param weaponCount     已同步的武器面板数（0–2）
     * @param geneticPresent  是否有基因面板
     */
    public static void requireHudGeometry(int screenW, int screenH, int weaponCount, boolean geneticPresent) {
        Box screen = new Box("screen", 0, 0, screenW, screenH);
        List<Box> boxes = new java.util.ArrayList<>();
        boxes.add(riftHudBox(screenW, screenH, weaponCount, geneticPresent));
        if (HudLayout.leftVisible(screenW)) {
            boxes.add(new Box("arsenal_hud", HudLayout.leftX(), ArsenalHudRenderer.hudY(screenW, screenH),
                    HudLayout.leftWidth(screenW), ARSENAL_HUD_H));
        }
        int rightX = HudLayout.rightX(screenW);
        for (int i = 0; i < weaponCount; i++) {
            boxes.add(new Box("ranged_hud_" + i, rightX,
                    HudLayout.railSlotY(screenH, i, HudLayout.RAIL_PANEL_H),
                    HudLayout.RIGHT_W, HudLayout.RAIL_PANEL_H));
        }
        if (geneticPresent) {
            boxes.add(new Box("genetic_hud", rightX, HudLayout.geneticY(screenH, weaponCount),
                    HudLayout.RIGHT_W, HudLayout.RAIL_PANEL_H));
        }

        int centerX = screenW / 2;
        Box hotbar = new Box("vanilla_hotbar", centerX - 91, screenH - 23, 182, 23);
        // 生命 + 饥饿两条仪表拼成一条 182px 的体征带，右半不再留原版食物层。
        Box vitals = new Box("custom_vitals", HudLayout.vitalsX(screenW), HudLayout.vitalsY(screenH),
                HudLayout.VITALS_W, HudLayout.VITALS_H);
        // 只断言原版真实占据的矩形：动作栏在 H-72…H-54。旧版另加了一个 360×18 的
        // “center_message”安全框，那是为了给会整块上跳的旧 HUD 兜底；现在右侧栈底固定
        // 在动作栏上方，再按 360 宽去卡会把 640×360 这种正常窗口误判成重叠。
        Box actionbar = new Box("vanilla_actionbar", centerX - 170, screenH - 72, 340, 18);

        boxes.add(hotbar);
        boxes.add(vitals);
        boxes.add(actionbar);
        requireInside(boxes, screen);
        requireNoOverlap(boxes);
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

    private static Box riftHudBox(int screenW, int screenH, int weaponCount, boolean geneticPresent) {
        return new Box("rift_hud", RiftHudRenderer.hudX(screenW),
                RiftHudRenderer.hudY(screenH, weaponCount, geneticPresent),
                RiftHudRenderer.HUD_W, RiftHudRenderer.HUD_H);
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
