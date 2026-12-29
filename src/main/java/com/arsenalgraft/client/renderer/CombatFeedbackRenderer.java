package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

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

    private record Feedback(String text, int color, long spawnedTick, ResourceKey<Level> dimension) {
        float age() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.level.dimension() != dimension) {
                // 跨维度后 gameTime 不同源,age 会算成负数让浮字永不消失;直接视为过期。
                return LIFETIME_TICKS;
            }
            return mc.level.getGameTime() - spawnedTick;
        }

        boolean expired() {
            float age = age();
            return age < 0 || age >= LIFETIME_TICKS;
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
                if (amount < 0.5F) return;
                text = Component.translatable("feedback.arsenalgraft.parry",
                        Math.round(amount)).getString();
                color = ArsenalScreenStyle.TEXT;
                sound = SoundEvents.SHIELD_BLOCK;
            }
            case STORED_IMPACT_ATTACK -> {
                if (amount < 0.5F) return;
                text = Component.translatable("feedback.arsenalgraft.stored_impact",
                        Math.round(amount)).getString();
                color = 0xFFD8B45A;
                sound = SoundEvents.IRON_GOLEM_ATTACK;
            }
            case MANA_SHIELD_ABSORB -> {
                if (amount < 0.5F) return;
                text = Component.translatable("feedback.arsenalgraft.mana_shield",
                        Math.round(amount)).getString();
                color = 0xFFAA66FF;
                sound = SoundEvents.AMETHYST_BLOCK_CHIME;
            }
            case SURGERY_IMPLANT -> {
                text = Component.translatable("feedback.arsenalgraft.surgery_implant").getString();
                color = 0xFF66E2D5;
                sound = SoundEvents.WARDEN_HEARTBEAT;
                mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.7F, 0.85F);
            }
            case SURGERY_EXTRACT -> {
                text = Component.translatable("feedback.arsenalgraft.surgery_extract").getString();
                color = 0xFFFF9A66;
                sound = SoundEvents.WARDEN_HEARTBEAT;
                mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.7F, 0.9F);
            }
            case ASSIMILATION_CEREMONY -> {
                text = Component.translatable("feedback.arsenalgraft.assimilation").getString();
                color = 0xFF7BF5FF;
                sound = SoundEvents.BEACON_POWER_SELECT;
                mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.9F, 0.65F);
            }
            case AMPLIFIER_OVERHEAT -> {
                text = Component.translatable("feedback.arsenalgraft.overheat",
                        Math.round(amount)).getString();
                color = 0xFFFF6444;
                sound = SoundEvents.FIRE_EXTINGUISH;
                mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.6F, 1.55F);
            }
            case CORE_EXPAND -> {
                text = Component.translatable("feedback.arsenalgraft.core_expand",
                        Math.max(1, Math.round(amount))).getString();
                color = 0xFFFFCF70;
                sound = SoundEvents.BEACON_ACTIVATE;
                mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 0.9F, 0.65F);
            }
            case PROTOTYPE_UNLOCKED -> {
                text = Component.translatable("feedback.arsenalgraft.prototype_unlocked").getString();
                color = 0xFFFFC04D;
                sound = SoundEvents.PLAYER_LEVELUP;
            }
            case OUTPOST_DISCOVERED -> {
                text = Component.translatable("feedback.arsenalgraft.outpost_discovered").getString();
                color = 0xFFE6A23C;
                sound = SoundEvents.AMETHYST_BLOCK_CHIME;
            }
            case ARROW_CATCH -> {
                text = Component.translatable("feedback.arsenalgraft.arrow_catch").getString();
                color = 0xFF66E6E0;
                sound = SoundEvents.CHAIN_HIT;
            }
            case ARROW_REDIRECT -> {
                text = Component.translatable("feedback.arsenalgraft.arrow_redirect").getString();
                color = 0xFFFFB347;
                sound = SoundEvents.PISTON_EXTEND;
            }
            case OPERATION_BLOCKED -> {
                text = Component.translatable("feedback.arsenalgraft.operation_blocked").getString();
                color = 0xFFFF5147;
                sound = SoundEvents.ANVIL_LAND;
            }
            case DEFENSE_FAILURE -> {
                text = Component.translatable("feedback.arsenalgraft.defense_failure").getString();
                color = 0xFFFF5A3D;
                sound = SoundEvents.WARDEN_HURT;
            }
            default -> {
                return;
            }
        }
        ACTIVE.removeIf(f -> f.expired() || f.text().equals(text) && f.age() < 4);
        while (ACTIVE.size() >= 3) {
            ACTIVE.removeFirst();
        }
        ACTIVE.add(new Feedback(text, color, mc.level.getGameTime(),
                mc.level.dimension()));
        if (sound != null) {
            mc.player.level().playSound(mc.player, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    sound, SoundSource.PLAYERS, 0.8F, 1.1F);
        }
    }

    /** 每帧渲染飘浮字(屏幕正中偏下,最新条目在下、旧条目向上拉开间距且绝不压过准星)。 */
    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || ACTIVE.isEmpty()) {
            return;
        }
        List<Feedback> ordered = new ArrayList<>(ACTIVE);
        ordered.sort(java.util.Comparator.comparingLong(Feedback::spawnedTick).reversed());
        int baseY = mc.getWindow().getGuiScaledHeight() / 2 + 44;
        int minY = mc.getWindow().getGuiScaledHeight() / 2 + 16;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int index = 0;
        for (Feedback f : ordered) {
            float age = f.age();
            float alpha = 1.0F - Math.max(0.0F, age / LIFETIME_TICKS);
            int y = Math.max(minY, baseY - index * STACK_GAP - (int) (age * 0.35F));
            int textW = mc.font.width(f.text());
            int x = screenW / 2 - textW / 2;
            int bgAlpha = Math.round(alpha * 150.0F);
            if (bgAlpha > 4) {
                g.fill(x - 4, y - 1, x + textW + 4, y + 9, (bgAlpha << 24) | 0x0A1016);
            }
            int color = withAlpha(f.color(), alpha);
            g.drawString(mc.font, f.text(), x, y, color, true);
            index++;
        }
    }

    public static void tick() {
        ACTIVE.removeIf(Feedback::expired);
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
        return a << 24 | (argb & 0xFFFFFF);
    }
}
