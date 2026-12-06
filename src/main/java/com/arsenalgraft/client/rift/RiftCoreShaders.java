package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.function.Supplier;

/** 镇守核心双着色器管线：无光自发光 core_emissive + 微凹凸/金属/湿润清漆/双点光源回光核心实体着色器 core_pbr。 */
public final class RiftCoreShaders {
    private static ShaderInstance emissive;
    private static ShaderInstance pbr;

    // 当前正在渲染核心的材质与内部双点光源参数（单线程客户端渲染上下文）
    private static final float[] MAT = {0.72F, 42.0F, 0.40F, 2.2F};
    private static final float[] EXTRA = {0.0F, 0.35F, 0.38F, 0.0F};
    private static final float[] RIM = {0.58F, 0.72F, 0.90F, 1.0F};
    private static final float[] LIGHT0_POS = {0.0F, 0.0F, 0.0F, 8.0F};
    private static final float[] LIGHT0_COL = {0.0F, 0.0F, 0.0F, 0.0F};
    private static final float[] LIGHT1_POS = {0.0F, 0.0F, 0.0F, 8.0F};
    private static final float[] LIGHT1_COL = {0.0F, 0.0F, 0.0F, 0.0F};

    public enum MaterialProfile {
        /** 机械锻铁/黄铜：原版 MC 光照基底 + 极克制哑光金属微辉 + 熔炉/钻坑暖橙回光 */
        MECHANICAL(0.28F, 18.0F, 0.0F, 0.0F, 0.0F, 0.68F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F),
        /** 暗黑血肉：纯原版哑光血肉光照 + 心脏/脊裂深暗红琥珀内透回光（零塑料反光！） */
        FLESH(0.0F, 16.0F, 0.0F, 0.0F, 1.0F, 0.52F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F),
        /** 奥术黑曜石：原版黑曜石光照 + 星核/冠冕蓝紫回光 + 雕刻符文微亮 */
        MAGIC(0.18F, 24.0F, 0.0F, 0.0F, 2.0F, 0.72F, 0.0F, 0.62F, 0.0F, 0.0F, 0.0F);

        final float metallic, shininess, rimStrength, bumpStrength;
        final float mode, clearcoat, aoStrength, special;
        final float rimR, rimG, rimB;

        MaterialProfile(float metallic, float shininess, float rimStrength, float bumpStrength,
                        float mode, float clearcoat, float aoStrength, float special,
                        float rimR, float rimG, float rimB) {
            this.metallic = metallic;
            this.shininess = shininess;
            this.rimStrength = rimStrength;
            this.bumpStrength = bumpStrength;
            this.mode = mode;
            this.clearcoat = clearcoat;
            this.aoStrength = aoStrength;
            this.special = special;
            this.rimR = rimR;
            this.rimG = rimG;
            this.rimB = rimB;
        }
    }

    private RiftCoreShaders() {}

    public static Supplier<ShaderInstance> emissive() {
        return () -> emissive != null ? emissive : GameRenderer.getRendertypeEntityTranslucentEmissiveShader();
    }

    public static Supplier<ShaderInstance> pbr() {
        return () -> pbr != null ? pbr : GameRenderer.getRendertypeEntitySolidShader();
    }

    public static boolean isPbrReady() {
        return pbr != null;
    }

    public static void configureCoreLighting(MaterialProfile profile,
                                             Vector3f light0Pos, float light0Radius, float r0, float g0, float b0,
                                             Vector3f light1Pos, float light1Radius, float r1, float g1, float b1) {
        MAT[0] = profile.metallic;
        MAT[1] = profile.shininess;
        MAT[2] = profile.rimStrength;
        MAT[3] = profile.bumpStrength;
        EXTRA[0] = profile.mode;
        EXTRA[1] = profile.clearcoat;
        EXTRA[2] = profile.aoStrength;
        EXTRA[3] = profile.special;
        RIM[0] = profile.rimR;
        RIM[1] = profile.rimG;
        RIM[2] = profile.rimB;
        RIM[3] = 1.0F;
        if (light0Pos != null) {
            LIGHT0_POS[0] = light0Pos.x;
            LIGHT0_POS[1] = light0Pos.y;
            LIGHT0_POS[2] = light0Pos.z;
            LIGHT0_POS[3] = Math.max(0.5F, light0Radius);
            LIGHT0_COL[0] = r0;
            LIGHT0_COL[1] = g0;
            LIGHT0_COL[2] = b0;
            LIGHT0_COL[3] = 1.0F;
        } else {
            LIGHT0_COL[3] = 0.0F;
        }
        if (light1Pos != null) {
            LIGHT1_POS[0] = light1Pos.x;
            LIGHT1_POS[1] = light1Pos.y;
            LIGHT1_POS[2] = light1Pos.z;
            LIGHT1_POS[3] = Math.max(0.5F, light1Radius);
            LIGHT1_COL[0] = r1;
            LIGHT1_COL[1] = g1;
            LIGHT1_COL[2] = b1;
            LIGHT1_COL[3] = 1.0F;
        } else {
            LIGHT1_COL[3] = 0.0F;
        }
        applyPbrUniforms();
    }

    public static void applyPbrUniforms() {
        ShaderInstance shader = pbr;
        if (shader == null) return;
        setVec4(shader, "CoreMaterial", MAT);
        setVec4(shader, "CoreExtra", EXTRA);
        setVec4(shader, "CoreRimColor", RIM);
        setVec4(shader, "CoreLight0Pos", LIGHT0_POS);
        setVec4(shader, "CoreLight0Col", LIGHT0_COL);
        setVec4(shader, "CoreLight1Pos", LIGHT1_POS);
        setVec4(shader, "CoreLight1Col", LIGHT1_COL);
    }

    private static void setVec4(ShaderInstance shader, String name, float[] v) {
        Uniform uniform = shader.getUniform(name);
        if (uniform != null) {
            uniform.set(v[0], v[1], v[2], v[3]);
        }
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "core_emissive"),
                    DefaultVertexFormat.NEW_ENTITY), shader -> emissive = shader);
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "core_pbr"),
                    DefaultVertexFormat.NEW_ENTITY), shader -> pbr = shader);
        } catch (IOException error) {
            throw new IllegalStateException("无法加载镇守核心着色器 (core_emissive / core_pbr)", error);
        }
    }
}
