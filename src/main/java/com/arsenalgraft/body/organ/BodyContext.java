package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.InstalledRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;

/** Inputs of one body signal tick; player/body are null for detached hosts and unit tests. */
public final class BodyContext {
    private final BodySignalNetwork network;
    private final Collection<ModificationBodyProfile> profiles;
    private final BodyHostProfile host;
    private final ServerPlayer player;
    private final LivingEntity body;
    private final long gameTime;
    private List<BodyRule> rules;

    public BodyContext(@Nonnull BodySignalNetwork network, @Nonnull Collection<ModificationBodyProfile> profiles,
                       @Nonnull BodyHostProfile host, @Nullable ServerPlayer player, @Nullable LivingEntity body,
                       long gameTime) {
        this.network = network;
        this.profiles = profiles;
        this.host = host;
        this.player = player;
        this.body = body;
        this.gameTime = gameTime;
    }

    @Nonnull public BodySignalNetwork network() { return network; }
    @Nonnull public Collection<ModificationBodyProfile> profiles() { return profiles; }
    @Nonnull public BodyHostProfile host() { return host; }
    @Nullable public ServerPlayer player() { return player; }
    @Nullable public LivingEntity body() { return body; }
    public long gameTime() { return gameTime; }

    public List<BodyRule> rules() {
        if (rules == null) rules = InstalledRules.forContext(this);
        return rules;
    }

    @Nonnull
    public static BodyContext detached(@Nonnull BodySignalNetwork network,
                                       @Nonnull Collection<ModificationBodyProfile> profiles) {
        return new BodyContext(network, profiles, BodyHostProfile.PLAYER, null, null, 0L);
    }
}
