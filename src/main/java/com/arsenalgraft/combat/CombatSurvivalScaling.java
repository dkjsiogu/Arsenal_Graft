package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.lang.reflect.Field;
import java.util.Collection;

/** 四阶段真实防御生存减伤面：额外生命 100% 来自器官 AttributeComponent，非防御/感知器官保持 1.00 承伤与 20 HP。 */
public final class CombatSurvivalScaling {

    public static final CombatSurvivalScaling INSTANCE = new CombatSurvivalScaling();

    private static final ResourceLocation HEALTH_MODIFIER =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "combat_base_health");

    public enum GrowthStage {
        VANILLA(20.0D, 1.00D, 1.0D, 1.0D),
        EARLY_CYBERNETIC(20.0D, 0.90D, 1.0D, 1.5D),
        HIGH_ASSIMILATION(20.0D, 0.78D, 1.0D, 2.0D),
        ENDGAME_MEGASTRUCTURE(20.0D, 0.65D, 1.0D, 3.0D);

        private final double targetMaxHealth;
        private final double incomingDamageScale;
        private final double minAmplification;
        private final double maxAmplification;

        GrowthStage(double targetMaxHealth, double incomingDamageScale,
                    double minAmplification, double maxAmplification) {
            this.targetMaxHealth = targetMaxHealth;
            this.incomingDamageScale = incomingDamageScale;
            this.minAmplification = minAmplification;
            this.maxAmplification = maxAmplification;
        }

        public double targetMaxHealth() { return targetMaxHealth; }
        public double healthBonus() { return Math.max(0.0D, targetMaxHealth - 20.0D); }
        public double incomingDamageScale() { return incomingDamageScale; }
        public double minAmplification() { return minAmplification; }
        public double maxAmplification() { return maxAmplification; }
    }

    static {
        raiseMaxHealthCeiling();
    }

    private CombatSurvivalScaling() {}

    private static void raiseMaxHealthCeiling() {
        try {
            if (Attributes.MAX_HEALTH.value() instanceof RangedAttribute ranged) {
                Field maxValue = RangedAttribute.class.getDeclaredField("maxValue");
                maxValue.setAccessible(true);
                maxValue.setDouble(ranged, CombatTuning.MAX_HEALTH_CEILING);
                ArsenalGraft.LOGGER.info("[combat] MAX_HEALTH 硬顶已从 1024 打开到 {}",
                        CombatTuning.MAX_HEALTH_CEILING);
            }
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.error("[combat] 打开 MAX_HEALTH 硬顶失败,万级生命不可用", e);
        }
    }

    public static GrowthStage resolveStage(Collection<InstalledModification> modifications) {
        if (modifications == null || modifications.isEmpty()) {
            return GrowthStage.VANILLA;
        }
        double defUnits = 0.0D;
        boolean hasHighTierDefensive = false;
        for (InstalledModification mod : modifications) {
            if (mod == null || !mod.isActive()) continue;
            ModificationTemplate template = mod.getTemplate();
            if (template == null) continue;
            String path = mod.getTemplateId().getPath();
            var tags = template.getTags();
            boolean pureSensor = "copper_whisker_array".equals(path) || "hunter_ear".equals(path);
            boolean qualifies = tags.contains("vitality")
                    || (tags.contains("defensive") && !pureSensor)
                    || hasPositiveDefensiveAttribute(template);
            if (!qualifies) continue;
            defUnits += 1.0D + (Math.max(1, mod.getLevel()) - 1) * 0.25D;
            BodyStage stage = template.getBodyProfile().stage();
            if (stage == BodyStage.LATE || stage == BodyStage.ENDGAME) {
                hasHighTierDefensive = true;
            }
        }
        if (defUnits <= 0.0D) return GrowthStage.VANILLA;
        if (defUnits >= 4.5D && hasHighTierDefensive) return GrowthStage.ENDGAME_MEGASTRUCTURE;
        if (defUnits >= 2.5D) return GrowthStage.HIGH_ASSIMILATION;
        return GrowthStage.EARLY_CYBERNETIC;
    }

    public static boolean hasPositiveDefensiveAttribute(ModificationTemplate template) {
        if (template == null) return false;
        if (!(template.getComponent(com.arsenalgraft.component.impl.AttributeComponent.TYPE)
                instanceof com.arsenalgraft.component.impl.AttributeComponent attr)) {
            return false;
        }
        for (var entry : attr.getModifiers()) {
            if (entry.amount() <= 0.0D) continue;
            String attrPath = entry.attributeId().getPath();
            if ("generic.max_health".equals(attrPath)
                    || "generic.armor".equals(attrPath)
                    || "generic.armor_toughness".equals(attrPath)) {
                return true;
            }
        }
        return false;
    }

    public static double progressiveHealthBonus(Collection<InstalledModification> modifications) {
        return 0.0D;
    }

    public static double incomingDamageScale(Collection<InstalledModification> modifications) {
        return resolveStage(modifications).incomingDamageScale();
    }

    public static double incomingDamageScale(Player player) {
        if (player == null) return CombatTuning.DAMAGE_TAKEN_SCALE;
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return incomingDamageScale(data.getAllModifications());
    }

    public static int graftPowerScore(Collection<InstalledModification> modifications) {
        if (modifications == null || modifications.isEmpty()) return 0;
        int score = 0;
        for (InstalledModification mod : modifications) {
            if (!mod.isActive()) continue;
            int base = 10;
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                base = switch (template.getBodyProfile().stage()) {
                    case EARLY -> 10;
                    case MID -> 25;
                    case LATE -> 55;
                    case ENDGAME -> 100;
                };
            }
            score += base * Math.max(1, mod.getLevel()) + (mod.isAssimilated() ? 40 : 0);
        }
        return score;
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            apply(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            apply(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getAmount() > 0) {
            double scale = incomingDamageScale(player);
            if (scale < 0.9999D) {
                event.setAmount(event.getAmount() * (float) scale);
            }
        }
    }

    public static void apply(ServerPlayer player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        float oldMaximum = player.getMaxHealth();
        float oldHealth = player.getHealth();
        // 清理旧存档遗留的暗箱底座血量修饰符；每一滴额外生命 100% 来自真实器官 AttributeComponent。
        maxHealth.removeModifier(HEALTH_MODIFIER);
        preserveHealthRatio(player, oldMaximum, oldHealth);
    }

    public static void preserveHealthRatio(LivingEntity entity, float oldMaximum, float oldHealth) {
        if (oldHealth <= 0 || oldMaximum <= 0 || entity.getMaxHealth() == oldMaximum) return;
        entity.setHealth(rescaledHealth(oldHealth, oldMaximum, entity.getMaxHealth()));
    }

    public static float rescaledHealth(float health, float oldMaximum, float newMaximum) {
        if (health <= 0 || oldMaximum <= 0) return health;
        return newMaximum * Math.min(1, health / oldMaximum);
    }

    public static float foodHealing(float maximum, float amount) {
        return amount * Math.max(1, maximum / 20.0F);
    }

    public static void saveHealthFraction(CompoundTag tag, float health, float maximum) {
        tag.putFloat("ArsenalGraftHealthFraction", Math.clamp(health / maximum, 0, 1));
    }

    public static float loadHealthFraction(CompoundTag tag, float maximum, float vanillaHealth) {
        if (!tag.contains("ArsenalGraftHealthFraction", Tag.TAG_FLOAT)) return vanillaHealth;
        float fraction = tag.getFloat("ArsenalGraftHealthFraction");
        return Float.isFinite(fraction) && fraction >= 0 && fraction <= 1 ? maximum * fraction : vanillaHealth;
    }
}
