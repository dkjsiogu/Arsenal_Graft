package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;

/** SENSE：封地肋膜把玩家重生点附近的区域封成身体领地,远离或跨维度时解除封地。 */
public final class TerritoryPleuraBehavior implements OrganBehavior {

    private static final String SOURCE = "territory_pleura";
    private static final double TERRITORY_RADIUS = 32.0D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 24;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.SEALED_TERRAIN);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        BlockPos respawn = context.player().getRespawnPosition();
        if (respawn == null) {
            network.clear(BodySignal.SEALED_TERRAIN);
            return;
        }
        double distance = distanceToRespawn(context, respawn);
        if (distance >= TERRITORY_RADIUS) {
            network.clear(BodySignal.SEALED_TERRAIN);
            return;
        }
        double strength = territoryStrength(distance);
        network.setState(BodySignal.SEALED_TERRAIN, strength, SOURCE, subjectFor(context, respawn));
        network.pulse(BodySignal.SUPPRESSION, Math.max(0.1D, strength), SOURCE, null);
    }

    static double distanceToRespawn(BodyContext context, BlockPos respawn) {
        if (!context.player().getRespawnDimension().location()
                .equals(context.player().level().dimension().location())) {
            return TERRITORY_RADIUS;
        }
        return Math.sqrt(context.player().distanceToSqr(Vec3.atCenterOf(respawn)));
    }

    static double territoryStrength(double distance) {
        return Math.max(0.0D, 1.0D - distance / TERRITORY_RADIUS);
    }

    static String subjectFor(BodyContext context, BlockPos respawn) {
        return context.player().level().dimension().location().toString()
                + ":" + respawn.getX() + "," + respawn.getY() + "," + respawn.getZ();
    }
}
