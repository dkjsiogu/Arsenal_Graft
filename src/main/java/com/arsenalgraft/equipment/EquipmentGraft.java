package com.arsenalgraft.equipment;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.combat.WeaponUtils;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.Unbreakable;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 武器、防具、护盾与工具的实例印记（V2）、自由改道、意志词条铭刻与保留磨损的原语。 */
public final class EquipmentGraft {
    public static final int MAX_LEVEL = 6;
    public static final int FORMAT_VERSION = 2;
    private static final String KEY = "ArsenalGraftEquipment";
    private static final long[] MATERIALS = {4, 24, 96, 384, 1536, 6144};
    private static final double[] WEAPON_GAIN = {0.15, 0.30, 0.50, 0.75, 1.00, 1.30};

    public record Imprint(UUID id, RiftRitualRoute route, int level, int baseDurability) {}
    public record ImprintV2(UUID id, RiftRitualRoute route, int level, int baseDurability,
                            int version, List<EquipmentAxiom> axioms, int revision) {}
    public record Quote(RiftRitualRoute route, int level, List<TemplateRequirement> materials,
                        GraftTier tier, int chips, boolean repair) {}

    private EquipmentGraft() {}

    @Nullable
    public static Imprint read(ItemStack stack) {
        ImprintV2 v2 = readV2(stack);
        return v2 == null ? null : new Imprint(v2.id(), v2.route(), v2.level(), v2.baseDurability());
    }

