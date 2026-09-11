package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalTuning;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

/** Runs one body's signal tick: behavior phases in fixed order, then the decay tail. */
public final class BodyTickPipeline {
    private static final Map<Class<?>, Long> LAST_FAILURE_LOG = new ConcurrentHashMap<>();
    private static final long FAILURE_LOG_INTERVAL = TimeUnit.SECONDS.toNanos(30);

    private BodyTickPipeline() {}

    /**
     * Advances all online players' body signal networks once per server tick.
     *
     * @param server Active server.
     */
    public static void tickAllPlayers(@Nonnull MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickBody(contextFor(player));
        }
    }

    /**
     * Runs the six-phase pipeline against one body context.
     *
     * @param context Inputs of this body tick.
     */
    public static void tickBody(@Nonnull BodyContext context) {
        context.network().setHeatCapacity(com.arsenalgraft.rift.conquest.WorldPartBenefits.engine(context.body()));
        try {
            for (BodyTickPhase phase : BodyTickPhase.values()) {
                if (phase == BodyTickPhase.DECAY) {
                    break;
                }
                tickPhase(context, phase);
            }
        } finally {
            decayBody(context);
        }
    }

    public static int tickPhases(@Nonnull BodyContext context, @Nonnull BodyTickPhase... phases) {
        int ran = 0;
        for (BodyTickPhase phase : phases) {
            ran += tickPhase(context, phase);
        }
        return ran;
    }

    public static int tickPhase(@Nonnull BodyContext context, @Nonnull BodyTickPhase phase) {
        if (phase == BodyTickPhase.DECAY) {
            throw new IllegalArgumentException("DECAY is the fixed pipeline tail; call decayBody instead");
        }
        int ran = 0;
        for (OrganBehavior behavior : BodyOrganRegistry.forPhase(phase)) {
            try {
                if (behavior.matches(context)) {
                    behavior.tick(context);
                    ran++;
                }
            } catch (RuntimeException failure) {
                long now = System.nanoTime();
                Long previous = LAST_FAILURE_LOG.get(behavior.getClass());
                if (previous == null || now - previous >= FAILURE_LOG_INTERVAL) {
                    LAST_FAILURE_LOG.put(behavior.getClass(), now);
                    ArsenalGraft.LOGGER.error("身体器官 {} 在 {} 阶段失败，继续其他器官（同类日志限流 30 秒）",
                            behavior.getClass().getName(), phase, failure);
                }
            }
        }
        return ran;
    }

    @Nonnull
    public static BodyContext contextFor(@Nonnull ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return new BodyContext(
                PlayerBodySignalRuntime.network(player),
                PlayerBodySignalRuntime.activeProfiles(player),
                data.selectedBodyHostProfile(),
                player,
                player,
                player.serverLevel().getGameTime());
    }

    @Nonnull
    public static BodyContext contextForHost(@Nonnull BodySignalNetwork network,
                                             @Nonnull Collection<ModificationBodyProfile> profiles,
                                             @Nonnull BodyHostProfile host,
                                             @Nullable LivingEntity body,
                                             long gameTime) {
        return new BodyContext(network, profiles, host, null, body, gameTime);
    }

    public static void decayBody(@Nonnull BodyContext context) {
        context.network().endTick(decayFor(context));
    }

    /** Decay-rate resolver for the pipeline tail; later phases hook stance modulation here. */
    @Nonnull
    static ToDoubleFunction<BodySignal> decayFor(@Nonnull BodyContext context) {
        return BodySignalTuning.decayFunction();
    }
}
