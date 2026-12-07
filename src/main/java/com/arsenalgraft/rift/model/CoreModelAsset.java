package com.arsenalgraft.rift.model;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 原模型的公共几何来源；服务端读取相同部件，不加载任何客户端渲染类。 */
public final class CoreModelAsset {
    public static final String RESOURCE = "/assets/arsenalgraft/rift_core/cores/default.json";
    public static final String MAGIC_ASSEMBLY = "magic_core_modular_skeleton";
    private static final Set<String> AUDIT_FIELDS = Set.of("reference", "referenceCrop", "referenceCrops",
            "inGameCrop", "inGameCrops", "machineSignOffThreshold", "calibration");

    private CoreModelAsset() {}

    /** 返回发行资源中的原模型，魔法使用已完成的模块化骨架。 */
    public static List<Part> original(RiftRitualRoute route) {
        return Builtin.CORES.get(route.visualSide());
    }

    private static final class Builtin {
        private static final Map<RiftRitualRoute.VisualSide, List<Part>> CORES = load();

        private static Map<RiftRitualRoute.VisualSide, List<Part>> load() {
            try (var stream = CoreModelAsset.class.getResourceAsStream(RESOURCE);
                 var reader = new InputStreamReader(java.util.Objects.requireNonNull(stream, RESOURCE), StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                var cores = new EnumMap<RiftRitualRoute.VisualSide, List<Part>>(RiftRitualRoute.VisualSide.class);
                cores.putAll(parseCores(root));
                cores.put(RiftRitualRoute.VisualSide.MAGIC, parseModular(root).get(MAGIC_ASSEMBLY));
                return Map.copyOf(cores);
            } catch (java.io.IOException error) {
                throw new IllegalStateException("Cannot read original core model", error);
            }
        }
    }

    /** 解析原核心；已弃用的 hybrid 不得覆盖 mechanical。 */
    public static Map<RiftRitualRoute.VisualSide, List<Part>> parseCores(JsonObject root) {
        rejectAuditFields("riftCore", root);
        JsonObject cores = root.getAsJsonObject("cores");
        if (cores == null) throw new IllegalArgumentException("missing cores object");
        var result = new EnumMap<RiftRitualRoute.VisualSide, List<Part>>(RiftRitualRoute.VisualSide.class);
        for (var entry : cores.entrySet()) {
            if (entry.getKey().equalsIgnoreCase("hybrid")) continue;
            RiftRitualRoute.VisualSide side = switch (entry.getKey().toLowerCase(Locale.ROOT)) {
                case "mechanical" -> RiftRitualRoute.VisualSide.MECHANICAL;
                case "magic" -> RiftRitualRoute.VisualSide.MAGIC;
                case "bio" -> RiftRitualRoute.VisualSide.FLESH;
                default -> throw new IllegalArgumentException("unknown rift core side: " + entry.getKey());
            };
            result.put(side, parse(entry.getValue().getAsJsonArray(), null, Set.of(), false));
        }
        return Map.copyOf(result);
    }

    /** 展开模块的偏移、重复和资源引用，输出实际部件。 */
    public static Map<String, List<Part>> parseModular(JsonObject root) {
        rejectAuditFields("riftCore", root);
        JsonObject resources = root.getAsJsonObject("modularResources");
        if (resources == null) return Map.of();
        Map<String, List<Part>> result = new HashMap<>();
        for (var entry : resources.entrySet()) {
            JsonArray groups = entry.getValue().getAsJsonObject().getAsJsonArray("groups");
            if (groups != null && !groups.isEmpty()) {
                result.put(entry.getKey(), parse(groups, resources, Set.of(entry.getKey()), true));
            }
        }
        return Map.copyOf(result);
    }

    private static List<Part> parse(JsonArray groups, JsonObject resources, Set<String> stack, boolean modular) {
        List<Part> parts = new ArrayList<>();
        elements(groups, new Defaults("core", null, null, Set.of(), false),
                new Transform(0, 0, 0, 0), resources, stack, modular, parts);
        if (parts.isEmpty()) throw new IllegalArgumentException("rift core has no parts");
        return List.copyOf(parts);
    }