    @Nullable
    public static ImprintV2 readV2(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
        int level = tag.getInt("Level");
        if (!tag.hasUUID("Id") || level < 1 || level > MAX_LEVEL) return null;
        RiftRitualRoute matched = null;
        for (var route : RiftRitualRoute.values()) {
            if (route.id().equals(tag.getString("Route"))) {
                matched = route;
                break;
            }
        }
        if (matched == null) return null;
        int version = tag.contains("Version") ? tag.getInt("Version") : 1;
        int revision = Math.max(0, tag.getInt("Revision"));
        List<EquipmentAxiom> axioms = new ArrayList<>();
        if (tag.contains("Axioms", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Axioms", Tag.TAG_STRING);
            for (int i = 0; i < list.size() && axioms.size() < EquipmentAxiom.MAX_SLOTS; i++) {
                EquipmentAxiom axiom = EquipmentAxiom.byId(list.getString(i));
                if (axiom != null && !axioms.contains(axiom)) {
                    axioms.add(axiom);
                }
            }
        }
        return new ImprintV2(tag.getUUID("Id"), matched, level, Math.max(0, tag.getInt("BaseDurability")),
                version, List.copyOf(axioms), revision);
    }

    private static CompoundTag rawImprintTag(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return new CompoundTag();
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
    }

    public static List<EquipmentAxiom> readAxioms(ItemStack stack) {
        ImprintV2 v2 = readV2(stack);
        return v2 == null ? List.of() : v2.axioms();
    }

    public static int readRevision(ItemStack stack) {
        ImprintV2 v2 = readV2(stack);
        return v2 == null ? 0 : v2.revision();
    }

    public static boolean isToolItem(ItemStack stack) {
        return stack.getItem() instanceof DiggerItem || stack.getItem() instanceof ShearsItem;
    }

    public static boolean isShieldItem(ItemStack stack) {
        return stack.getItem() instanceof ShieldItem;
    }

    public static boolean eligible(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() == 1 && stack.getMaxStackSize() == 1
                && (armorSlot(stack) != null
                    || stack.getItem() instanceof ProjectileWeaponItem
                    || WeaponUtils.isWeapon(stack)
                    || isShieldItem(stack)
                    || isToolItem(stack));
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

    /** 在物品副本上完成改造；原名称、附魔、词条和其他组件保留，升级不能修复已有磨损。 */
    @Nullable
    public static ItemStack apply(ItemStack original, Quote quote) {
        if (quote == null || !quote.equals(quote(original, quote.route(), quote.repair()))) return null;
        ItemStack result = original.copy();
        if (quote.repair()) { result.setDamageValue(0); return result; }
        ImprintV2 old = readV2(original);
        int base = old == null ? original.getMaxDamage() : old.baseDurability();
        if (base > 0 && !result.has(DataComponents.UNBREAKABLE)) {
            int maximum = (int) Math.min(Integer.MAX_VALUE, (long) base * (quote.level() + 1));
            int worn = (int) Math.ceil(original.getDamageValue() * (double) maximum / Math.max(1, original.getMaxDamage()));
            result.set(DataComponents.MAX_DAMAGE, maximum);
            result.setDamageValue(worn);
        } else if (base > 0) {
            int maximum = (int) Math.min(Integer.MAX_VALUE, (long) base * (quote.level() + 1));
            result.set(DataComponents.MAX_DAMAGE, maximum);
        }
        CompoundTag prevTag = rawImprintTag(original);
        writeImprintTag(result,
                old == null ? UUID.randomUUID() : old.id(),
                quote.route(),
                quote.level(),
                base,
                old == null ? List.of() : old.axioms(),
                old == null ? 1 : old.revision() + 1,
                prevTag.getBoolean("EternalOwned"),
                prevTag.getInt("PreEternalDamage"));
        return result;
    }

    /** 自由改道（WillTier II+ 调用）：零损耗切换路线，严格保留 Id、等级、词条、附魔与当前磨损比例（绝不免费修耐久）。 */
    @Nullable
    public static ItemStack reforgeRoute(ItemStack original, RiftRitualRoute newRoute) {
        if (newRoute == null || !eligible(original)) return null;
        ImprintV2 old = readV2(original);
        if (old == null || old.route() == newRoute) return null;
        ItemStack result = original.copy();
        CompoundTag prevTag = rawImprintTag(original);
        writeImprintTag(result, old.id(), newRoute, old.level(), old.baseDurability(),
                old.axioms(), old.revision() + 1,
                prevTag.getBoolean("EternalOwned"),
                prevTag.getInt("PreEternalDamage"));
        return result;
    }

    /** 随心铭刻/卸下意志词条；ETERNAL_EDGE 仅在原物品本无 UNBREAKABLE 时接管并在卸下时还原原磨损。 */
    @Nullable
    public static ItemStack toggleAxiom(ItemStack original, EquipmentAxiom axiom, int maxSlots) {
        if (axiom == null || !eligible(original)) return null;
        ImprintV2 old = readV2(original);
        if (old == null) return null;
        List<EquipmentAxiom> next = new ArrayList<>(old.axioms());
        boolean removing = next.contains(axiom);
        if (removing) {
            next.remove(axiom);
        } else {
            if (next.size() >= Math.min(EquipmentAxiom.MAX_SLOTS, Math.max(0, maxSlots))) {
                return null;
            }
            next.add(axiom);
        }
        ItemStack result = original.copy();
        CompoundTag prevTag = rawImprintTag(original);
        boolean eternalOwned = prevTag.getBoolean("EternalOwned");
        int preEternalDamage = Math.max(0, prevTag.getInt("PreEternalDamage"));
        if (axiom == EquipmentAxiom.ETERNAL_EDGE) {
            if (removing) {
                if (eternalOwned) {
                    result.remove(DataComponents.UNBREAKABLE);
                    if (result.getMaxDamage() > 0) {
                        result.setDamageValue(Math.min(result.getMaxDamage(), preEternalDamage));
                    }
                }
                eternalOwned = false;
                preEternalDamage = 0;
            } else {
                if (!result.has(DataComponents.UNBREAKABLE)) {
                    eternalOwned = true;
                    preEternalDamage = Math.max(0, result.getDamageValue());
                    result.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
                    result.setDamageValue(0);
                } else {
                    eternalOwned = false;
                    preEternalDamage = 0;
                }
            }
        }
        writeImprintTag(result, old.id(), old.route(), old.level(), old.baseDurability(),
                next, old.revision() + 1, eternalOwned, preEternalDamage);
        return result;
    }

    private static void writeImprintTag(ItemStack target, UUID id, RiftRitualRoute route, int level,
                                        int baseDurability, List<EquipmentAxiom> axioms, int revision,
                                        boolean eternalOwned, int preEternalDamage) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putString("Route", route.id());
        tag.putInt("Level", level);
        tag.putInt("BaseDurability", baseDurability);
        tag.putInt("Version", FORMAT_VERSION);
        tag.putInt("Revision", revision);
        if (eternalOwned) {
            tag.putBoolean("EternalOwned", true);
            tag.putInt("PreEternalDamage", Math.max(0, preEternalDamage));
        }
        if (!axioms.isEmpty()) {
            ListTag list = new ListTag();
            for (EquipmentAxiom axiom : axioms) {
                list.add(StringTag.valueOf(axiom.id()));
            }
            tag.put("Axioms", list);
        }
        CompoundTag root = target.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        root.put(KEY, tag);
        target.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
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
        if (isToolItem(stack)) {
            return net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_tool",
                    level * 15, net.minecraft.network.chat.Component.translatable(routeNameKey(route)));
        }
        if (isShieldItem(stack)) {
            return net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_shield",
                    level * 2, net.minecraft.network.chat.Component.translatable(routeNameKey(route)));
        }
        long gainPct = Math.round(weaponGain(level) * 100);
        return switch (route) {
            case MECHANICAL -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_mech", gainPct, String.format(java.util.Locale.ROOT, "%.1f", level / 10.0));
            case MAGIC -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_magic", gainPct, level * 20);
            case FLESH -> net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.equip.benefit_weapon_flesh", gainPct, level * 4);
        };
    }

    public static String benefits(ItemStack stack, RiftRitualRoute route, int level) {
        if (armorSlot(stack) != null) return switch (route) {
            case MECHANICAL -> "装甲 +" + level * 2 + " · 韧性 +" + level + " · 抗击退";
            case MAGIC -> "护甲 +" + level + " · 韧性 +" + level + " · 魔能上限 +" + level * 20;
            case FLESH -> "护甲 +" + level + " · 韧性 +" + level + " · 步速 +" + level + "%";
        };
        if (isToolItem(stack)) return "挖掘速度 +" + level * 15 + "% · 可铭刻意志词条";
        if (isShieldItem(stack)) return "格挡抗性 +" + level * 2 + "% · 可铭刻意志词条";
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
