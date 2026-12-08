package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.model.CoreModelAsset;
import com.arsenalgraft.rift.model.CoreModelShape;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 原模型公共几何的客户端材质与绘制适配。 */
final class RiftCorePartTemplate {
    private RiftCorePartTemplate() {}

    static Map<RiftRitualRoute.VisualSide, Core> parse(JsonObject root) {
        var result = new EnumMap<RiftRitualRoute.VisualSide, Core>(RiftRitualRoute.VisualSide.class);
        CoreModelAsset.parseCores(root).forEach((side, parts) -> result.put(side, fromParts(side, parts)));
        return Map.copyOf(result);
    }

    static Map<String, Core> parseModularResources(JsonObject root) {
        Map<String, Core> result = new HashMap<>();
        CoreModelAsset.parseModular(root).forEach((name, parts) ->
                result.put(name, fromParts(RiftRitualRoute.VisualSide.MAGIC, parts)));
        return Map.copyOf(result);
    }

    static Core fromParts(RiftRitualRoute.VisualSide side, List<CoreModelAsset.Part> parts) {
        Core core = new Core(side, parts.stream().map(RiftCorePartTemplate::fromAsset).toList());
        core.validate();
        return core;
    }

    static Core fromConquestParts(RiftRitualRoute.VisualSide side, List<CoreModelAsset.Part> parts) {
        Core core = new Core(side, parts.stream().map(part ->
                CoreSurfacePalette.apply(side, fromAsset(part), part.texture() != null)).toList());
        core.validate();
        return core;
    }

    private static Part fromAsset(CoreModelAsset.Part part) {
        return new Part(part.group(), part.material(), color(part.material(), part.modular()), part.fullBright(),
                part.texture() == null ? texture(part.material(), part.modular()) : ResourceLocation.parse(part.texture()),
                part.x(), part.y(), part.z(), part.sx(), part.sy(), part.sz(),
                part.pitch(), part.yaw(), part.roll(), part.tags());
    }

    private static int color(String name, boolean modularResource) {
        if (modularResource && name.equals("arcane_dark")) return 0xFF796D8D;
        if (modularResource && name.equals("iron_dark")) return 0xFF5C6068;
        if (name.startsWith("#")) {
            String hex = name.substring(1);
            long parsed = Long.parseLong(hex, 16);
            if (hex.length() == 6) {
                parsed |= 0xFF000000L;
            }
            return (int) parsed;
        }
        if (name.startsWith("0x")) {
            return (int) Long.parseLong(name.substring(2), 16);
        }
        return switch (name) {
            case "iron" -> RiftCuboidRenderer.IRON;
            case "iron_dark" -> RiftCuboidRenderer.IRON_DARK;
            case "steel" -> RiftCuboidRenderer.STEEL;
            case "gold" -> RiftCuboidRenderer.GOLD;
            case "heat" -> RiftCuboidRenderer.HEAT;
            case "danger" -> RiftCuboidRenderer.DANGER;
            case "glass" -> RiftCuboidRenderer.GLASS;
            case "brass" -> 0xFFC99B45;
            case "copper" -> 0xFFC77345;
            case "shadow" -> 0xFF171B1D;
            case "arcane_dark" -> 0xFF493A63;
            case "arcane_plate" -> 0xFF4C3C78;
            case "arcane_lit" -> 0xFF6D5CC8;
            case "magic" -> 0xFF8F6EE8;
            case "magic_flow" -> 0xFFD8DCFF;
            case "magic_echo" -> 0xFF5D7DFF;
            case "rift_blue" -> 0xFF74D9FF;
            case "rune_white" -> 0xFFEDEAFF;
            case "bio_dark" -> 0xFF5C1830;
            case "bio_tissue" -> 0xFFD98B96;
            case "bio_vein" -> 0xFF7B2633;
            case "bio_green" -> 0xFF9DDC82;
            case "bone" -> 0xFFE2D2AE;
            case "sickly" -> 0xFFB9E890;
            case "governor_blue" -> 0xFF9FD8FF;
            case "hybrid_plate" -> 0xFF2B343B;
            default -> throw new IllegalArgumentException("unknown rift core material: " + name);
        };
    }

    static ResourceLocation texture(String material) {
        return texture(material, false);
    }

    private static ResourceLocation texture(String material, boolean modularResource) {
        if (modularResource && (material.equals("arcane_dark") || material.equals("iron_dark"))) {
            return texturePath("polished_andesite");
        }
        if (modularResource && usesNeutralModularTexture(material)) {
            return texturePath("white_concrete");
        }
        return switch (material) {
            case "iron", "steel" -> texturePath("iron_block");
            case "iron_dark", "shadow", "hybrid_plate", "arcane_dark" -> texturePath("deepslate_tiles");
            case "gold" -> texturePath("gold_block");
            case "brass", "copper" -> texturePath("copper_block");
            case "heat", "danger" -> texturePath("magma");
            case "glass" -> texturePath("glass");
            case "magic", "magic_flow", "governor_blue", "rift_blue" -> texturePath("amethyst_block");
            case "magic_echo", "arcane_plate", "arcane_lit" -> texturePath("lapis_block");
            case "rune_white" -> texturePath("white_concrete");
            case "bio_dark" -> texturePath("sculk");
            case "bio_tissue" -> texturePath("crimson_stem");
            case "bio_vein" -> texturePath("nether_wart_block");
            case "bio_green", "sickly" -> texturePath("moss_block");
            case "bone" -> texturePath("bone_block_side");
            default -> throw new IllegalArgumentException("unknown rift core material texture: " + material);
        };
    }

