package com.arsenalgraft.api;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.handler.codec.DecoderException;

import java.util.ArrayList;
import java.util.List;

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
        List<String> description,
        SlotType slot,
        int chipCost,
        List<TemplateRequirement> requirements,
        boolean requiresAxiomCore,
        List<String> requiredMods,
        List<String> componentTypes,
        ModificationBodyProfile bodyProfile
) {
    private static final int MAX_STRING_LIST_SIZE = 128;

    /** 从完整模板生成摘要。 */
    public static TemplateSummary from(ModificationTemplate template) {
        List<String> desc = new ArrayList<>();
        for (var line : template.getDescription()) {
            desc.add(line.getString());
        }
        List<String> comps = new ArrayList<>(template.getComponents().keySet());
        return new TemplateSummary(
                template.getId(),
                template.getDisplayName().getString(),
                desc,
                template.getSlotType(),
                template.getChipCost(),
                template.getRequirements(),
                template.requiresAxiomCore(),
                List.copyOf(template.getRequiredMods()),
                comps,
                template.getBodyProfile()
        );
    }

    // ── 网络读写 ──────────────────────────────────────────────────────────────

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeUtf(name);
        writeStringList(buf, description);
        buf.writeEnum(slot);
        buf.writeVarInt(chipCost);
        writeRequirementList(buf, requirements);
        buf.writeBoolean(requiresAxiomCore);
        writeStringList(buf, requiredMods);
        writeStringList(buf, componentTypes);
        bodyProfile.write(buf);
    }

    public int encodedTextChars() {
        return name.length()
                + description.stream().mapToInt(String::length).sum()
                + requirements.stream().mapToInt(TemplateRequirement::encodedTextChars).sum()
                + requiredMods.stream().mapToInt(String::length).sum()
                + componentTypes.stream().mapToInt(String::length).sum()
                + bodyProfile.encodedTextChars();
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
        List<String> desc = readStringList(buf);
        SlotType slot = buf.readEnum(SlotType.class);
        int chipCost = buf.readVarInt();
        List<TemplateRequirement> requirements = readRequirementList(buf);
        boolean requires = buf.readBoolean();
        List<String> requiredMods = readStringList(buf);
        List<String> comps = readStringList(buf);
        ModificationBodyProfile bodyProfile = ModificationBodyProfile.read(buf);
        return new TemplateSummary(id, name, desc, slot, chipCost, requirements,
                requires, requiredMods, comps, bodyProfile);
    }

    private static void writeStringList(FriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) {
            buf.writeUtf(s);
        }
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
