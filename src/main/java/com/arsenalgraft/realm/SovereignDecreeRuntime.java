package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.realm.SovereignDecree.Decree;
import com.arsenalgraft.realm.SovereignDecree.GravityMode;
import com.arsenalgraft.realm.SovereignDecree.SkyMode;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 维度主权法令运行时：绝不篡改持久化 GameRules，仅在 ServerTickEvent.Post 轻量维持天象/天气
 * （保留当前世界天数），并使用具名瞬态修饰符维持微重力/疾风步态；巨构镇守开战期间自动挂起净土。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class SovereignDecreeRuntime {

    public static final ResourceLocation LOW_GRAVITY_ID = id("decree_low_gravity");
    public static final ResourceLocation LOW_GRAVITY_FALL_ID = id("decree_low_gravity_fall");
    public static final ResourceLocation STRIDER_SPEED_ID = id("decree_strider");
    public static final long DECREE_COOLDOWN_TICKS = 40L;
    private static final double SANCTUARY_RANGE_SQR = 96.0D * 96.0D;
    private static final Map<UUID, Long> DECREE_READY = new ConcurrentHashMap<>();

    static {
        PlayerCleanupRegistry.register("SovereignDecreeRuntime", DECREE_READY::remove);
    }

    private SovereignDecreeRuntime() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }

    public static boolean canIssue(ServerPlayer player) {
        if (player == null) return false;
        MinecraftServer server = player.server;
        ResourceLocation dimId = player.level().dimension().location();
        RealmRecord record = RealmSavedData.get(server).get(dimId);
        RealmRecord.Kind realmKind = record == null ? null : record.kind();
        boolean mayBuildRealm = record != null && record.mayBuild(player.getUUID());
        boolean singleplayer = server.isSingleplayer() && server.getPlayerCount() <= 1;
        DimensionConquest conquest = ConquestSavedData.get(server).known(dimId);
        boolean soleOwner = conquest != null && conquest.soleOwner(player.getUUID());
        int stage = conquest == null ? 0 : conquest.stage();
        return SovereignDecree.canIssueInDimension(
                player.isAlive(), player.isSpectator(), player.isCreative(),
                realmKind, mayBuildRealm, singleplayer, soleOwner, stage);
    }

    public static boolean applyDecree(ServerPlayer player, Decree next) {
        if (player == null || next == null || !player.isAlive() || player.isSpectator()) return false;
        if (!canIssue(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.decree.denied")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Long readyAt = DECREE_READY.get(player.getUUID());
        if (readyAt != null && now < readyAt) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.will_world.cooldown")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        DECREE_READY.put(player.getUUID(), now + DECREE_COOLDOWN_TICKS);
        ResourceLocation dimId = level.dimension().location();
        ConquestSavedData data = ConquestSavedData.get(player.server);
        data.setDecree(dimId, next);

        applySkyInstant(level, next.sky());
        for (ServerPlayer peer : level.players()) {
            applyGravityModifiers(peer, next.gravity());
        }

        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                player.getX(), player.getY() + 0.5D, player.getZ(),
                0.0F, 1.0F, 0.0F, 6.0F, 1.0F,
                next.sanctuary() ? 0xFFE07A : 0x5CE6F5, 2, 30);
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_RESONATE,
                SoundSource.PLAYERS, 0.7F, 1.15F);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.decree.updated",
                Component.translatable(next.sky().translationKey()),
                Component.translatable(next.gravity().translationKey()),
                Component.translatable(next.sanctuary()
                        ? "gui.arsenalgraft.decree.sanctuary_on"
                        : "gui.arsenalgraft.decree.sanctuary_off"))
                .withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    public static void clearModifiers(Player player) {
        if (player == null) return;
        remove(player.getAttribute(Attributes.GRAVITY), LOW_GRAVITY_ID);
        remove(player.getAttribute(Attributes.SAFE_FALL_DISTANCE), LOW_GRAVITY_FALL_ID);
        remove(player.getAttribute(Attributes.MOVEMENT_SPEED), STRIDER_SPEED_ID);
    }

    private static void applyGravityModifiers(ServerPlayer player, GravityMode mode) {
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        AttributeInstance safeFall = player.getAttribute(Attributes.SAFE_FALL_DISTANCE);
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        remove(gravity, LOW_GRAVITY_ID);
        remove(safeFall, LOW_GRAVITY_FALL_ID);
        remove(speed, STRIDER_SPEED_ID);
        if (mode == GravityMode.LOW_GRAVITY) {
            if (gravity != null) {
                gravity.addTransientModifier(new AttributeModifier(LOW_GRAVITY_ID, -0.45D,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            if (safeFall != null) {
                safeFall.addTransientModifier(new AttributeModifier(LOW_GRAVITY_FALL_ID, 8.0D,
                        AttributeModifier.Operation.ADD_VALUE));
            }
        } else if (mode == GravityMode.STRIDER && speed != null) {
            speed.addTransientModifier(new AttributeModifier(STRIDER_SPEED_ID, 0.25D,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** 保留当前世界天数（绝不把 Day 42 清零成 Day 0）。 */
    public static long preserveDayTime(long currentDayTime, long targetTimeOfDay) {
        long safeCurrent = Math.max(0L, currentDayTime);
        return (safeCurrent / 24000L) * 24000L + targetTimeOfDay;
    }

    private static void applySkyInstant(ServerLevel level, SkyMode sky) {
        switch (sky) {
            case ETERNAL_DAY -> {
                long dayTime = level.getDayTime();
                long dayMod = dayTime % 24000L;
                if (dayMod < 5500L || dayMod > 6500L) {
                    level.setDayTime(preserveDayTime(dayTime, 6000L));
                }
                if (level.isRaining() || level.isThundering()) {
                    level.setWeatherParameters(6000, 0, false, false);
                }
            }
            case ETERNAL_NIGHT -> {
                long dayTime = level.getDayTime();
                long dayMod = dayTime % 24000L;
                if (dayMod < 17500L || dayMod > 18500L) {
                    level.setDayTime(preserveDayTime(dayTime, 18000L));
                }
            }
            case CLEAR -> {
                if (level.isRaining() || level.isThundering()) {
                    level.setWeatherParameters(6000, 0, false, false);
                }
            }
            case STORM -> {
                if (!level.isThundering()) {
                    level.setWeatherParameters(0, 6000, true, true);
                }
            }
            case NATURAL -> {}
        }
    }

    private static boolean isBattleActiveIn(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (ConquestRuntime.battle(player.getUUID()) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean withinSanctuaryPlayer(ServerLevel level, double x, double y, double z) {
        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - x;
            double dy = player.getY() - y;
            double dz = player.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= SANCTUARY_RANGE_SQR) {
                return true;
            }
        }
        return false;
    }

    private static void remove(AttributeInstance instance, ResourceLocation id) {
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        ConquestSavedData data = ConquestSavedData.get(server);
        for (ServerLevel level : server.getAllLevels()) {
            if (level.players().isEmpty()) continue;
            Decree decree = data.decree(level.dimension().location());
            if (decree.sky() != SkyMode.NATURAL) {
                applySkyInstant(level, decree.sky());
            }
            for (ServerPlayer player : level.players()) {
                applyGravityModifiers(player, decree.gravity());
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Decree decree = ConquestSavedData.get(player.server).decree(player.level().dimension().location());
            applyGravityModifiers(player, decree.gravity());
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Decree decree = ConquestSavedData.get(player.server).decree(player.level().dimension().location());
            applyGravityModifiers(player, decree.gravity());
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Decree decree = ConquestSavedData.get(player.server).decree(player.level().dimension().location());
            applyGravityModifiers(player, decree.gravity());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearModifiers(player);
        }
    }

    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var entity = event.getEntity();
        if (!(entity instanceof Creeper || entity instanceof EnderMan || entity instanceof Ghast)) return;
        Decree decree = ConquestSavedData.get(level.getServer()).decree(level.dimension().location());
        if (!decree.sanctuary() || isBattleActiveIn(level)) return;
        if (withinSanctuaryPlayer(level, entity.getX(), entity.getY(), entity.getZ())) {
            event.setCanGrief(false);
        }
    }

    @SubscribeEvent
    public static void onNaturalSpawn(FinalizeSpawnEvent event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var entity = event.getEntity();
        if (!(entity instanceof Enemy || entity instanceof Phantom)) return;
        Decree decree = ConquestSavedData.get(level.getServer()).decree(level.dimension().location());
        if (!decree.sanctuary() || isBattleActiveIn(level)) return;
        if (withinSanctuaryPlayer(level, event.getX(), event.getY(), event.getZ())) {
            event.setSpawnCancelled(true);
        }
    }
}
