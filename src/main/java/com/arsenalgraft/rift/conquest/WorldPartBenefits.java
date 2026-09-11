package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;

/** 收益只读取正在启用的原实例；同组强化取最大值，不相乘。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class WorldPartBenefits {
    private static final ResourceLocation HEALTH = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "world_part_health");
    private static final ResourceLocation KNOCKBACK = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "world_part_knockback");
    private static final String HOVER = "ArsenalWorldPartHover";
    private WorldPartBenefits() {}

    public static Collection<InstalledModification> modifications(LivingEntity entity) {
        if (entity instanceof Player player) return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        if (entity instanceof BodyHostEntity host) return host.modificationInventory().getAllModifications();
        return List.of();
    }

    public static boolean active(LivingEntity entity, String... parts) {
        return active(modifications(entity), parts);
    }

    public static boolean active(Collection<InstalledModification> mods, String... parts) {
        for (InstalledModification mod : mods) {
            if (!mod.isActive()) continue;
            for (String part : parts) if (part.equals(mod.worldPart())) return true;
        }
        return false;
    }

    public static double engine(LivingEntity entity) { return active(entity, "ancient_debris") ? 4 : 1; }
    public static float fixedHealing(LivingEntity entity) { return active(entity, "bovine_life") ? 4 : 1; }

    public static BodyHostProfile capacity(BodyHostProfile base, Collection<InstalledModification> mods) {
        if (!active(mods, "sculk_memory", "shulker_life")) return base;
        var capacity = new EnumMap<BodyResource, Integer>(BodyResource.class);
        base.capacity().forEach((key, value) -> capacity.put(key, Math.multiplyExact(value, 4)));
        return new BodyHostProfile(base.type(), base.controlMode(), capacity, base.slots());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent.Pre event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        boolean magic = event.getSource().is(DamageTypes.MAGIC) || event.getSource().is(DamageTypes.INDIRECT_MAGIC)
                || event.getSource().typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals("irons_spellbooks")).orElse(false);
        boolean enhanced = active(attacker, "blaze_life", "chorus_growth")
                || !magic && active(attacker, "diamond_vein", "ancient_debris");
        if (enhanced) event.setNewDamage(event.getNewDamage() * 4);
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Pre event) { refresh(event.getEntity()); }

    /** 献祭提交也直接调用，悬浮和生命必须早于维度方块的删除。 */
    public static void refresh(LivingEntity body) {
        boolean health = active(body, "bovine_life", "soul_sand", "end_stone");
        if (!body.level().isClientSide) {
            float oldMax = body.getMaxHealth(), oldHealth = body.getHealth();
            var max = body.getAttribute(Attributes.MAX_HEALTH);
            if (max != null && health != max.hasModifier(HEALTH)) {
                if (health) max.addTransientModifier(new AttributeModifier(HEALTH, 3, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                else max.removeModifier(HEALTH);
                body.setHealth(oldMax <= 0 ? oldHealth : Math.min(body.getMaxHealth(), oldHealth * body.getMaxHealth() / oldMax));
            }
            var resistance = body.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
            boolean grounded = active(body, "soul_sand");
            if (resistance != null && grounded != resistance.hasModifier(KNOCKBACK)) {
                if (grounded) resistance.addTransientModifier(new AttributeModifier(KNOCKBACK, 1, AttributeModifier.Operation.ADD_VALUE));
                else resistance.removeModifier(KNOCKBACK);
            }
        }
        boolean hover = body.isAlive() && active(body, "end_stone");
        var state = body.getPersistentData();
        if (hover) {
            if (!state.contains(HOVER)) state.putBoolean(HOVER, body.isNoGravity());
            body.setNoGravity(true);
            if (body.isShiftKeyDown()) body.setDeltaMovement(body.getDeltaMovement().x, -0.16, body.getDeltaMovement().z);
            else if (body.getDeltaMovement().y < 0) body.setDeltaMovement(body.getDeltaMovement().multiply(1, 0, 1));
            body.fallDistance = 0;
            body.setOnGround(!body.isShiftKeyDown());
        } else if (state.contains(HOVER)) {
            body.setNoGravity(state.getBoolean(HOVER));
            state.remove(HOVER);
        }
    }
}
