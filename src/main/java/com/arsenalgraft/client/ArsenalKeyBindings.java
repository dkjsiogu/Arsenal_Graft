package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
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
            GLFW.GLFW_KEY_Z,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping ACTIVE_SKILL_SLOT_3 = new KeyMapping(
            "key.arsenalgraft.cast_slot_2",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping ACTIVE_SKILL_SLOT_4 = new KeyMapping(
            "key.arsenalgraft.cast_slot_3",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.arsenalgraft"
    );

    public static final KeyMapping ACTIVE_SKILL_WHEEL = new KeyMapping(
            "key.arsenalgraft.radial_wheel",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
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

    public static KeyMapping quickSlotKey(int slot) {
        return switch (slot) {
            case 1 -> CAST_VOID_ASPECT_ALT;
            case 2 -> ACTIVE_SKILL_SLOT_3;
            case 3 -> ACTIVE_SKILL_SLOT_4;
            default -> CAST_VOID_ASPECT;
        };
    }

    public static String shortKeyLabel(KeyMapping key) {
        if (key == null || key.isUnbound()) return "-";
        String raw = key.getTranslatedKeyMessage().getString().trim();
        return raw.length() <= 3 ? raw.toUpperCase(java.util.Locale.ROOT) : raw.substring(0, 3).toUpperCase(java.util.Locale.ROOT);
    }

    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_MODIFICATIONS);
        // 统一主动技能（4 快捷槽 + 转轮 + 原生术式/虚相法术书）共用注册入口。
        event.register(CAST_VOID_ASPECT);
        event.register(CAST_VOID_ASPECT_ALT);
        event.register(ACTIVE_SKILL_SLOT_3);
        event.register(ACTIVE_SKILL_SLOT_4);
        event.register(ACTIVE_SKILL_WHEEL);
        event.register(VOID_ASPECT_PREVIOUS);
        event.register(VOID_ASPECT_NEXT);
        event.register(COMBAT_MODE);
        event.register(TARGET_SCOPE);
        if (!FMLEnvironment.production) {
            event.register(MECHANICAL_ARM_DEBUG);
        }
        ArsenalGraft.LOGGER.info("Arsenal key bindings registered");
    }
}
