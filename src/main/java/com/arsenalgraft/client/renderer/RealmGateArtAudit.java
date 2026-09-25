package com.arsenalgraft.client.renderer;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 界门框的当帧自述：这一帧用了哪些贴图、三套流派各提交了多少个构件。
 *
 * <p>实机验收直接读它来判「门框已经不含任何原版方块贴图」与「三套流派各自真的画出来了」，
 * 不必靠截图猜。只在客户端渲染线程写、在客户端 tick 读，不加锁。</p>
 */
public final class RealmGateArtAudit {
    private static final Set<String> TEXTURES = new LinkedHashSet<>();
    private static int mechanical, flesh, magic, frames, style;

    private RealmGateArtAudit() {}

    /** 一帧开始：清掉上一帧的贴图清单，构件数由 {@link #parts} 覆盖写入。 */
    public static void beginFrame() {
        TEXTURES.clear();
    }

    public static void texture(ResourceLocation texture) {
        TEXTURES.add(texture.toString());
    }

    public static void parts(int mechanicalParts, int fleshParts, int magicParts) {
        mechanical = mechanicalParts;
        flesh = fleshParts;
        magic = magicParts;
    }

    public static void endFrame(int styleWord) {
        frames++;
        style = styleWord;
    }

    public static List<String> textures() {
        return new ArrayList<>(TEXTURES);
    }

    public static int mechanicalParts() {
        return mechanical;
    }

    public static int fleshParts() {
        return flesh;
    }

    public static int magicParts() {
        return magic;
    }

    public static int frames() {
        return frames;
    }

    public static int style() {
        return style;
    }

    /** 门框材料的阴影保留下限：验收据此判「夜里补光没有把明暗关系抹平」。 */
    public static float shadowFloor() {
        return RealmGateShell.shadowFloor();
    }

    /** 门框方盒的顶/底明暗比：低于 2 就说明材料在同一块盒子上读不出转折。 */
    public static float faceRatio() {
        return RealmGateShell.faceRatio();
    }

    /** 补光后的最低亮度：材料在夜里也至少到这个亮度。 */
    public static float studioFloor() {
        return RealmGateShell.studioFloor();
    }

    /** 门框材料在给定光照下实际吃到的光照，用来核对补光公式的三个端点。 */
    public static int materialLight(int light) {
        return RealmGateShell.materialLight(light);
    }
}
