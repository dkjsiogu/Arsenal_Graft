package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 自有世界造物主悬停与免摔运行时：只要玩家身处自己拥有建设权的 HOME 世界，
 * 立即授予瞬态悬停与免摔伤；离开/撤权/死亡/登出即刻安全回收。
 * 登录时同步清理旧开发存档遗留在实体属性上的历史 {@code arsenalgraft:will_*} 修饰符。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class HomeCreatorRuntime {

    public static final ResourceLocation HOME_CREATOR_FLIGHT_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "home_creator_flight");

    private static final List<Holder<Attribute>> LEGACY_CLEANUP_ATTRIBUTES = List.of(
            Attributes.STEP_HEIGHT,
            Attributes.BLOCK_INTERACTION_RANGE,
            Attributes.BLOCK_BREAK_SPEED,
            Attributes.SAFE_FALL_DISTANCE,
            Attributes.SUBMERGED_MINING_SPEED,
            Attributes.WATER_MOVEMENT_EFFICIENCY,
            Attributes.MOVEMENT_EFFICIENCY,
            Attributes.FALL_DAMAGE_MULTIPLIER,
            NeoForgeMod.CREATIVE_FLIGHT
    );

    private HomeCreatorRuntime() {}

    public static boolean isInAuthorizedHome(ServerPlayer player) {
        if (player == null || player.server == null) return false;
        RealmRecord record = RealmSavedData.get(player.server).get(player.level().dimension().location());
        return record != null && record.kind() == RealmRecord.Kind.HOME && record.mayBuild(player.getUUID());
    }

    /** 纯判定：独立于其他飞行授权授予自有世界悬停，绝不读 mayFly() 以免第 20 tick 误撤。 */
    public static boolean shouldGrantHomeHover(boolean alive, boolean creative, boolean spectator,
                                               boolean authorizedHome) {
        return alive && !creative && !spectator && authorizedHome;
    }

    /** 兼容旧 5 参纯判定调用（忽略外部飞行占位，确保家园悬停与魔能之翼独立共存）。 */
    public static boolean shouldGrantHomeHover(boolean alive, boolean creative, boolean spectator,
                                               boolean authorizedHome, boolean hasOtherGrant) {
        return shouldGrantHomeHover(alive, creative, spectator, authorizedHome);
    }

    public static void refreshHomeHover(ServerPlayer player) {
        if (player == null || player.level().isClientSide) return;
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) return;
        boolean shouldGrant = shouldGrantHomeHover(
                player.isAlive(),
                player.isCreative(),
                player.isSpectator(),
                isInAuthorizedHome(player));
        boolean currentlyGranted = flight.hasModifier(HOME_CREATOR_FLIGHT_ID);
        if (shouldGrant && !currentlyGranted) {
            flight.addTransientModifier(new AttributeModifier(HOME_CREATOR_FLIGHT_ID, 1.0D,
                    AttributeModifier.Operation.ADD_VALUE));
        } else if (!shouldGrant && currentlyGranted) {
            flight.removeModifier(HOME_CREATOR_FLIGHT_ID);
            stopUnsupportedFlight(player);
        }
    }

    public static void release(Player player) {
        if (player == null) return;
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight != null && flight.hasModifier(HOME_CREATOR_FLIGHT_ID)) {
            flight.removeModifier(HOME_CREATOR_FLIGHT_ID);
            stopUnsupportedFlight(player);
        }
    }

    /** 清理旧开发存档遗留在玩家实体上的 {@code arsenalgraft:will_*} 瞬态/历史修饰符。 */
    public static void cleanupLegacyWillModifiers(Player player) {
        if (player == null) return;
        boolean removedFlight = false;
        for (Holder<Attribute> attribute : LEGACY_CLEANUP_ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) continue;
            List<ResourceLocation> staleIds = new ArrayList<>();
            for (AttributeModifier modifier : instance.getModifiers()) {
                ResourceLocation id = modifier.id();
                if (ArsenalGraft.MODID.equals(id.getNamespace()) && id.getPath().startsWith("will_")) {
                    staleIds.add(id);
                }
            }
            for (ResourceLocation id : staleIds) {
                instance.removeModifier(id);
                if (attribute.equals(NeoForgeMod.CREATIVE_FLIGHT)) {
                    removedFlight = true;
                }
            }
        }
        if (removedFlight) {
            stopUnsupportedFlight(player);
        }
    }

    private static void stopUnsupportedFlight(Player player) {
        if (!player.mayFly() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cleanupLegacyWillModifiers(player);
            refreshHomeHover(player);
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
            refreshHomeHover(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cleanupLegacyWillModifiers(player);
            refreshHomeHover(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshHomeHover(player);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            release(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInAuthorizedHome(player)) {
            event.setDistance(0.0F);
            event.setDamageMultiplier(0.0F);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            refreshHomeHover(player);
        }
    }
}
