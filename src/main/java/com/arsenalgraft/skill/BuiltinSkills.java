package com.arsenalgraft.skill;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;

/**
 * BuiltinSkills - 内置技能实现
 */
public class BuiltinSkills {

    /**
     * 冲刺技能 - 向前方快速移动
     */
    public static class DashSkill implements ISkill {

        public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "dash");

        @Override
        @Nonnull
        public ResourceLocation getId() {
            return ID;
        }

        @Override
        public boolean execute(@Nonnull ServerPlayer player) {
            Vec3 look = player.getLookAngle();

            // 水平冲刺，带轻微上升
            double speed = 2.0;
            player.setDeltaMovement(
                    look.x * speed,
                    Math.max(look.y * 0.5 + 0.3, 0.3),
                    look.z * speed
            );
            player.hurtMarked = true;

            // 播放音效
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.5f);

            return true;
        }

        @Override
        public int getDefaultCooldown() {
            return 60; // 3秒
        }
    }

    /**
     * 治疗技能 - 恢复生命值
     */
    public static class HealSkill implements ISkill {

        public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "heal");

        @Override
        @Nonnull
        public ResourceLocation getId() {
            return ID;
        }

        @Override
        public boolean execute(@Nonnull ServerPlayer player) {
            float healAmount = 10.0f; // 5颗心
            float currentHealth = player.getHealth();
            float maxHealth = player.getMaxHealth();

            if (currentHealth >= maxHealth) {
                return false; // 满血不执行
            }

            player.heal(healAmount);

            // 播放音效
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.0f);

            return true;
        }

        @Override
        public int getDefaultCooldown() {
            return 200; // 10秒
        }

        @Override
        public boolean canActivate(@Nonnull ServerPlayer player) {
            return player.getHealth() < player.getMaxHealth();
        }
    }

    /**
     * 护盾技能 - 获得短暂的抗性和吸收效果
     */
    public static class ShieldSkill implements ISkill {

        public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "shield");

        @Override
        @Nonnull
        public ResourceLocation getId() {
            return ID;
        }

        @Override
        public boolean execute(@Nonnull ServerPlayer player) {
            // 抗性提升 II，持续5秒
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 1, false, true));

            // 伤害吸收，持续10秒
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 1, false, true));

            // 播放音效
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0f, 1.0f);

            return true;
        }

        @Override
        public int getDefaultCooldown() {
            return 300; // 15秒
        }
    }
}
