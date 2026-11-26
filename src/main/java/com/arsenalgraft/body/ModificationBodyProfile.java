package com.arsenalgraft.body;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Data-driven body contract attached to a modification template. */
public record ModificationBodyProfile(
        BodyRoute route,
        BodyStage stage,
        BodyOrganRole role,
        Map<BodyResource, Integer> resources,
        Map<BodyPressure, Integer> governors,
        List<BodySignal> listens,
        List<BodySignal> outputs,
        List<ResourceLocation> consumes,
        Map<String, Double> amplifies,
        String selfClass,
        @Nullable ResourceLocation behaviorId
) {
    private static final int MAX_RESOURCE_ENTRIES = BodyResource.values().length;
    private static final int MAX_PRESSURE_ENTRIES = BodyPressure.values().length;
    private static final int MAX_SIGNAL_ENTRIES = BodySignal.values().length;
    private static final int MAX_CONSUME_ENTRIES = 16;
    private static final int MAX_AMPLIFY_ENTRIES = 8;

    public static final ModificationBodyProfile EMPTY = new ModificationBodyProfile(
            BodyRoute.GENERAL, BodyStage.MID, BodyOrganRole.SUPPORT,
            Map.of(), Map.of(), List.of(), List.of());

    public ModificationBodyProfile {
        resources = copyResourceMap(resources);
        governors = copyPressureMap(governors);
        listens = List.copyOf(listens);
        outputs = List.copyOf(outputs);
        consumes = List.copyOf(consumes);
        amplifies = copyAmplifiesMap(amplifies);
        selfClass = selfClass == null ? "" : selfClass;
    }

    public ModificationBodyProfile(BodyRoute route, BodyStage stage, BodyOrganRole role,
                                   Map<BodyResource, Integer> resources, Map<BodyPressure, Integer> governors,
                                   List<BodySignal> listens, List<BodySignal> outputs) {
        this(route, stage, role, resources, governors, listens, outputs, List.of());
    }

    public ModificationBodyProfile(BodyRoute route, BodyStage stage, BodyOrganRole role,
                                   Map<BodyResource, Integer> resources, Map<BodyPressure, Integer> governors,
                                   List<BodySignal> listens, List<BodySignal> outputs,
                                   List<ResourceLocation> consumes) {
        this(route, stage, role, resources, governors, listens, outputs, consumes, Map.of(), "", null);
    }

    public ModificationBodyProfile(BodyRoute route, BodyStage stage, BodyOrganRole role,
                                   Map<BodyResource, Integer> resources, Map<BodyPressure, Integer> governors,
                                   List<BodySignal> listens, List<BodySignal> outputs,
                                   List<ResourceLocation> consumes,
                                   Map<String, Double> amplifies,
                                   String selfClass) {
        this(route, stage, role, resources, governors, listens, outputs, consumes, amplifies, selfClass, null);
    }

    public boolean hasLoadData() {
        return !resources.isEmpty() || !governors.isEmpty() || !listens.isEmpty() || !outputs.isEmpty()
                || !consumes.isEmpty() || !amplifies.isEmpty() || !selfClass.isEmpty() || behaviorId != null;
    }

    public boolean consumesItem(ResourceLocation item) {
        return consumes.contains(item);
    }

    public boolean hasBehavior(@Nonnull ResourceLocation id) {
        return id.equals(behaviorId);
    }

    public static boolean hasBehavior(@Nonnull Collection<ModificationBodyProfile> profiles,
                                      @Nonnull ResourceLocation id) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.hasBehavior(id)) {
                return true;
            }
        }
        return false;
    }

    public ModificationBodyProfile withBehavior(@Nullable ResourceLocation id) {
        return new ModificationBodyProfile(route, stage, role, resources, governors,
                listens, outputs, consumes, amplifies, selfClass, id);
    }

    public static ModificationBodyProfile fromJson(JsonObject json) {
        if (json == null) {
            return EMPTY;
        }
        BodyRoute route = json.has("route") ? BodyRoute.fromId(json.get("route").getAsString()) : BodyRoute.GENERAL;
        BodyStage stage = json.has("stage") ? BodyStage.fromId(json.get("stage").getAsString()) : BodyStage.MID;
        BodyOrganRole role = json.has("role") ? BodyOrganRole.fromId(json.get("role").getAsString()) : BodyOrganRole.SUPPORT;
        return new ModificationBodyProfile(
                route,
                stage,
                role,
                parseResources(json.getAsJsonObject("resources")),
                parseGovernors(json.getAsJsonObject("governors")),
                parseSignals(json.getAsJsonArray("listens")),
                parseSignals(json.getAsJsonArray("outputs")),
                parseConsumes(json.getAsJsonArray("consumes")),
                parseAmplifies(json.getAsJsonObject("amplifies")),
                parseSelfClass(json),
                parseBehaviorId(json)
        );
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(route);
        buf.writeEnum(stage);
        buf.writeEnum(role);
        writeResourceMap(buf, resources);
        writePressureMap(buf, governors);
        writeSignals(buf, listens);
        writeSignals(buf, outputs);
        writeConsumes(buf, consumes);
        writeAmplifies(buf, amplifies);
        buf.writeUtf(selfClass);
        buf.writeBoolean(behaviorId != null);
        if (behaviorId != null) {
            buf.writeResourceLocation(behaviorId);
        }
    }

    public static ModificationBodyProfile read(FriendlyByteBuf buf) {
        BodyRoute route = buf.readEnum(BodyRoute.class);
        BodyStage stage = buf.readEnum(BodyStage.class);
        BodyOrganRole role = buf.readEnum(BodyOrganRole.class);
        Map<BodyResource, Integer> resources = readResourceMap(buf);
        Map<BodyPressure, Integer> governors = readPressureMap(buf);
        List<BodySignal> listens = readSignals(buf);
        List<BodySignal> outputs = readSignals(buf);
        List<ResourceLocation> consumes = readConsumes(buf);
        Map<String, Double> amplifies = readAmplifies(buf);
        String selfClass = buf.readUtf(64);
        ResourceLocation behaviorId = buf.readBoolean() ? buf.readResourceLocation() : null;
        return new ModificationBodyProfile(route, stage, role, resources, governors, listens, outputs,
                consumes, amplifies, selfClass, behaviorId);
    }

    public int encodedTextChars() {
        int total = route.id().length() + stage.id().length() + role.id().length();
        total += resources.keySet().stream().mapToInt(resource -> resource.id().length()).sum();
        total += governors.keySet().stream().mapToInt(pressure -> pressure.id().length()).sum();
        total += listens.stream().mapToInt(signal -> signal.id().length()).sum();
        total += outputs.stream().mapToInt(signal -> signal.id().length()).sum();
        total += amplifies.keySet().stream().mapToInt(String::length).sum();
        total += selfClass.length();
        if (behaviorId != null) {
            total += behaviorId.toString().length();
        }
        return total;
    }

    private static Map<BodyResource, Integer> parseResources(JsonObject json) {
        Map<BodyResource, Integer> values = new EnumMap<>(BodyResource.class);
        if (json == null) {
            return values;
        }
        for (var entry : json.entrySet()) {
            values.put(BodyResource.fromId(entry.getKey()), Math.max(0, entry.getValue().getAsInt()));
        }
        return values;
    }

    private static Map<BodyPressure, Integer> parseGovernors(JsonObject json) {
        Map<BodyPressure, Integer> values = new EnumMap<>(BodyPressure.class);
        if (json == null) {
            return values;
        }
        for (var entry : json.entrySet()) {
            values.put(BodyPressure.fromId(entry.getKey()), Math.max(0, entry.getValue().getAsInt()));
        }
        return values;
    }

    private static List<BodySignal> parseSignals(JsonArray array) {
        List<BodySignal> values = new ArrayList<>();
        if (array == null) {
            return values;
        }
        for (JsonElement element : array) {
            values.add(BodySignal.fromId(element.getAsString()));
        }
        return values;
    }

    private static List<ResourceLocation> parseConsumes(JsonArray array) {
        List<ResourceLocation> values = new ArrayList<>();
        if (array == null) {
            return values;
        }
        for (JsonElement element : array) {
            ResourceLocation id = ResourceLocation.tryParse(element.getAsString());
            if (id != null) {
                values.add(id);
            }
        }
        return values;
    }

    /**
     * Parses the {@code body.amplifies} object: key = 放大器目标类目, value = 基准速率倍率增量。
     * Rate 只收 {@code (0, 1.0]}:0/负值无意义(不放大),NaN/Inf 丢弃,超上限截到 1.0。
     */
    private static Map<String, Double> parseAmplifies(JsonObject json) {
        Map<String, Double> values = new LinkedHashMap<>();
        if (json == null) {
            return values;
        }
        for (var entry : json.entrySet()) {
            String category = entry.getKey().trim().toLowerCase(Locale.ROOT);
            if (category.isEmpty() || !entry.getValue().isJsonPrimitive()
                    || !entry.getValue().getAsJsonPrimitive().isNumber()) {
                continue;
            }
            double rate = entry.getValue().getAsDouble();
            if (!Double.isFinite(rate) || rate <= 0.0) {
                continue;
            }
            values.put(category, Math.min(1.0D, rate));
        }
        return values;
    }

    private static String parseSelfClass(JsonObject json) {
        if (json == null || !json.has("selfClass") || !json.get("selfClass").isJsonPrimitive()) {
            return "";
        }
        String value = json.get("selfClass").getAsString();
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    @Nullable
    private static ResourceLocation parseBehaviorId(JsonObject json) {
        if (json == null) {
            return null;
        }
        JsonElement raw = json.has("behavior") ? json.get("behavior") : json.get("behavior_id");
        if (raw == null || !raw.isJsonPrimitive()) {
            return null;
        }
        String value = raw.getAsString();
        return value == null || value.isBlank() ? null : ResourceLocation.tryParse(value.trim());
    }

    private static void writeConsumes(FriendlyByteBuf buf, List<ResourceLocation> values) {
        buf.writeVarInt(values.size());
        for (ResourceLocation id : values) {
            buf.writeResourceLocation(id);
        }
    }

    private static List<ResourceLocation> readConsumes(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_CONSUME_ENTRIES) {
            throw new DecoderException("Body profile consume list is too large: " + count);
        }
        List<ResourceLocation> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(buf.readResourceLocation());
        }
        return values;
    }

    private static void writeAmplifies(FriendlyByteBuf buf, Map<String, Double> values) {
        buf.writeVarInt(values.size());
        for (var entry : values.entrySet()) {
            buf.writeUtf(entry.getKey());
            buf.writeDouble(entry.getValue());
        }
    }

    private static Map<String, Double> readAmplifies(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_AMPLIFY_ENTRIES) {
            throw new DecoderException("Body profile amplify map is too large: " + count);
        }
        Map<String, Double> values = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            values.put(buf.readUtf(64), buf.readDouble());
        }
        return values;
    }

    private static Map<String, Double> copyAmplifiesMap(Map<String, Double> input) {
        Map<String, Double> copy = new LinkedHashMap<>();
        copy.putAll(input);
        return Map.copyOf(copy);
    }

    private static void writeResourceMap(FriendlyByteBuf buf, Map<BodyResource, Integer> values) {
        buf.writeVarInt(values.size());
        for (var entry : values.entrySet()) {
            buf.writeEnum(entry.getKey());
            buf.writeVarInt(entry.getValue());
        }
    }

    private static void writePressureMap(FriendlyByteBuf buf, Map<BodyPressure, Integer> values) {
        buf.writeVarInt(values.size());
        for (var entry : values.entrySet()) {
            buf.writeEnum(entry.getKey());
            buf.writeVarInt(entry.getValue());
        }
    }

    private static void writeSignals(FriendlyByteBuf buf, List<BodySignal> values) {
        buf.writeVarInt(values.size());
        for (BodySignal signal : values) {
            buf.writeEnum(signal);
        }
    }

    private static Map<BodyResource, Integer> readResourceMap(FriendlyByteBuf buf) {
        Map<BodyResource, Integer> values = new EnumMap<>(BodyResource.class);
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_RESOURCE_ENTRIES) {
            throw new DecoderException("Body profile resource map is too large: " + count);
        }
        for (int i = 0; i < count; i++) {
            values.put(buf.readEnum(BodyResource.class), buf.readVarInt());
        }
        return values;
    }

    private static Map<BodyPressure, Integer> readPressureMap(FriendlyByteBuf buf) {
        Map<BodyPressure, Integer> values = new EnumMap<>(BodyPressure.class);
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_PRESSURE_ENTRIES) {
            throw new DecoderException("Body profile pressure map is too large: " + count);
        }
        for (int i = 0; i < count; i++) {
            values.put(buf.readEnum(BodyPressure.class), buf.readVarInt());
        }
        return values;
    }

    private static List<BodySignal> readSignals(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_SIGNAL_ENTRIES) {
            throw new DecoderException("Body profile signal list is too large: " + count);
        }
        List<BodySignal> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(buf.readEnum(BodySignal.class));
        }
        return values;
    }

    private static Map<BodyResource, Integer> copyResourceMap(Map<BodyResource, Integer> input) {
        Map<BodyResource, Integer> copy = new EnumMap<>(BodyResource.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }

    private static Map<BodyPressure, Integer> copyPressureMap(Map<BodyPressure, Integer> input) {
        Map<BodyPressure, Integer> copy = new EnumMap<>(BodyPressure.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }
}
