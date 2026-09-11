package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Asset-driven cuboid model for the four rift stronghold core silhouettes. */
final class RiftCorePartTemplate {
    private static final Set<String> ART_AUDIT_FIELDS = Set.of(
            "reference",
            "referenceCrop",
            "referenceCrops",
            "inGameCrop",
            "inGameCrops",
            "machineSignOffThreshold",
            "calibration"
    );

    private RiftCorePartTemplate() {
    }

    static Map<RiftRitualRoute.VisualSide, Core> parse(JsonObject root) {
        rejectArtAuditFields("riftCore", root);
        JsonObject cores = root.getAsJsonObject("cores");
        if (cores == null) {
            throw new IllegalArgumentException("missing cores object");
        }
        java.util.EnumMap<RiftRitualRoute.VisualSide, Core> parsed =
                new java.util.EnumMap<>(RiftRitualRoute.VisualSide.class);
        for (Map.Entry<String, JsonElement> entry : cores.entrySet()) {
            RiftRitualRoute.VisualSide side = side(entry.getKey());
            List<Part> parts = new ArrayList<>();
            parseElements(entry.getValue().getAsJsonArray(), Defaults.empty(), Transform.identity(), null, Set.of(),
                    false, parts);
            Core core = new Core(side, parts);
            core.validate();
            parsed.put(side, core);
        }
        return Map.copyOf(parsed);
    }

    /**
     * 方向③模块化资源:解析 cores/default.json 的 modularResources 命名空间。
     * 占位空 groups 的资源跳过(Codex 待填部件);非空的解析成 Core(side=MAGIC 占位,
     * modular resource 不依赖 side 语义,只用于渲染 cuboid)。
     */
    static Map<String, Core> parseModularResources(JsonObject root) {
        rejectArtAuditFields("riftCore", root);
        JsonObject resources = root.getAsJsonObject("modularResources");
        if (resources == null) {
            return Map.of();
        }
        Map<String, Core> parsed = new java.util.HashMap<>();
        for (Map.Entry<String, JsonElement> entry : resources.entrySet()) {
            JsonObject spec = entry.getValue().getAsJsonObject();
            JsonArray groups = spec == null ? null : spec.getAsJsonArray("groups");
            if (groups == null || groups.isEmpty()) {
                continue;
            }
            List<Part> parts = new ArrayList<>();
            parseElements(groups, Defaults.empty(), Transform.identity(), resources, Set.of(entry.getKey()), true,
                    parts);
            Core core = new Core(RiftRitualRoute.VisualSide.MAGIC, parts);
            core.validate();
            parsed.put(entry.getKey(), core);
        }
        return Map.copyOf(parsed);
    }

