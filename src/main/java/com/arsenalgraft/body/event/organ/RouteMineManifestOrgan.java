package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;

/**
 * Framework base for one route's MINE manifestation. A route levels a mountain its own way; this
 * base owns everything they share (contract gate, radius scaling, batched demolition) so a new
 * route only fills in three things:
 *
 * <ol>
 *   <li>{@link #currencySignal()} — the route intensity currency. It gates the organ (only bodies
 *       whose installed profile outputs this signal manifest) and scales the crater radius.</li>
 *   <li>{@link #demolitionMode()} — {@code DROP} (loot piles at the crater) or {@code CONSUME}
 *       (loot discarded; you mint your own result in {@link #onManifested}).</li>
 *   <li>{@link #onManifested} — what the route gains (currency) and pays (cost), plus any item it
 *       mints. Called on the server thread once the whole volume is levelled.</li>
 * </ol>
 *
 * Register the subclass in {@code BodyEventOrgans.bootstrap()}. See {@code MechanicalSmashMineOrgan}
 * for the smallest worked example.
 */
public abstract class RouteMineManifestOrgan implements BodyEventOrgan {

    /** Route intensity currency: gates this organ and scales the radius. */
    protected abstract BodySignal currencySignal();

    /** How loot is handled: DROP at the crater, or CONSUME (mint your own result). */
    protected abstract TerrainDemolisher.Mode demolitionMode();

    /**
     * Called after the sphere is fully levelled. Emit the route's currency gain and cost here, and
     * mint any item (e.g. the magic compressed structure).
     *
     * @param blocks number of solid blocks actually removed.
     * @param radius the sphere radius used.
     */
    protected abstract void onManifested(ServerPlayer player, int blocks, int radius, BodySignalNetwork network);

    /** Override to change the crater size band. */
    protected int baseRadius() {
        return (int) MineTuning.baseRadius();
    }

    protected int maxRadius() {
        return (int) MineTuning.maxRadius();
    }

    @Nonnull
    @Override
    public final BodyEventType eventType() {
        return BodyEventType.MINE;
    }

    @Nonnull
    @Override
    public final BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return context.player() != null && event.origin() != null
                && PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), currencySignal());
    }

    @Override
    public final void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) {
            return;
        }
        double currency = context.network().read(currencySignal())
                .map(BodySignalValue::strength).orElse(0.0);
        int radius = baseRadius() + Math.min(maxRadius() - baseRadius(),
                (int) (currency / MineTuning.currencyPerRadius()));
        TerrainDemolisher.demolishSphere(player.serverLevel(), player, origin, radius, demolitionMode(),
                (finisher, blocks) -> {
                    if (blocks > 0) {
                        onManifested(finisher, blocks, radius, PlayerBodySignalRuntime.network(finisher));
                    }
                });
    }
}
