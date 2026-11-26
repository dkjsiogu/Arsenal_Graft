package com.arsenalgraft.equipment;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.combat.WeaponUtils;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** 武器与防具的实例印记、逐级报价和保留磨损的改造原语。 */
public final class EquipmentGraft {
    public static final int MAX_LEVEL = 6;
    private static final String KEY = "ArsenalGraftEquipment";
    private static final long[] MATERIALS = {4, 64, 512, 4096, 32768, 262144};
    private static final double[] WEAPON_GAIN = {0.25, 0.6, 1.2, 2.0, 3.5, 5.0};

    public record Imprint(UUID id, RiftRitualRoute route, int level, int baseDurability) {}
    public record Quote(RiftRitualRoute route, int level, List<TemplateRequirement> materials,
                        GraftTier tier, int chips, boolean repair) {}

    private EquipmentGraft() {}

    @Nullable
    public static Imprint read(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
        int level = tag.getInt("Level");
        if (!tag.hasUUID("Id") || level < 1 || level > MAX_LEVEL) return null;
        for (var route : RiftRitualRoute.values()) if (route.id().equals(tag.getString("Route")))
            return new Imprint(tag.getUUID("Id"), route, level, Math.max(0, tag.getInt("BaseDurability")));
        return null;
    }

    public static boolean eligible(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() == 1 && stack.getMaxStackSize() == 1
                && (armorSlot(stack) != null || stack.getItem() instanceof ProjectileWeaponItem || WeaponUtils.isWeapon(stack));
    }

    @Nullable
    public static EquipmentSlot armorSlot(ItemStack stack) {
        if (stack.getItem() instanceof ArmorItem armor) return armor.getEquipmentSlot();
        EquipmentSlot slot = stack.getEquipmentSlot();
        return slot != null && slot.isArmor() && stack.isDamageableItem() ? slot : null;
    }

    @Nullable
    public static Quote quote(ItemStack stack, RiftRitualRoute route, boolean repair) {
        if (!eligible(stack)) return null;
        Imprint old = read(stack);
        if (old != null) route = old.route();
        int level = old == null ? 1 : old.level() + (repair ? 0 : 1);
        if (level > MAX_LEVEL || repair && (old == null || !stack.isDamaged())) return null;
        long primary = MATERIALS[level - 1];
        if (repair) primary = Math.max(1, (long) Math.ceil(primary * (double) stack.getDamageValue() / stack.getMaxDamage() / 4));
        String material = switch (route) {
            case MECHANICAL -> "iron_ingot";
            case MAGIC -> "lapis_lazuli";
            case FLESH -> "leather";
        };
        String support = switch (route) {
            case MECHANICAL -> "copper_ingot";
            case MAGIC -> "redstone";
            case FLESH -> "wheat";
        };
        return new Quote(route, level, List.of(requirement(material, primary), requirement(support, primary)),
                level <= 2 ? GraftTier.BASIC : level <= 4 ? GraftTier.RESONANT : GraftTier.AXIOM,
                repair ? 0 : Math.max(1, level), repair);
    }

    /** 在物品副本上完成改造；原名称、附魔和其他组件保留，升级不能修复已有磨损。 */
    @Nullable
    public static ItemStack apply(ItemStack original, Quote quote) {
        if (quote == null || !quote.equals(quote(original, quote.route(), quote.repair()))) return null;
        ItemStack result = original.copy();
        if (quote.repair()) { result.setDamageValue(0); return result; }
        Imprint old = read(original);
        int base = old == null ? original.getMaxDamage() : old.baseDurability();
        if (base > 0) {
            int maximum = (int) Math.min(Integer.MAX_VALUE, (long) base * (quote.level() + 1));
            int worn = (int) Math.ceil(original.getDamageValue() * (double) maximum / Math.max(1, original.getMaxDamage()));
            result.set(DataComponents.MAX_DAMAGE, maximum);
            result.setDamageValue(worn);
        }
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", old == null ? UUID.randomUUID() : old.id());
        tag.putString("Route", quote.route().id());
        tag.putInt("Level", quote.level());
        tag.putInt("BaseDurability", base);
        CompoundTag root = result.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        root.put(KEY, tag);
        result.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
        return result;
    }

    public static double weaponGain(int level) { return WEAPON_GAIN[level - 1]; }

    public static String routeNameKey(RiftRitualRoute route) {
        return switch (route) {
            case MECHANICAL -> "gui.arsenalgraft.equip.route_mechanical";
            case MAGIC -> "gui.arsenalgraft.equip.route_magic";
            case FLESH -> "gui.arsenalgraft.equip.route_flesh";
        };
    }

    public static net.minecraft.network.chat.Component benefitsComponent(ItemStack stack, RiftRitualRoute route, int level) {
        if (armorSlot(stack) != null) return switch (route) {
            case MECHANICAL -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_armor_mech", level * 2, level);
            case MAGIC -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_armor_magic", level, level, level * 20);
            case FLESH -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_armor_flesh", level, level, level);
        };
        long gainPct = Math.round(weaponGain(level) * 100);
        return switch (route) {
            case MECHANICAL -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_mech", gainPct, String.format(java.util.Locale.ROOT, "%.1f", level / 10.0));
            case MAGIC -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_magic", gainPct, level * 20);
            case FLESH -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_flesh", gainPct, level * 4);
        };
    }

    public static String routeName(RiftRitualRoute route) {
        return switch (route) {
            case MECHANICAL -> "机械";
            case MAGIC -> "魔法";
            case FLESH -> "基因";
        };
    }

    public static String benefits(ItemStack stack, RiftRitualRoute route, int level) {
        if (armorSlot(stack) != null) return switch (route) {
            case MECHANICAL -> "装甲 +" + level * 2 + " · 韧性 +" + level + " · 抗击退";
            case MAGIC -> "护甲 +" + level + " · 韧性 +" + level + " · 魔能上限 +" + level * 20;
            case FLESH -> "护甲 +" + level + " · 韧性 +" + level + " · 步速 +" + level + "%";
        };
        return "载体攻击 +" + Math.round(weaponGain(level) * 100) + "%" + switch (route) {
            case MECHANICAL -> " · 冲击击退 +" + level / 10.0;
            case MAGIC -> " · 魔能上限 +" + level * 20;
            case FLESH -> " · 攻速 +" + level * 4 + "%";
        };
    }

    private static TemplateRequirement requirement(String item, long amount) {
        return new TemplateRequirement(ResourceLocation.withDefaultNamespace(item), amount);
    }
}
