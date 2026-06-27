package com.arsenalgraft.skill;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;

import javax.annotation.Nonnull;

import static org.junit.jupiter.api.Assertions.assertFalse;

class SkillRegistryTest {

    @Test
    @SuppressWarnings("ConstantConditions")
    void executeSkillReturnsFalseWhenCanActivateThrows() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "throwing_can_activate");
        SkillRegistry.register(new ThrowingSkill(id, true));

        assertFalse(SkillRegistry.executeSkill(null, id));
    }

    @Test
    @SuppressWarnings("ConstantConditions")
    void executeSkillReturnsFalseWhenExecuteThrows() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "throwing_execute");
        SkillRegistry.register(new ThrowingSkill(id, false));

        assertFalse(SkillRegistry.executeSkill(null, id));
    }

    private record ThrowingSkill(ResourceLocation id, boolean throwInCanActivate) implements ISkill {
        @Override
        @Nonnull
        public ResourceLocation getId() {
            return id;
        }

        @Override
        public boolean canActivate(@Nonnull ServerPlayer player) {
            if (throwInCanActivate) {
                throw new IllegalStateException("canActivate failed");
            }
            return true;
        }

        @Override
        public boolean execute(@Nonnull ServerPlayer player) {
            throw new IllegalStateException("execute failed");
        }
    }
}