    private static boolean usesNeutralModularTexture(String material) {
        return switch (material) {
            case "magic", "magic_flow", "magic_echo", "governor_blue", "rift_blue",
                    "arcane_plate", "arcane_lit", "rune_white" -> true;
            default -> false;
        };
    }

    private static ResourceLocation texturePath(String name) {
        return ResourceLocation.withDefaultNamespace("textures/block/" + name + ".png");
    }

    static final class Core {
        private final RiftRitualRoute.VisualSide side;
        private final List<Part> parts;
        final List<List<RenderPart>> passes;
        private final int textureCount;

        Core(RiftRitualRoute.VisualSide side, List<Part> parts) {
            this.side = side;
            this.parts = List.copyOf(parts);
            var textureSlots = new HashMap<ResourceLocation, Integer>();
            List<RenderPart> opaque = new ArrayList<>();
            List<RenderPart> emissive = new ArrayList<>();
            List<RenderPart> translucent = new ArrayList<>();
            for (Part part : parts) {
                if ((part.color() >>> 24) == 0) continue;
                int slot = textureSlots.computeIfAbsent(part.texture(), ignored -> textureSlots.size());
                var prepared = RenderPart.of(part, slot);
                if (prepared.translucent()) translucent.add(prepared);
                else if (part.fullBright()) emissive.add(prepared);
                else opaque.add(prepared);
            }
            passes = List.of(List.copyOf(opaque), List.copyOf(emissive), List.copyOf(translucent));
            textureCount = textureSlots.size();
        }

        RiftRitualRoute.VisualSide side() { return side; }
        List<Part> parts() { return parts; }

        void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
            var boxes = new RiftCuboidRenderer[textureCount];
            for (List<RenderPart> pass : passes) {
                for (RenderPart prepared : pass) {
                    Part part = prepared.part();
                    int light = part.fullBright() ? RiftCuboidRenderer.FULL_BRIGHT : packedLight;
                    if (prepared.shape() != CoreModelShape.BOX) {
                        CoreCurvedMesh.render(poseStack, buffer, light, prepared);
                        continue;
                    }
                    int slot = prepared.textureSlot();
                    if (boxes[slot] == null) {
                        boxes[slot] = RiftCuboidRenderer.textured(poseStack, buffer, packedLight, part.texture());
                    }
                    boxes[slot].boxAtRotated(light, part.color(), part.x(), part.y(), part.z(),
                            part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz(),
                            prepared.layeredSolid(), prepared.noCull());
                }
            }
        }

        private void validate() {
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("rift core " + side + " has no parts");
            }
            for (Part part : parts) {
                part.validate();
            }
        }
    }

    record RenderPart(Part part, int textureSlot, CoreModelShape shape, boolean translucent, boolean noCull,
                      boolean layeredSolid, boolean bioOrb, boolean secondaryOrb) {
        static RenderPart of(Part part, int textureSlot) {
            var shape = CoreModelShape.of(part.tags());
            String path = part.texture().getPath();
            boolean pageRunes = path.endsWith("floating_page_runes.png");
            boolean translucent = (part.color() >>> 24) < 255 || part.hasTag("membrane")
                    || pageRunes || path.endsWith("glowing_facet.png");
            boolean noCull = part.hasTag("no_cull") || shape == CoreModelShape.MEMBRANE
                    || (shape == CoreModelShape.BOX && (part.hasTag("double_sided") || pageRunes));
            return new RenderPart(part, textureSlot, shape, translucent, noCull, part.hasTag("layered_solid"),
                    part.hasTag("bioluminescent"), part.hasTag("secondary_glow"));
        }
    }

    record Part(String group, String material, int color, boolean fullBright, ResourceLocation texture,
                float x, float y, float z, float sx, float sy, float sz,
                float pitch, float yaw, float roll, Set<String> tags) {
        Part {
            group = group == null ? "core" : group;
            if (material == null || material.isBlank()) {
                throw new IllegalArgumentException("rift core part missing material");
            }
            if (texture == null) {
                throw new IllegalArgumentException("rift core part missing texture");
            }
            tags = Set.copyOf(tags);
        }

        boolean hasTag(String tag) {
            return tags.contains(tag);
        }

        float volume() {
            return sx * sy * sz;
        }

        boolean opaqueStructural() {
            return ((color >>> 24) & 0xFF) >= 0xCC && !fullBright;
        }

        private void validate() {
            requireFinite(x, "x");
            requireFinite(y, "y");
            requireFinite(z, "z");
            requireFinite(sx, "sx");
            requireFinite(sy, "sy");
            requireFinite(sz, "sz");
            if (sx <= 0.0F || sy <= 0.0F || sz <= 0.0F) {
                throw new IllegalArgumentException("invalid rift core part size " + sx + ", " + sy + ", " + sz);
            }
        }

        private static void requireFinite(float value, String label) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("invalid rift core part " + label + "=" + value);
            }
        }
    }

}