    private static void elements(JsonArray elements, Defaults defaults, Transform transform, JsonObject resources,
                                 Set<String> stack, boolean modular, List<Part> out) {
        for (JsonElement element : elements) {
            JsonObject json = element.getAsJsonObject();
            if (json.has("enabled") && !json.get("enabled").getAsBoolean()) continue;
            Defaults inherited = defaults.merge(json);
            Transform shifted = transform.offset(json);
            if (json.has("repeat")) {
                JsonObject repeat = json.getAsJsonObject("repeat");
                int count = repeat.has("count") ? repeat.get("count").getAsInt() : 1;
                JsonArray children = repeat.getAsJsonArray("parts");
                if (count <= 0 || children == null) throw new IllegalArgumentException("repeat needs count > 0 and parts[]");
                float step = repeat.has("yawStep") ? repeat.get("yawStep").getAsFloat() : 360f / count;
                float start = repeat.has("yawOffset") ? repeat.get("yawOffset").getAsFloat() : 0;
                for (int i = 0; i < count; i++) {
                    elements(children, inherited, shifted.yaw(start + step * i), resources, stack, modular, out);
                }
            } else if (json.has("resourceRef")) {
                if (resources == null) throw new IllegalArgumentException("resourceRef is only supported inside modularResources");
                String name = json.get("resourceRef").getAsString();
                if (stack.contains(name)) throw new IllegalArgumentException("cyclic modular resourceRef: " + name);
                JsonObject resource = resources.getAsJsonObject(name);
                JsonArray children = resource == null ? null : resource.getAsJsonArray("groups");
                if (children == null || children.isEmpty()) throw new IllegalArgumentException("resourceRef missing non-empty groups: " + name);
                Set<String> next = new HashSet<>(stack);
                next.add(name);
                elements(children, inherited, shifted, resources, next, modular, out);
            } else {
                JsonArray at = vector(json, "at"), size = vector(json, "size");
                JsonArray rot = json.getAsJsonArray("rot");
                float x = at.get(0).getAsFloat() + shifted.x, z = at.get(2).getAsFloat() + shifted.z;
                double angle = Math.toRadians(shifted.yaw), sin = Math.sin(angle), cos = Math.cos(angle);
                out.add(new Part(inherited.group, inherited.material, inherited.texture, inherited.tags,
                        inherited.fullBright, modular,
                        (float) (x * cos - z * sin), at.get(1).getAsFloat() + shifted.y, (float) (x * sin + z * cos),
                        size.get(0).getAsFloat(), size.get(1).getAsFloat(), size.get(2).getAsFloat(),
                        rot == null ? 0 : rot.get(0).getAsFloat(),
                        (rot == null ? 0 : rot.get(1).getAsFloat()) + shifted.yaw,
                        rot == null ? 0 : rot.get(2).getAsFloat()));
            }
        }
    }

    private static JsonArray vector(JsonObject json, String name) {
        JsonArray value = json.getAsJsonArray(name);
        if (value == null || value.size() != 3) throw new IllegalArgumentException("rift core part needs " + name + "[3]");
        return value;
    }

    private static void rejectAuditFields(String path, JsonElement element) {
        if (element == null || element.isJsonNull()) return;
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (String field : AUDIT_FIELDS) {
                if (object.has(field)) throw new IllegalArgumentException(path + "." + field
                        + " is art-audit data; keep art-audit metadata out of runtime assets");
            }
            object.entrySet().forEach(entry -> rejectAuditFields(path + "." + entry.getKey(), entry.getValue()));
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) rejectAuditFields(path + "[" + i + "]", array.get(i));
        }
    }

    /** 单位为原模型格，旋转顺序与原渲染一致：Y、X、Z。 */
    public record Part(String group, String material, String texture, Set<String> tags,
                       boolean fullBright, boolean modular,
                       float x, float y, float z, float sx, float sy, float sz,
                       float pitch, float yaw, float roll) {
        public Part {
            group = group == null ? "core" : group;
            if (material == null || material.isBlank()) throw new IllegalArgumentException("rift core part missing material");
            tags = Set.copyOf(tags);
            for (float value : new float[]{x, y, z, sx, sy, sz, pitch, yaw, roll}) {
                if (!Float.isFinite(value)) throw new IllegalArgumentException("invalid rift core part geometry");
            }
            if (sx <= 0 || sy <= 0 || sz <= 0) throw new IllegalArgumentException("invalid rift core part size");
        }

        public Part transform(float scale, float dx, float dy, float dz) {
            return new Part(group, material, texture, tags, fullBright, modular,
                    x * scale + dx, y * scale + dy, z * scale + dz,
                    sx * scale, sy * scale, sz * scale, pitch, yaw, roll);
        }
    }

    private record Defaults(String group, String material, String texture, Set<String> tags, boolean fullBright) {
        Defaults merge(JsonObject json) {
            Set<String> nextTags = new HashSet<>(tags);
            if (json.has("tags")) json.getAsJsonArray("tags").forEach(tag -> nextTags.add(tag.getAsString()));
            return new Defaults(json.has("group") ? json.get("group").getAsString() : group,
                    json.has("material") ? json.get("material").getAsString() : material,
                    json.has("texture") ? json.get("texture").getAsString() : texture, nextTags,
                    json.has("light") ? "full_bright".equals(json.get("light").getAsString()) : fullBright);
        }
    }

    private record Transform(float yaw, float x, float y, float z) {
        Transform yaw(float add) { return new Transform(yaw + add, x, y, z); }
        Transform offset(JsonObject json) {
            if (!json.has("offset")) return this;
            JsonArray value = vector(json, "offset");
            return new Transform(yaw, x + value.get(0).getAsFloat(), y + value.get(1).getAsFloat(), z + value.get(2).getAsFloat());
        }
    }
}
