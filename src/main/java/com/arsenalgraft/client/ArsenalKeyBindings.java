package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import org.lwjgl.glfw.GLFW;

public class ArsenalKeyBindings {

    public static final KeyMapping OPEN_MODIFICATIONS = new KeyMapping(
            "key.arsenalgraft.open_modifications",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping CAST_VOID_ASPECT = new KeyMapping(
            "key.arsenalgraft.cast_void_aspect",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping CAST_VOID_ASPECT_ALT = new KeyMapping(
            "key.arsenalgraft.cast_void_aspect_alt",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping VOID_ASPECT_PREVIOUS = new KeyMapping(
            "key.arsenalgraft.void_aspect_previous",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_BRACKET,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping VOID_ASPECT_NEXT = new KeyMapping(
            "key.arsenalgraft.void_aspect_next",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_BRACKET,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping COMBAT_MODE = new KeyMapping(
            "key.arsenalgraft.combat_mode",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping TARGET_SCOPE = new KeyMapping(
            "key.arsenalgraft.target_scope",
            KeyConflictContext.IN_GAME,
            KeyModifier.CONTROL,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping MECHANICAL_ARM_DEBUG = new KeyMapping(
            "key.arsenalgraft.mechanical_arm_debug",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F8,
            "key.categories.arsenalgraft"
    );

    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_MODIFICATIONS);
        if (ModList.get().isLoaded("irons_spellbooks")) {
            event.register(CAST_VOID_ASPECT);
            event.register(CAST_VOID_ASPECT_ALT);
            event.register(VOID_ASPECT_PREVIOUS);
            event.register(VOID_ASPECT_NEXT);
        }
        event.register(COMBAT_MODE);
        event.register(TARGET_SCOPE);
        if (!FMLEnvironment.production) {
            event.register(MECHANICAL_ARM_DEBUG);
        }
        ArsenalGraft.LOGGER.info("Arsenal key bindings registered");
    }
}
