package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

@OnlyIn(Dist.CLIENT)
public final class MechanicalArmDebug {
    private static boolean enabled = Boolean.getBoolean("arsenalgraft.mechanicalArmDebug");
    private static boolean axes = Boolean.parseBoolean(
            System.getProperty("arsenalgraft.mechanicalArmDebugAxes", "true"));
    private static int armCount = clampInt(
            Integer.getInteger("arsenalgraft.mechanicalArmDebugArms", 4), 1, 6);
    private static float swing = clampFloat(
            parseFloatProperty("arsenalgraft.mechanicalArmDebugSwing", 0.40f),
            0.0f, 1.0f);
    private static float deploy = 1.0f;

    private MechanicalArmDebug() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean axes() {
        return axes;
    }

    public static void setAxes(boolean value) {
        axes = value;
    }

    public static int armCount() {
        return armCount;
    }

    public static void setArmCount(int value) {
        armCount = clampInt(value, 1, 6);
    }

    public static float deploy() {
        return deploy;
    }

    public static void setDeploy(float value) {
        deploy = clampFloat(value, 0.0f, 1.0f);
    }

    public static void setDeploy(double value) {
        setDeploy((float) value);
    }

    public static float swing() {
        return swing;
    }

    public static void setSwing(float value) {
        swing = clampFloat(value, 0.0f, 1.0f);
    }

    public static void setSwing(double value) {
        setSwing((float) value);
    }

    public static float deployProgress(float normalProgress) {
        return enabled ? deploy : normalProgress;
    }

    public static float swingProgress(float normalProgress) {
        return enabled ? swing : normalProgress;
    }

    public static List<ItemStack> previewWeapons() {
        // Representative weapon cycle for checking symmetric, asymmetric, tool, and block grips.
        ItemStack[] cycle = {
                new ItemStack(Items.TRIDENT),
                new ItemStack(Items.DIAMOND_SWORD),
                new ItemStack(Items.IRON_AXE),
                new ItemStack(Items.DIAMOND_PICKAXE),
                new ItemStack(Items.STONE),
                new ItemStack(Items.NETHERITE_SWORD),
        };
        List<ItemStack> weapons = new ArrayList<>(armCount);
        for (int i = 0; i < armCount; i++) {
            weapons.add(cycle[i % cycle.length].copy());
        }
        return weapons;
    }

    static void renderBodyAxes(PoseStack poseStack, MultiBufferSource buffer) {
        if (!enabled || !axes) {
            return;
        }

        VertexConsumer consumer = buffer.getBuffer(RenderType.lines());
        drawAxis(poseStack, consumer, new Vector3f(0.0f, 0.0f, 0.0f),
                new Vector3f(0.55f, 0.0f, 0.0f), 1.0f, 0.05f, 0.05f);
        drawAxis(poseStack, consumer, new Vector3f(0.0f, 0.0f, 0.0f),
                new Vector3f(0.0f, 0.55f, 0.0f), 0.05f, 1.0f, 0.05f);
        drawAxis(poseStack, consumer, new Vector3f(0.0f, 0.0f, 0.0f),
                new Vector3f(0.0f, 0.0f, -0.55f), 0.10f, 0.30f, 1.0f);
    }

    private static void drawAxis(PoseStack poseStack, VertexConsumer consumer,
                                 Vector3f from, Vector3f to, float r, float g, float b) {
        Matrix4f matrix = poseStack.last().pose();
        Vector3f normal = new Vector3f(to).sub(from).normalize();
        consumer.addVertex(matrix, from.x, from.y, from.z)
                .setColor(r, g, b, 1.0f)
                .setNormal(normal.x, normal.y, normal.z);
        consumer.addVertex(matrix, to.x, to.y, to.z)
                .setColor(r, g, b, 1.0f)
                .setNormal(normal.x, normal.y, normal.z);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float parseFloatProperty(String key, float fallback) {
        try {
            return Float.parseFloat(System.getProperty(key, Float.toString(fallback)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
