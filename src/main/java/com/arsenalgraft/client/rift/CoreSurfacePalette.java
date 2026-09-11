package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.resources.ResourceLocation;

/** 巨构专用表面：保留原部件身份，材质避免密铺原版方块边框。 */
final class CoreSurfacePalette {
    private CoreSurfacePalette() {}

    static RiftCorePartTemplate.Part apply(RiftRitualRoute.VisualSide side, RiftCorePartTemplate.Part p,
                                           boolean authoredTexture) {
        String surface = switch (p.material()) {
            case "bio_tissue" -> "living_membrane";
            case "bio_vein" -> "arterial_wall";
            case "bio_dark" -> "dark_tendon";
            case "bio_green", "sickly" -> "ichor";
            case "bone" -> "aged_bone";
            case "iron" -> "cast_alloy";
            case "steel" -> "machined_steel";
            case "iron_dark", "shadow" -> "dark_alloy";
            case "brass", "gold" -> "aged_brass";
            case "copper" -> "pressure_copper";
            case "heat", "danger" -> p.fullBright() ? "pressure_light" : "thermal_emitter";
            case "arcane_dark" -> "ritual_stone";
            case "arcane_plate", "arcane_lit" -> "ritual_inlay";
            default -> null;
        };
        boolean replace = surface != null && !authoredTexture;
        var texture = replace ? ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/" + surface + ".png") : p.texture();
        int color = replace ? (p.color() & 0xFF000000) | 0xFFFFFF : p.color();
        if (side == RiftRitualRoute.VisualSide.MAGIC && p.fullBright() && p.hasTag("outer")) color = dim(color, .62f);
        if (side == RiftRitualRoute.VisualSide.MAGIC && p.fullBright() && p.hasTag("page")) color = dim(color, .78f);
        // 原发光条是能量体；巨型尺度下不应像两根不透明的橙色承重梁。
        if (p.group().equals("rift chamber edge glow")) color = (color & 0xFFFFFF) | 0x38000000;
        if (p.material().equals("shadow")) color = dim(color, .45f);
        return new RiftCorePartTemplate.Part(p.group(), p.material(), color, p.fullBright(), texture,
                p.x(), p.y(), p.z(), p.sx(), p.sy(), p.sz(), p.pitch(), p.yaw(), p.roll(), p.tags());
    }

    private static int dim(int color, float amount) {
        return (color & 0xFF000000) | Math.round(((color >> 16) & 255) * amount) << 16
                | Math.round(((color >> 8) & 255) * amount) << 8 | Math.round((color & 255) * amount);
    }
}
