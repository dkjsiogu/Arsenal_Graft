package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;

/**
 * 战斗浮字 + 核心音效反馈。
 *
 * <p>服务端在关键时刻发 {@code BodySignalEventPacket}(格挡/蓄能重击/过热),这里把它转成
 * 屏幕上飘散的小字 + 一声反馈音。事件稀疏,不会刷屏。纯客户端渲染,数据来自服务端事件。
 */
public final class CombatFeedbackRenderer {
    private static final int LIFETIME_TICKS = 40;
    private static final int STACK_GAP = 12;
    private static final List<Feedback> ACTIVE = new ArrayList<>();

    private record Feedback(String text, int color, long spawnedTick) {
        float age() {
            Minecraft mc = Minecraft.getInstance();
            return (mc.level == null ? 0L : mc.level.getGameTime()) - spawnedTick;
        }

        boolean expired() {
            return age() >= LIFETIME_TICKS;
        }
    }

    private CombatFeedbackRenderer() {
    }

    /** 服务端事件 → 浮字 + 音效。 */
    public static void accept(com.arsenalgraft.network.BodySignalEventPacket.EventKind kind, float amount) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        String text;
        int color;
        net.minecraft.sounds.SoundEvent sound = null;
        switch (kind) {
            case PARRY -> {
                text = Component.translatable("feedback.arsenalgraft.parry",
                        Math.round(amount)).getString();
                color = ArsenalScreenStyle.TEXT;
                sound = SoundEvents.SHIELD_BLOCK;
            }
            case STORED_IMPACT_ATTACK -> {
                text = Component.translatable("feedback.arsenalgraft.stored_impact",
                        Math.round(amount)).getString();
                color = 0xFFD8B45A;
                sound = SoundEvents.IRON_GOLEM_ATTACK;
            }
            case OVERHEAT -> {
                text = Component.translatable("feedback.arsenalgraft.overheat").getString();
                color = ArsenalScreenStyle.DANGER;
                sound = SoundEvents.BEACON_DEACTIVATE;
            }
            case REJECTION_OVERLOAD -> {
                text = Component.translatable("feedback.arsenalgraft.rejection_overload").getString();
                color = ArsenalScreenStyle.DANGER;
                sound = SoundEvents.ENDERMAN_SCREAM;
            }
            case ARCANE_OVERLOAD -> {
                text = Component.translatable("feedback.arsenalgraft.arcane_overload").getString();
                color = 0xFF9B5DE5;
                sound = SoundEvents.AMETHYST_BLOCK_CHIME;
            }
            case NEURAL_OVERLOAD -> {
                text = Component.translatable("feedback.arsenalgraft.neural_overload").getString();
                color = 0xFF5A5A8A;
                sound = SoundEvents.BELL_RESONATE;
            }
            default -> {
                return;
            }
        }
        ACTIVE.add(new Feedback(text, color, mc.level.getGameTime()));
        if (sound != null) {
            mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    sound, SoundSource.PLAYERS, 0.8F, 1.1F);
        }
    }

    /** 每帧渲染飘浮字(屏幕正中偏下,多条按出生顺序垂直错开,向上飘散避开准星)。 */
    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            return;
        }
        ACTIVE.removeIf(Feedback::expired);
        List<Feedback> ordered = new ArrayList<>(ACTIVE);
        ordered.sort(java.util.Comparator.comparingLong(Feedback::spawnedTick));
        int baseY = mc.getWindow().getGuiScaledHeight() / 2 + 52;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int index = 0;
        for (Feedback f : ordered) {
            float age = f.age();
            float alpha = 1.0F - Math.max(0.0F, age / LIFETIME_TICKS);
            int y = baseY - index * STACK_GAP - (int) (age * 1.2F);
            int color = withAlpha(f.color(), alpha);
            g.drawString(mc.font, f.text(), screenW / 2 - mc.font.width(f.text()) / 2, y, color, false);
            index++;
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
        return a << 24 | (argb & 0xFFFFFF);
    }
}
