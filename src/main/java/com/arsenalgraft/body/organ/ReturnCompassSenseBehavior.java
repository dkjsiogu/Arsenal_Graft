package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;

/** SENSE：返途罗盘心记录最近一次濒死位置，重回危险区时提高危险记忆强度。 */
public final class ReturnCompassSenseBehavior implements OrganBehavior {

    private static final String SOURCE = "return_compass";
    private static final double DANGER_THRESHOLD = 0.2D;
    private static final double DANGER_CLOSE = 1.0D;
    private static final double DANGER_FAR = 0.3D;
    private static final int DANGER_RADIUS = 8;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 25;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 声明输出 danger_memory。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.DANGER_MEMORY);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        BodySignalNetwork network = context.network();
        double hpRatio = player.getHealth() / player.getMaxHealth();
        if (hpRatio <= DANGER_THRESHOLD) {
            network.setState(BodySignal.DANGER_MEMORY, DANGER_CLOSE, SOURCE, subjectFor(player));
            return;
        }
        Optional<BodySignalValue> memory = network.read(BodySignal.DANGER_MEMORY);
        if (memory.isEmpty()) {
            return;
        }
        double strength = nearMemory(player, memory.get().subject())
                ? DANGER_CLOSE : DANGER_FAR;
        network.setState(BodySignal.DANGER_MEMORY, strength, SOURCE, memory.get().subject());
    }

    private static String subjectFor(ServerPlayer player) {
        return player.level().dimension().location().toString()
                + ":" + player.getBlockX() + "," + player.getBlockY() + "," + player.getBlockZ();
    }

    private static boolean nearMemory(ServerPlayer player, String subject) {
        if (subject == null) {
            return false;
        }
        int sep = subject.indexOf(':');
        if (sep < 0) {
            return false;
        }
        String dim = subject.substring(0, sep);
        if (!dim.equals(player.level().dimension().location().toString())) {
            return false;
        }
        String[] parts = subject.substring(sep + 1).split(",");
        if (parts.length != 3) {
            return false;
        }
        try {
            double dx = player.getX() - Double.parseDouble(parts[0].trim());
            double dy = player.getY() - Double.parseDouble(parts[1].trim());
            double dz = player.getZ() - Double.parseDouble(parts[2].trim());
            return dx * dx + dy * dy + dz * dz <= (double) DANGER_RADIUS * DANGER_RADIUS;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
