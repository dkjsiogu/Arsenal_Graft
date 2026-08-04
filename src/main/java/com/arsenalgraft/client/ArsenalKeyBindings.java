package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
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

    /** 激活技能装配槽 1(LoadoutPanel 绑定)。 */
    public static final KeyMapping ACTIVATE_SKILL_1 = new KeyMapping(
            "key.arsenalgraft.activate_skill_1",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.arsenalgraft"
    );

    /** 激活技能装配槽 2(LoadoutPanel 绑定)。 */
    public static final KeyMapping ACTIVATE_SKILL_2 = new KeyMapping(
            "key.arsenalgraft.activate_skill_2",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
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
        event.register(CAST_VOID_ASPECT);
        event.register(CAST_VOID_ASPECT_ALT);
        event.register(VOID_ASPECT_PREVIOUS);
        event.register(VOID_ASPECT_NEXT);
        event.register(COMBAT_MODE);
        event.register(ACTIVATE_SKILL_1);
        event.register(ACTIVATE_SKILL_2);
        event.register(MECHANICAL_ARM_DEBUG);
        ArsenalGraft.LOGGER.info("Arsenal key bindings registered");
    }
}
