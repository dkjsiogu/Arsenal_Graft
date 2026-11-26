package com.arsenalgraft.body.organ;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** 身体信号流水线中单个器官行为接口。 */
public interface OrganBehavior {

    @Nonnull
    BodyTickPhase phase();

    default int priority() {
        return 0;
    }

    @Nullable
    default ResourceLocation behaviorId() {
        return null;
    }

    boolean matches(@Nonnull BodyContext context);

    void tick(@Nonnull BodyContext context);
}
