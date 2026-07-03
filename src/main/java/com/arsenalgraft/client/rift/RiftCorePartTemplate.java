package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Asset-driven cuboid model for the four rift stronghold core silhouettes. */
final class RiftCorePartTemplate {
    private RiftCorePartTemplate() {
    }

    static Map<RiftRitualRoute.VisualSide, Core> parse(JsonObject root) {
        JsonObject cores = root.getAsJsonObject("cores");
        if (cores == null) {
            throw new IllegalArgumentException("missing cores object");
        }
        java.util.EnumMap<RiftRitualRoute.VisualSide, Core> parsed =
                new java.util.EnumMap<>(RiftRitualRoute.VisualSide.class);
        for (Map.Entry<String, JsonElement> entry : cores.entrySet()) {
            RiftRitualRoute.VisualSide side = side(entry.getKey());
            List<Part> parts = new ArrayList<>();
            parseElements(entry.getValue().getAsJsonArray(), Defaults.empty(), 0.0F, parts);
            Core core = new Core(side, parts);
            core.validate();
            parsed.put(side, core);
        }
        return Map.copyOf(parsed);
    }

    private static void parseElements(JsonArray elements, Defaults defaults, float yawOffset, List<Part> out) {
        for (JsonElement element : elements) {
            parseElement(element.getAsJsonObject(), defaults, yawOffset, out);
        }
    }

    private static void parseElement(JsonObject json, Defaults defaults, float yawOffset, List<Part> out) {
        Defaults inherited = defaults.merge(json);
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
                parseElements(parts, inherited, yawOffset + start + yawStep * i, out);
            }
            return;
        }
        out.add(parsePart(json, inherited, yawOffset));
    }

    private static Part parsePart(JsonObject json, Defaults defaults, float yawOffset) {
        JsonArray at = json.getAsJsonArray("at");
        JsonArray size = json.getAsJsonArray("size");
        if (at == null || at.size() != 3 || size == null || size.size() != 3) {
            throw new IllegalArgumentException("rift core part needs at[3] and size[3]");
        }
        if (defaults.material() == null) {
            throw new IllegalArgumentException("rift core part missing material");
        }
        JsonArray rot = json.getAsJsonArray("rot");
        float x = at.get(0).getAsFloat();
        float y = at.get(1).getAsFloat();
        float z = at.get(2).getAsFloat();
        float[] rotated = rotateY(x, z, yawOffset);
        float pitch = rot == null ? 0.0F : rot.get(0).getAsFloat();
        float yaw = (rot == null ? 0.0F : rot.get(1).getAsFloat()) + yawOffset;
        float roll = rot == null ? 0.0F : rot.get(2).getAsFloat();
        return new Part(defaults.group(), color(defaults.material()), defaults.fullBright(),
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
            case "bio" -> RiftRitualRoute.VisualSide.BIO;
            case "hybrid" -> RiftRitualRoute.VisualSide.HYBRID;
            default -> throw new IllegalArgumentException("unknown rift core side: " + name);
        };
    }

    private static int color(String name) {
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
            case "arcane_dark" -> 0xFF201A2A;
            case "arcane_plate" -> 0xFF3C315C;
            case "magic" -> 0xFF8F6EE8;
            case "magic_flow" -> 0xFFD8DCFF;
            case "magic_echo" -> 0xFF5D7DFF;
            case "rune_white" -> 0xFFEDEAFF;
            case "bio_dark" -> 0xFF5C1830;
            case "bio_tissue" -> 0xFFB86A70;
            case "bio_vein" -> 0xFF7B2633;
            case "bio_green" -> 0xFF76B06A;
            case "bone" -> 0xFFC8B79A;
            case "sickly" -> 0xFF9AC27C;
            case "governor_blue" -> 0xFF9FD8FF;
            case "hybrid_plate" -> 0xFF2B343B;
            default -> throw new IllegalArgumentException("unknown rift core material: " + name);
        };
    }

    record Core(RiftRitualRoute.VisualSide side, List<Part> parts) {
        Core {
            parts = List.copyOf(parts);
        }

        void render(RiftCuboidRenderer boxes) {
            for (Part part : parts) {
                if (part.fullBright()) {
                    boxes.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, part.color(), part.x(), part.y(), part.z(),
                            part.pitch(), part.yaw(), part.roll(), part.sx(), part.sy(), part.sz());
                } else {
                    boxes.boxAtRotated(part.color(), part.x(), part.y(), part.z(),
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

    record Part(String group, int color, boolean fullBright,
                float x, float y, float z, float sx, float sy, float sz,
                float pitch, float yaw, float roll, Set<String> tags) {
        Part {
            group = group == null ? "core" : group;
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

    private record Defaults(String group, String material, Set<String> tags, boolean fullBright) {
        static Defaults empty() {
            return new Defaults("core", null, Set.of(), false);
        }

        Defaults merge(JsonObject json) {
            String nextGroup = json.has("group") ? json.get("group").getAsString() : group;
            String nextMaterial = json.has("material") ? json.get("material").getAsString() : material;
            Set<String> nextTags = new HashSet<>(tags);
            if (json.has("tags")) {
                for (JsonElement tag : json.getAsJsonArray("tags")) {
                    nextTags.add(tag.getAsString());
                }
            }
            boolean nextFullBright = json.has("light")
                    ? "full_bright".equals(json.get("light").getAsString())
                    : fullBright;
            return new Defaults(nextGroup, nextMaterial, nextTags, nextFullBright);
        }
    }
}
