package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;

/** Inputs of one body signal tick; player/body are null for detached hosts and unit tests. */
public record BodyContext(
        @Nonnull BodySignalNetwork network,
        @Nonnull Collection<ModificationBodyProfile> profiles,
        @Nonnull BodyHostProfile host,
        @Nullable ServerPlayer player,
        @Nullable LivingEntity body,
        long gameTime
) {

    @Nonnull
    public static BodyContext detached(@Nonnull BodySignalNetwork network,
                                       @Nonnull Collection<ModificationBodyProfile> profiles) {
        return new BodyContext(network, profiles, BodyHostProfile.PLAYER, null, null, 0L);
    }
}
