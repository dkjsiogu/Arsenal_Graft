package com.arsenalgraft.item;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.List;

/** 密封改造培养舱：将改造件实体化为世界内物品，配合临床手术台执行植入与拆卸仪式。 */
public class SealedGraftPodItem extends Item {

    private static final String POD_TAG = "ArsenalGraftPod";
    private static final String KEY_TEMPLATE = "TemplateId";
    private static final String KEY_LEVEL = "Level";
    private static final String KEY_INSTANCE = "Instance";

    public SealedGraftPodItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(ResourceLocation templateId, int level) {
        ItemStack stack = new ItemStack(ArsenalGraft.SEALED_GRAFT_POD.get());
        writePodData(stack, templateId, level);
        return stack;
    }

    public static void writePodData(ItemStack stack, ResourceLocation templateId, int level) {
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag pod = new CompoundTag();
        pod.putString(KEY_TEMPLATE, templateId.toString());
        pod.putInt(KEY_LEVEL, Math.max(1, level));
        root.put(POD_TAG, pod);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    /** 拆卸件整个搬进舱内:武器、等级、组件状态和实例编号随舱走,身上和工坊都不再保留。 */
    public static void writeInstance(ItemStack stack, InstalledModification instance, HolderLookup.Provider provider) {
        writePodData(stack, instance.getTemplateId(), instance.getLevel());
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        root.getCompound(POD_TAG).put(KEY_INSTANCE, instance.serializeNBT(provider));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    /** 舱内携带的原实例;工坊新封装的舱没有实例,返回 null。 */
    @Nullable
    public static InstalledModification instance(ItemStack stack, HolderLookup.Provider provider) {
        if (!hasInstance(stack)) return null;
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return InstalledModification.deserializeNBT(provider, root.getCompound(POD_TAG).getCompound(KEY_INSTANCE));
    }

    public static boolean hasInstance(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return root.getCompound(POD_TAG).contains(KEY_INSTANCE);
    }

    @Nullable
    public static ResourceLocation templateId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!root.contains(POD_TAG)) return null;
        String raw = root.getCompound(POD_TAG).getString(KEY_TEMPLATE);
        return raw.isBlank() ? null : ResourceLocation.tryParse(raw);
    }

    public static int level(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 1;
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!root.contains(POD_TAG)) return 1;
        return Math.max(1, root.getCompound(POD_TAG).getInt(KEY_LEVEL));
    }

    public static boolean isFilled(ItemStack stack) {
        return templateId(stack) != null;
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation id = templateId(stack);
        if (id == null) {
            return Component.translatable("item.arsenalgraft.sealed_graft_pod.empty");
        }
        ModificationTemplate template = ModificationRegistry.getTemplate(id);
        Component inner = template != null
                ? template.getDisplayName()
                : Component.translatable("modification." + id.getNamespace() + "." + id.getPath());
        return Component.translatable("item.arsenalgraft.sealed_graft_pod.filled", inner);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents,
                                TooltipFlag tooltipFlag) {
        ResourceLocation id = templateId(stack);
        if (id == null) {
            tooltipComponents.add(Component.translatable("tooltip.arsenalgraft.pod.empty")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltipComponents.add(Component.translatable("tooltip.arsenalgraft.pod.level", level(stack))
                .withStyle(ChatFormatting.AQUA));
        tooltipComponents.add(Component.translatable("tooltip.arsenalgraft.pod.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
