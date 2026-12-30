package com.arsenalgraft.body;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.WillSovereignty.WillTier;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 意志主权瞬态属性运行时：统一使用 {@code arsenalgraft:will_*} 前缀瞬态修饰符，
 * 按“与当前外部正收益补足差额”原则释放物理枷锁，绝不向下覆盖外部模组增益。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class WillUnboundRuntime {

    public static final ResourceLocation STEP_HEIGHT_ID = id("will_step_height");
    public static final ResourceLocation BLOCK_REACH_ID = id("will_block_reach");
    public static final ResourceLocation BREAK_SPEED_ID = id("will_break_speed");
    public static final ResourceLocation SAFE_FALL_ID = id("will_safe_fall");
    public static final ResourceLocation SUBMERGED_MINING_ID = id("will_submerged_mining");
    public static final ResourceLocation WATER_EFFICIENCY_ID = id("will_water_efficiency");
    public static final ResourceLocation MOVEMENT_EFFICIENCY_ID = id("will_movement_efficiency");
    public static final ResourceLocation FALL_IMMUNITY_ID = id("will_fall_immunity");
    public static final ResourceLocation HOME_HOVER_ID = id("will_home_hover");

    private static final Map<UUID, Integer> LAST_ANNOUNCED_RANK = new ConcurrentHashMap<>();

    private WillUnboundRuntime() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }

    static {
        PlayerCleanupRegistry.register("WillUnboundRuntime", LAST_ANNOUNCED_RANK::remove);
    }

    public static void refresh(ServerPlayer player) {
        refresh(player, true);
    }

    public static void refreshSilent(ServerPlayer player) {
        refresh(player, false);
    }

    public static void refresh(ServerPlayer player, boolean announceAscension) {
        if (player == null || player.level().isClientSide) return;
        WillSovereignty.Snapshot snapshot = WillSovereignty.of(player);
        WillTier tier = snapshot.tier();

        applyFloorComplement(player, Attributes.STEP_HEIGHT, STEP_HEIGHT_ID, tier.stepHeightFloor());
        applyBonus(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH_ID, tier.blockReachBonus());
        applyBonus(player, Attributes.BLOCK_BREAK_SPEED, BREAK_SPEED_ID, tier.breakSpeedBonus());
        applyBonus(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID, tier.safeFallBonus());
        applyFloorComplement(player, Attributes.SUBMERGED_MINING_SPEED, SUBMERGED_MINING_ID, tier.submergedMiningFloor());
        applyFloorComplement(player, Attributes.WATER_MOVEMENT_EFFICIENCY, WATER_EFFICIENCY_ID, tier.waterMovementFloor());
        applyFloorComplement(player, Attributes.MOVEMENT_EFFICIENCY, MOVEMENT_EFFICIENCY_ID, tier.movementEfficiencyFloor());
        // 清理旧版 FALL_DAMAGE_MULTIPLIER 修饰符；TIER_4 免摔伤改走 LivingFallEvent，不抢占他模属性乘法。
        remove(player, Attributes.FALL_DAMAGE_MULTIPLIER, FALL_IMMUNITY_ID);

        refreshHomeHover(player, tier);

        int currentRank = tier.rank();
        Integer previous = LAST_ANNOUNCED_RANK.put(player.getUUID(), currentRank);
        if (announceAscension && previous != null && currentRank > previous) {
            broadcastAscension(player, snapshot);
        }
    }

    public static void refreshHomeHover(ServerPlayer player, WillTier tier) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) return;
        boolean shouldGrant = shouldGrantHomeHover(
                tier.homeHover(),
                player.isAlive(),
                player.isCreative(),
                player.isSpectator(),
                isInAuthorizedHome(player),
                hasOtherFlightGrant(flight));
        boolean currentlyGranted = flight.hasModifier(HOME_HOVER_ID);
        if (shouldGrant && !currentlyGranted) {
            flight.addTransientModifier(new AttributeModifier(HOME_HOVER_ID, 1.0D,
                    AttributeModifier.Operation.ADD_VALUE));
        } else if (!shouldGrant && currentlyGranted) {
            flight.removeModifier(HOME_HOVER_ID);
            stopUnsupportedFlight(player);
        }
    }

    /** 纯判定：绝不读 mayfly（授予自身属性后 mayfly 会变 true 导致第 20 tick 误撤）。 */
    public static boolean shouldGrantHomeHover(boolean tierHomeHover, boolean alive, boolean creative,
                                               boolean spectator, boolean authorizedHome,
                                               boolean hasOtherGrant) {
        return tierHomeHover && alive && !creative && !spectator && authorizedHome && !hasOtherGrant;
    }

    public static void release(Player player) {
        if (player == null) return;
        LAST_ANNOUNCED_RANK.remove(player.getUUID());
        remove(player, Attributes.STEP_HEIGHT, STEP_HEIGHT_ID);
        remove(player, Attributes.BLOCK_INTERACTION_RANGE, BLOCK_REACH_ID);
        remove(player, Attributes.BLOCK_BREAK_SPEED, BREAK_SPEED_ID);
        remove(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID);
        remove(player, Attributes.SUBMERGED_MINING_SPEED, SUBMERGED_MINING_ID);
        remove(player, Attributes.WATER_MOVEMENT_EFFICIENCY, WATER_EFFICIENCY_ID);
        remove(player, Attributes.MOVEMENT_EFFICIENCY, MOVEMENT_EFFICIENCY_ID);
        remove(player, Attributes.FALL_DAMAGE_MULTIPLIER, FALL_IMMUNITY_ID);
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight != null && flight.hasModifier(HOME_HOVER_ID)) {
            flight.removeModifier(HOME_HOVER_ID);
            stopUnsupportedFlight(player);
        }
    }

    private static boolean isInAuthorizedHome(ServerPlayer player) {
        RealmRecord record = RealmSavedData.get(player.server).get(player.level().dimension().location());
        return record != null && record.kind() == RealmRecord.Kind.HOME && record.mayBuild(player.getUUID());
    }

    private static boolean hasOtherFlightGrant(AttributeInstance flight) {
        return flight.getBaseValue() > 0.0D || flight.getModifiers().stream().anyMatch(modifier ->
                !modifier.id().equals(HOME_HOVER_ID) && modifier.amount() > 0.0D);
    }

    private static void stopUnsupportedFlight(Player player) {
        if (!player.mayFly() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    private static void applyFloorComplement(ServerPlayer player, Holder<Attribute> attribute,
                                             ResourceLocation modifierId, double targetFloor) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(modifierId);
        double delta = WillSovereignty.complementDelta(instance.getValue(), targetFloor);
        if (delta > 1e-6D) {
            instance.addTransientModifier(new AttributeModifier(
                    modifierId, delta, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void applyBonus(ServerPlayer player, Holder<Attribute> attribute,
                                   ResourceLocation modifierId, double bonus) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(modifierId);
        if (bonus > 1e-6D) {
            instance.addTransientModifier(new AttributeModifier(
                    modifierId, bonus, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void applyTotalModifier(ServerPlayer player, Holder<Attribute> attribute,
                                           ResourceLocation modifierId, double amount) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(modifierId);
        if (Math.abs(amount) > 1e-6D) {
            instance.addTransientModifier(new AttributeModifier(
                    modifierId, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void remove(Player player, Holder<Attribute> attribute, ResourceLocation modifierId) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(modifierId);
        }
    }

    private static void broadcastAscension(ServerPlayer player, WillSovereignty.Snapshot snapshot) {
        WillTier tier = snapshot.tier();
        Component msg = Component.translatable("message.arsenalgraft.will.ascended",
                Component.translatable(tier.translationKey()),
                snapshot.depth(),
                Component.translatable(tier.unlocksKey()))
                .withStyle(ChatFormatting.AQUA);
        player.displayClientMessage(msg, true);
        player.sendSystemMessage(msg);
        if (player.level() instanceof ServerLevel level) {
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                    player.getX(), player.getY() + 0.9D, player.getZ(),
                    0.0F, 1.0F, 0.0F, 3.4F, 1.0F, 0x5CE6F5, 2, 26);
            level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                    SoundSource.PLAYERS, 0.65F, 1.25F);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshSilent(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            release(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshSilent(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshSilent(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshSilent(player);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
            if (flight != null && flight.hasModifier(HOME_HOVER_ID)) {
                flight.removeModifier(HOME_HOVER_ID);
                stopUnsupportedFlight(player);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && WillSovereignty.of(player).tier().homeHover()) {
            event.setDistance(0.0F);
            event.setDamageMultiplier(0.0F);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            refreshHomeHover(player, WillSovereignty.of(player).tier());
        }
    }
}
