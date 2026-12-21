package com.arsenalgraft.api;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.handler.codec.DecoderException;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * TemplateSummary - 改造模板的轻量摘要
 *
 * 用于服务端 → 客户端同步「改造库」展示数据。
 * 因为 {@link ModificationRegistry} 只在服务端由数据包填充，
 * 专用服上客户端注册表为空，故需通过 {@code SyncCatalogPacket} 下发本摘要。
 *
 * 名称/描述在服务端已解析为字符串（改造 JSON 使用字面量），客户端直接显示。
 */
public record TemplateSummary(
        net.minecraft.resources.ResourceLocation id,
        String name,
        String nameKey,
        List<String> description,
        List<String> descriptionKeys,
        SlotType slot,
        int chipCost,
        List<TemplateRequirement> requirements,
        List<String> requiredMods,
        List<String> componentTypes,
        ModificationBodyProfile bodyProfile,
        List<String> tags,
        Map<SlotType, Integer> expandsSlots,
        int maxInstallCount
) {
    private static final int MAX_STRING_LIST_SIZE = 128;

    public TemplateSummary {
        maxInstallCount = Math.max(1, maxInstallCount);
    }

    public TemplateSummary(
            net.minecraft.resources.ResourceLocation id,
            String name,
            String nameKey,
            List<String> description,
            List<String> descriptionKeys,
            SlotType slot,
            int chipCost,
            List<TemplateRequirement> requirements,
            List<String> requiredMods,
            List<String> componentTypes,
            ModificationBodyProfile bodyProfile,
            List<String> tags,
            Map<SlotType, Integer> expandsSlots
    ) {
        this(id, name, nameKey, description, descriptionKeys, slot, chipCost, requirements,
                requiredMods, componentTypes, bodyProfile, tags, expandsSlots, 1);
    }

    /** 从完整模板生成摘要。 */
    public static TemplateSummary from(ModificationTemplate template) {
        List<String> desc = new ArrayList<>();
        List<String> descKeys = new ArrayList<>();
        for (var line : template.getDescription()) {
            desc.add(line.getString());
            descKeys.add(componentKey(line));
        }
        List<String> comps = new ArrayList<>(template.getComponents().keySet());
        return new TemplateSummary(
                template.getId(),
                template.getDisplayName().getString(),
                componentKey(template.getDisplayName()),
                desc,
                descKeys,
                template.getSlotType(),
                template.getChipCost(),
                template.getRequirements(),
                List.copyOf(template.getRequiredMods()),
                comps,
                template.getBodyProfile(),
                List.copyOf(template.getTags()),
                Map.copyOf(template.getExpandsSlots()),
                template.getMaxInstallCount()
        );
    }

    /** 取 Component 的翻译 key；字面量返回 null，表示客户端应直接显示文本。 */
    @javax.annotation.Nullable
    private static String componentKey(net.minecraft.network.chat.Component component) {
        if (component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents contents) {
            return contents.getKey();
        }
        return null;
    }

    // ── 网络读写 ──────────────────────────────────────────────────────────────

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeUtf(name);
        buf.writeBoolean(nameKey != null);
        if (nameKey != null) {
            buf.writeUtf(nameKey);
        }
        writeStringList(buf, description);
        writeNullableStringList(buf, descriptionKeys);
        buf.writeEnum(slot);
        buf.writeVarInt(chipCost);
        writeRequirementList(buf, requirements);
        writeStringList(buf, requiredMods);
        writeStringList(buf, componentTypes);
        bodyProfile.write(buf);
        writeStringList(buf, tags);
        buf.writeVarInt(expandsSlots.size());
        for (var entry : expandsSlots.entrySet()) {
            buf.writeEnum(entry.getKey());
            buf.writeVarInt(entry.getValue());
        }
        buf.writeVarInt(maxInstallCount);
    }

    public int encodedTextChars() {
        return name.length()
                + (nameKey == null ? 0 : nameKey.length())
                + description.stream().mapToInt(String::length).sum()
                + descriptionKeys.stream().filter(java.util.Objects::nonNull)
                        .mapToInt(String::length).sum()
                + requirements.stream().mapToInt(TemplateRequirement::encodedTextChars).sum()
                + requiredMods.stream().mapToInt(String::length).sum()
                + componentTypes.stream().mapToInt(String::length).sum()
                + bodyProfile.encodedTextChars()
                + tags.stream().mapToInt(String::length).sum();
    }

    public boolean hasRequiredMods() {
        for (String modId : requiredMods) {
            if (!ArsenalGraft.isModLoaded(modId)) {
                return false;
            }
        }
        return true;
    }

    public String missingRequiredMods() {
        List<String> missing = new ArrayList<>();
        for (String modId : requiredMods) {
            if (!ArsenalGraft.isModLoaded(modId)) {
                missing.add(modId);
            }
        }
        return String.join(", ", missing);
    }

    public static TemplateSummary read(FriendlyByteBuf buf) {
        var id = buf.readResourceLocation();
        String name = buf.readUtf();
        String nameKey = buf.readBoolean() ? buf.readUtf() : null;
        List<String> desc = readStringList(buf);
        List<String> descKeys = readNullableStringList(buf);
        SlotType slot = buf.readEnum(SlotType.class);
        int chipCost = buf.readVarInt();
        List<TemplateRequirement> requirements = readRequirementList(buf);
        List<String> requiredMods = readStringList(buf);
        List<String> comps = readStringList(buf);
        ModificationBodyProfile bodyProfile = ModificationBodyProfile.read(buf);
        List<String> tags = readStringList(buf);
        int expandsSize = buf.readVarInt();
        if (expandsSize < 0 || expandsSize > MAX_STRING_LIST_SIZE) {
            throw new DecoderException("Invalid expandsSlots count: " + expandsSize);
        }
        Map<SlotType, Integer> expandsSlots = new EnumMap<>(SlotType.class);
        for (int i = 0; i < expandsSize; i++) {
            expandsSlots.put(buf.readEnum(SlotType.class), buf.readVarInt());
        }
        int maxInstallCount = buf.readableBytes() > 0 ? buf.readVarInt() : 1;
        return new TemplateSummary(id, name, nameKey, desc, descKeys, slot, chipCost, requirements,
                requiredMods, comps, bodyProfile, tags, expandsSlots, maxInstallCount);
    }

    private static void writeStringList(FriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) {
            buf.writeUtf(s);
        }
    }

    private static void writeNullableStringList(FriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) {
            buf.writeBoolean(s != null);
            if (s != null) {
                buf.writeUtf(s);
            }
        }
    }

    private static List<String> readNullableStringList(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_STRING_LIST_SIZE) {
            throw new DecoderException("Invalid nullable template string list count: " + n);
        }
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(buf.readBoolean() ? buf.readUtf() : null);
        }
        return list;
    }

    private static List<String> readStringList(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_STRING_LIST_SIZE) {
            throw new DecoderException("Invalid template string list count: " + n);
        }
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(buf.readUtf());
        }
        return list;
    }

    private static void writeRequirementList(FriendlyByteBuf buf, List<TemplateRequirement> list) {
        buf.writeVarInt(list.size());
        for (TemplateRequirement requirement : list) {
            requirement.write(buf);
        }
    }

    private static List<TemplateRequirement> readRequirementList(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_STRING_LIST_SIZE) {
            throw new DecoderException("Invalid template requirement count: " + n);
        }
        List<TemplateRequirement> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(TemplateRequirement.read(buf));
        }
        return list;
    }
}
