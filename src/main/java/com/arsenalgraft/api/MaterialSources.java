package com.arsenalgraft.api;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 「这类材料从哪来」的唯一真源:开局引导面板与缺料理由都从这里取。
 *
 * <p>铜/煤/铁/羊毛的产地本来要在两处各写一遍——引导面板教玩家去哪挖,改造被拒时又要说清
 * 缺的那一样去哪找。两处一旦分叉,玩家会先按面板去挖、再被报价说成另一种材料,
 * 而这两处恰好是开局最需要看懂的地方。所以按物品注册 ID 建一张表,文案全部走语言键。</p>
 *
 * <p>同一材料的不同形态共用一条提示(原矿、深板岩变种、粗矿、锭说的是同一件事),
 * 否则玩家挖到粗铜却被告知"铜矿石在地下",只会更迷惑。</p>
 */
public final class MaterialSources {

    private static final String PREFIX = "hint.arsenalgraft.material_source.";

    /** 表里查不到时的兜底提示键。 */
    public static final String GENERIC_KEY = PREFIX + "generic";

    public static final String COPPER_KEY = PREFIX + "copper";
    public static final String COAL_KEY = PREFIX + "coal";
    public static final String IRON_KEY = PREFIX + "iron";
    public static final String WOOL_KEY = PREFIX + "wool";
    public static final String BASIC_CHIP_KEY = PREFIX + "graft_basic";
    public static final String RESONANT_CHIP_KEY = PREFIX + "graft_resonant";
    public static final String AXIOM_CHIP_KEY = PREFIX + "graft_axiom";

    /** 首个改造与临床手术台要的基础材料,引导面板按这个顺序教"去哪找"。 */
    public static final List<String> OPENING_KEYS =
            List.of(COPPER_KEY, COAL_KEY, IRON_KEY, WOOL_KEY, BASIC_CHIP_KEY);

    private static final Map<ResourceLocation, String> BY_ITEM = buildTable();

    private MaterialSources() {
    }

    private static Map<ResourceLocation, String> buildTable() {
        Map<ResourceLocation, String> table = new LinkedHashMap<>();
        put(table, COPPER_KEY, "copper_ore", "deepslate_copper_ore", "raw_copper", "copper_ingot");
        put(table, COAL_KEY, "coal_ore", "deepslate_coal_ore", "coal");
        put(table, IRON_KEY, "iron_ore", "deepslate_iron_ore", "raw_iron", "iron_ingot");
        put(table, WOOL_KEY, "white_wool", "light_gray_wool", "gray_wool", "black_wool",
                "brown_wool", "red_wool", "orange_wool", "yellow_wool",
                "lime_wool", "green_wool", "cyan_wool", "light_blue_wool",
                "blue_wool", "purple_wool", "magenta_wool", "pink_wool");
        put(table, BASIC_CHIP_KEY, "arsenalgraft:graft");
        put(table, RESONANT_CHIP_KEY, "arsenalgraft:graft_resonant");
        put(table, AXIOM_CHIP_KEY, "arsenalgraft:graft_axiom");
        for (String id : List.of(
                "amethyst_shard", "apple", "beef", "bone", "chest",
                "cobblestone", "compass", "echo_shard", "ender_pearl", "feather", "ghast_tear", "glass",
                "glistering_melon_slice", "gold_ingot", "golden_apple", "gunpowder", "ink_sac",
                "iron_sword", "kelp", "lapis_lazuli", "leather", "netherite_scrap", "oak_log",
                "paper", "phantom_membrane", "pointed_dripstone", "pufferfish", "rabbit_hide",
                "redstone", "rotten_flesh", "sand", "shulker_shell", "string", "sugar",
                "wheat", "writable_book")) {
            put(table, PREFIX + id, id);
        }
        return Map.copyOf(table);
    }

    private static void put(Map<ResourceLocation, String> table, String key, String... items) {
        for (String item : items) {
            table.put(item.contains(":") ? ResourceLocation.parse(item)
                    : ResourceLocation.withDefaultNamespace(item), key);
        }
    }

    /** 该物品的产地提示键;表里没有就走兜底。 */
    public static String keyFor(ResourceLocation item) {
        return BY_ITEM.getOrDefault(item, GENERIC_KEY);
    }

    /** 语言覆盖测试用:这张表可能引用到的全部提示键。 */
    public static Set<String> allKeys() {
        Set<String> keys = new TreeSet<>(BY_ITEM.values());
        keys.add(GENERIC_KEY);
        return keys;
    }
}