    private static void rejectArtAuditFields(String path, JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (String field : ART_AUDIT_FIELDS) {
                if (object.has(field)) {
                    throw new IllegalArgumentException(path + "." + field
                            + " is art-audit data; keep it in tools/rift-art-acceptance");
                }
            }
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                rejectArtAuditFields(path + "." + entry.getKey(), entry.getValue());
            }
            return;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                rejectArtAuditFields(path + "[" + i + "]", array.get(i));
            }
        }
    }

    private static void parseElements(JsonArray elements, Defaults defaults, Transform transform, JsonObject resources,
                                      Set<String> stack, boolean modularResource, List<Part> out) {
        for (JsonElement element : elements) {
            parseElement(element.getAsJsonObject(), defaults, transform, resources, stack, modularResource, out);
        }
    }

    private static void parseElement(JsonObject json, Defaults defaults, Transform transform, JsonObject resources,
                                     Set<String> stack, boolean modularResource, List<Part> out) {
        if (json.has("enabled") && !json.get("enabled").getAsBoolean()) {
            return;
        }
        Defaults inherited = defaults.merge(json);
        Transform shifted = transform.withOffset(json);
        if (json.has("repeat")) {
            JsonObject repeat = json.getAsJsonObject("repeat");
            int count = repeat.has("count") ? repeat.get("count").getAsInt() : 1;
            float yawStep = repeat.has("yawStep") ? repeat.get("yawStep").getAsFloat()
                    : count <= 0 ? 0.0F : 360.0F / count;
            float start = repeat.has("yawOffset") ? repeat.get("yawOffset").getAsFloat() : 0.0F;
            JsonArray parts = repeat.getAsJsonArray("parts");
            if (count <= 0 || parts == null) {
                throw new IllegalArgumentException("repeat needs count > 0 and parts[]");
            }
            for (int i = 0; i < count; i++) {
                parseElements(parts, inherited, shifted.withYaw(start + yawStep * i), resources, stack,
                        modularResource, out);
            }
            return;
        }
        if (json.has("resourceRef")) {
            if (resources == null) {
                throw new IllegalArgumentException("resourceRef is only supported inside modularResources");
            }
            String name = json.get("resourceRef").getAsString();
            if (stack.contains(name)) {
                throw new IllegalArgumentException("cyclic modular resourceRef: " + name);
            }
            JsonObject resource = resources.getAsJsonObject(name);
            JsonArray groups = resource == null ? null : resource.getAsJsonArray("groups");
            if (groups == null || groups.isEmpty()) {
                throw new IllegalArgumentException("resourceRef missing non-empty groups: " + name);
            }
            Set<String> nextStack = new HashSet<>(stack);
            nextStack.add(name);
            parseElements(groups, inherited, shifted, resources, nextStack, modularResource, out);
            return;
        }
        out.add(parsePart(json, inherited, shifted, modularResource));
    }

    private static Part parsePart(JsonObject json, Defaults defaults, Transform transform, boolean modularResource) {
        JsonArray at = json.getAsJsonArray("at");
        JsonArray size = json.getAsJsonArray("size");
        if (at == null || at.size() != 3 || size == null || size.size() != 3) {
            throw new IllegalArgumentException("rift core part needs at[3] and size[3]");
        }
        if (defaults.material() == null) {
            throw new IllegalArgumentException("rift core part missing material");
        }
        ResourceLocation texture = defaults.texture() == null
                ? texture(defaults.material(), modularResource)
                : ResourceLocation.parse(defaults.texture());
        JsonArray rot = json.getAsJsonArray("rot");
        float x = at.get(0).getAsFloat() + transform.x();
        float y = at.get(1).getAsFloat() + transform.y();
        float z = at.get(2).getAsFloat() + transform.z();
        float[] rotated = rotateY(x, z, transform.yaw());
        float pitch = rot == null ? 0.0F : rot.get(0).getAsFloat();
        float yaw = (rot == null ? 0.0F : rot.get(1).getAsFloat()) + transform.yaw();
        float roll = rot == null ? 0.0F : rot.get(2).getAsFloat();
        return new Part(defaults.group(), defaults.material(), color(defaults.material(), modularResource), defaults.fullBright(),
                texture,
                rotated[0], y, rotated[1],
                size.get(0).getAsFloat(), size.get(1).getAsFloat(), size.get(2).getAsFloat(),
                pitch, yaw, roll, defaults.tags());
    }

    private static float[] rotateY(float x, float z, float yawDegrees) {
        if (yawDegrees == 0.0F) {
            return new float[]{x, z};
        }
        double radians = Math.toRadians(yawDegrees);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        return new float[]{
                (float) (x * cos - z * sin),
                (float) (x * sin + z * cos)
        };
    }

    private static RiftRitualRoute.VisualSide side(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "mechanical" -> RiftRitualRoute.VisualSide.MECHANICAL;
            case "magic" -> RiftRitualRoute.VisualSide.MAGIC;
            case "bio" -> RiftRitualRoute.VisualSide.FLESH;
            case "hybrid" -> RiftRitualRoute.VisualSide.MECHANICAL;
            default -> throw new IllegalArgumentException("unknown rift core side: " + name);
        };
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

    record Core(RiftRitualRoute.VisualSide side, List<Part> parts) {
        Core {
            parts = List.copyOf(parts);
        }

        void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
            for (Part part : parts) {
                RiftCuboidRenderer boxes = RiftCuboidRenderer.textured(
                        poseStack, buffer, packedLight, part.texture());
                int light = part.fullBright() ? RiftCuboidRenderer.FULL_BRIGHT : packedLight;
                boolean noCull = part.hasTag("no_cull") || part.hasTag("double_sided");
                if (part.hasTag("layered_solid")) {
                    if (noCull) {
                        boxes.layeredNoCullBoxAtRotated(light, part.color(), part.x(), part.y(), part.z(),
                                part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz());
                    } else {
                        boxes.layeredBoxAtRotated(light, part.color(), part.x(), part.y(), part.z(),
                                part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz());
                    }
                } else if (noCull) {
                    boxes.noCullBoxAtRotated(light, part.color(), part.x(), part.y(), part.z(),
                            part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz());
                } else {
                    boxes.boxAtRotated(light, part.color(), part.x(), part.y(), part.z(),
                            part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz());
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

    private record Defaults(String group, String material, String texture, Set<String> tags, boolean fullBright) {
        static Defaults empty() {
            return new Defaults("core", null, null, Set.of(), false);
        }

        Defaults merge(JsonObject json) {
            String nextGroup = json.has("group") ? json.get("group").getAsString() : group;
            String nextMaterial = json.has("material") ? json.get("material").getAsString() : material;
            String nextTexture = json.has("texture") ? json.get("texture").getAsString() : texture;
            Set<String> nextTags = new HashSet<>(tags);
            if (json.has("tags")) {
                for (JsonElement tag : json.getAsJsonArray("tags")) {
                    nextTags.add(tag.getAsString());
                }
            }
            boolean nextFullBright = json.has("light")
                    ? "full_bright".equals(json.get("light").getAsString())
                    : fullBright;
            return new Defaults(nextGroup, nextMaterial, nextTexture, nextTags, nextFullBright);
        }
    }

    private record Transform(float yaw, float x, float y, float z) {
        static Transform identity() {
            return new Transform(0.0F, 0.0F, 0.0F, 0.0F);
        }

        Transform withYaw(float add) {
            return new Transform(yaw + add, x, y, z);
        }

        Transform withOffset(JsonObject json) {
            if (!json.has("offset")) {
                return this;
            }
            JsonArray offset = json.getAsJsonArray("offset");
            if (offset == null || offset.size() != 3) {
                throw new IllegalArgumentException("resource offset needs offset[3]");
            }
            return new Transform(yaw,
                    x + offset.get(0).getAsFloat(),
                    y + offset.get(1).getAsFloat(),
                    z + offset.get(2).getAsFloat());
        }
    }
}
