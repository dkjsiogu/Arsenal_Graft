#!/usr/bin/env python3
"""从已审定报价与原版资源包生成征服数据，并保留逐来源审计清单。"""

import argparse
import csv
import gzip
import io
import json
import struct
from fractions import Fraction
from collections import Counter, defaultdict
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
DESIGN = ROOT / "helloagents/plan/202609100045_dimension-conquest"
DATA = ROOT / "src/main/resources/data/arsenalgraft"
OUT = DATA / "conquest"
NETHER = {"nether_wastes", "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas"}
END = {"the_end", "end_highlands", "end_midlands", "end_barrens", "small_end_islands"}
OMIT = {"air", "cave_air", "void_air", "structure_void", "structure_block", "jigsaw", "light", "barrier"}
ALIASES = {
    "ancient_debris": "netherite_scrap", "nether_gold_ore": "gold_ingot", "nether_quartz_ore": "quartz",
    "amethyst_block": "amethyst_shard", "amethyst_cluster": "amethyst_shard",
    "chorus_plant": "chorus_fruit", "chorus_flower": "chorus_fruit", "popped_chorus_fruit": "chorus_fruit",
    "kelp_plant": "kelp", "dried_kelp": "kelp", "dried_kelp_block": "kelp",
    "redstone_wire": "redstone", "tripwire": "string", "wheat_seeds": "wheat",
    "carrots": "carrot", "potatoes": "potato", "beetroots": "beetroot",
    "sweet_berry_bush": "sweet_berries", "cave_vines": "glow_berries", "cave_vines_plant": "glow_berries",
    "pumpkin_stem": "pumpkin", "attached_pumpkin_stem": "pumpkin", "melon_stem": "melon_slice",
    "attached_melon_stem": "melon_slice", "melon": "melon_slice", "cocoa": "cocoa_beans",
    "piston_head": "piston", "wall_torch": "torch", "redstone_wall_torch": "redstone_torch",
    "soul_wall_torch": "soul_torch", "tall_seagrass": "seagrass", "bamboo_sapling": "bamboo",
    "big_dripleaf_stem": "big_dripleaf", "redstone_wire": "redstone", "tripwire": "string",
}
for metal, item in {"iron": "iron_ingot", "copper": "copper_ingot", "gold": "gold_ingot",
                    "coal": "coal", "diamond": "diamond", "emerald": "emerald",
                    "lapis": "lapis_lazuli", "redstone": "redstone"}.items():
    for form in (f"{metal}_ore", f"deepslate_{metal}_ore", f"{metal}_block", f"raw_{metal}", f"raw_{metal}_block"):
        ALIASES[form] = item
for wood in ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "crimson", "warped"):
    log = f"{wood}_{'stem' if wood in {'crimson', 'warped'} else 'log'}"
    for form in (f"{wood}_wood", f"{wood}_hyphae", f"{wood}_planks", f"stripped_{wood}_wood",
                 f"stripped_{wood}_hyphae", f"stripped_{log}"):
        ALIASES[form] = log
for meat in ("beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon"):
    ALIASES[f"cooked_{meat}"] = meat
for color in ("white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black").split():
    ALIASES[f"{color}_wall_banner"] = f"{color}_banner"
for wood in ("oak spruce birch jungle acacia dark_oak mangrove cherry bamboo crimson warped").split():
    ALIASES[f"{wood}_wall_sign"] = f"{wood}_sign"
    ALIASES[f"{wood}_wall_hanging_sign"] = f"{wood}_hanging_sign"
for head in ("skeleton_skull wither_skeleton_skull zombie_head player_head creeper_head dragon_head piglin_head").split():
    ALIASES[head.replace("_skull", "_wall_skull").replace("_head", "_wall_head")] = head


def write_json(path, value):
    """以稳定顺序写入 UTF-8 资源。"""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def prices(balance):
    """逐条落实审定报价；没有报价的升级视为生成失败。"""
    quotes = defaultdict(dict)
    with (DESIGN / "prices.csv").open(encoding="utf-8", newline="") as source:
        for row in csv.DictReader(source):
            quote = quotes[row["template_id"]].setdefault(int(row["target_level"]), {
                "requirements": [], "chip": row["chip_id"], "chips": int(row["chip_count"])})
            quote["requirements"].append({"item": row["item_id"], "count": int(row["count"])})
    for path in sorted((DATA / "arsenal_modifications").glob("*.json")):
        template = json.loads(path.read_text(encoding="utf-8"))
        levels = quotes[path.stem]
        template["requirements"] = levels[1]["requirements"]
        template["chipCost"] = levels[1]["chips"]
        if "levelable" in template:
            template["levelable"]["upgrades"] = [
                {"level": level, "requirements": levels[level]["requirements"]}
                for level in range(2, template["levelable"]["maxLevel"] + 1)]
        write_json(path, template)
    write_json(OUT / "sacrifices.json", balance["sacrifices"])
    write_json(OUT / "battles.json", balance["battles"])


def read_nbt(raw):
    """读取原版结构调色板所需的标准大端 NBT，不执行任何游戏内容。"""
    source = io.BytesIO(gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw)

    def number(fmt):
        return struct.unpack(">" + fmt, source.read(struct.calcsize(fmt)))[0]

    def string():
        return source.read(number("H")).decode("utf-8")

    def payload(kind):
        if kind in {1, 2, 3, 4, 5, 6}:
            return number({1: "b", 2: "h", 3: "i", 4: "q", 5: "f", 6: "d"}[kind])
        if kind == 7:
            return source.read(number("i"))
        if kind == 8:
            return string()
        if kind == 9:
            child, size = number("b"), number("i")
            return [payload(child) for _ in range(size)]
        if kind == 10:
            result = {}
            while (child := number("b")) != 0:
                name = string()
                result[name] = payload(child)
            return result
        if kind in {11, 12}:
            return [number("i" if kind == 11 else "q") for _ in range(number("i"))]
        raise ValueError(f"Unsupported NBT type: {kind}")

    kind = number("b")
    string()
    return payload(kind)


def visit(value):
    """遍历来源数据的值，保留对象形状以识别方块和物品。"""
    yield value
    if isinstance(value, dict):
        for child in value.values():
            yield from visit(child)
    elif isinstance(value, list):
        for child in value:
            yield from visit(child)


def structure_dimensions(name):
    if "end_city" in name:
        return ["the_end"]
    if "ruined_portal" in name:
        return ["overworld", "the_nether"]
    if any(part in name for part in ("bastion", "nether_bridge", "nether_fossil")):
        return ["the_nether"]
    return ["overworld"]


def complete_native_products(rows, pending, recipes, tags, forms):
    """保留有真实来源而无法由本维度原料制造的成品，不从整个物品注册表新增来源。"""
    def choices(value, seen=None):
        seen = set() if seen is None else seen
        if isinstance(value, list):
            return set().union(*(choices(item, seen.copy()) for item in value))
        if "item" in value:
            return {value["item"]}
        tag = value.get("tag", "").removeprefix("minecraft:")
        if not tag or tag in seen:
            return set()
        seen.add(tag)
        result = set()
        for item in tags.get(tag, []):
            item = item["id"] if isinstance(item, dict) else item
            result.update(choices({"tag": item[1:]}, seen.copy()) if item.startswith("#") else {item})
        return result

    transforms = []
    for recipe in recipes.values():
        output = recipe.get("result", {})
        if not isinstance(output, dict) or "id" not in output or "components" in output:
            continue
        kind = recipe["type"].removeprefix("minecraft:")
        ingredients = []
        if kind == "crafting_shaped":
            ingredients = list(recipe["key"].values())
        elif kind == "crafting_shapeless":
            ingredients = recipe["ingredients"]
        elif kind in {"stonecutting", "smelting", "blasting", "smoking", "campfire_cooking"}:
            ingredients = [recipe["ingredient"]]
        elif kind == "smithing_transform":
            ingredients = [recipe[key] for key in ("template", "base", "addition")]
        if ingredients:
            transforms.append((output["id"], [choices(item) for item in ingredients]))
    for item, form in forms.items():
        if "cost" in form:
            transforms.append(("minecraft:" + item, [{value} for value in form["cost"]]))
    available = defaultdict(set)
    for row in rows:
        item = row["resource"]
        if item.startswith("arsenalgraft:enchanted/"):
            item = "minecraft:" + item.split("/")[1]
        elif item.startswith("arsenalgraft:block/"):
            item = "minecraft:" + item.split("/")[1]
        available[row["dimension"]].add(item)
    containers = {"water": "water_bucket", "lava": "lava_bucket", "powder_snow": "powder_snow_bucket",
                  "milk": "milk_bucket", "honey": "honey_bottle"}
    for fluid, product in containers.items():
        transforms.append(("minecraft:" + product, [{"arsenalgraft:fluid/" + fluid},
                {"minecraft:glass_bottle" if fluid == "honey" else "minecraft:bucket"}]))
    for obtained in available.values():
        previous = -1
        while previous != len(obtained):
            previous = len(obtained)
            for output, ingredients in transforms:
                if all(options & obtained for options in ingredients):
                    obtained.add(output)
    native = []
    for dimension, family, category, stage, provenance in pending:
        if "minecraft:" + family in available["minecraft:" + dimension]:
            continue
        row = {"dimension": "minecraft:" + dimension, "resource": "minecraft:" + family,
               "category": category, "stage": stage, "lost_with": [],
               "origin": sorted(provenance)[0], "origins": sorted(provenance)}
        rows.append(row)
        native.append({"dimension": dimension, "item": family, "reason": "有本地自然来源；原料闭包无法制造"})
    return native


def catalogue(pack, client, balance):
    """由生态、世界生成、结构和战利品给出来源，注册表仅用于核对交付形态。"""
    natural = defaultdict(lambda: defaultdict(set))
    creatures = defaultdict(set)
    origins = defaultdict(set)
    source_stages = {}
    enchanted = defaultdict(dict)
    potions = defaultdict(set)
    data = {name: json.loads(pack.read(name)) for name in pack.namelist()
            if name.startswith("data/minecraft/") and name.endswith(".json")}
    items = {Path(name).stem for name in client.namelist()
             if name.startswith("assets/minecraft/models/item/") and name.endswith(".json")}
    blocks = {Path(name).stem for name in client.namelist()
              if name.startswith("assets/minecraft/blockstates/") and name.endswith(".json")}

    def add(dimension, item, origin, stage):
        item = item.removeprefix("minecraft:")
        if item in OMIT:
            return
        natural[dimension][item].add(origin)
        family = ALIASES.get(item, item)
        origins[(dimension, family)].add(origin)
        key = (dimension, family)
        source_stages[key] = min(stage, source_stages.get(key, stage))

    def states(dimension, value, origin, stage):
        for node in visit(value):
            if isinstance(node, dict) and "Name" in node and str(node["Name"]).startswith("minecraft:"):
                add(dimension, node["Name"], origin, stage)

    for path, biome in data.items():
        if not path.startswith("data/minecraft/worldgen/biome/"):
            continue
        name = Path(path).stem
        dimension = "the_nether" if name in NETHER else "the_end" if name in END else "overworld"
        for group in biome["spawners"].values():
            for creature in group:
                creatures[dimension].add(creature["type"].removeprefix("minecraft:"))
        pending = [v for v in visit(biome.get("features", [])) if isinstance(v, str)]
        seen = set()
        while pending:
            feature = pending.pop().removeprefix("minecraft:")
            if feature in seen:
                continue
            seen.add(feature)
            for kind in ("placed_feature", "configured_feature"):
                key = f"data/minecraft/worldgen/{kind}/{feature}.json"
                if key not in data:
                    continue
                value = data[key]
                states(dimension, value, key, 1)
                pending.extend(v for v in visit(value) if isinstance(v, str) and v.startswith("minecraft:"))
    for name, dimension in [("overworld", "overworld"), ("nether", "the_nether"), ("end", "the_end")]:
        states(dimension, data[f"data/minecraft/worldgen/noise_settings/{name}.json"], f"terrain/{name}", 1)
    for path in pack.namelist():
        if path.startswith("data/minecraft/structure/") and path.endswith(".nbt"):
            for dimension in structure_dimensions(path):
                states(dimension, read_nbt(pack.read(path)), path, 3)
    manual_blocks = {
        "overworld": "cobblestone stone deepslate mossy_cobblestone stone_bricks cracked_stone_bricks mossy_stone_bricks infested_stone infested_cobblestone infested_stone_bricks infested_mossy_stone_bricks infested_cracked_stone_bricks infested_chiseled_stone_bricks end_portal_frame end_portal spawner prismarine dark_prismarine prismarine_bricks sea_lantern wet_sponge sponge obsidian nether_portal farmland dirt_path water lava powder_snow suspicious_sand suspicious_gravel trial_spawner vault heavy_core budding_amethyst sculk sculk_vein sculk_catalyst sculk_sensor sculk_shrieker bee_nest cobweb snow ice packed_ice blue_ice pointed_dripstone mud mangrove_roots muddy_mangrove_roots short_grass tall_grass fern large_fern lily_pad seagrass",
        "the_nether": "netherrack nether_bricks nether_brick_fence nether_brick_stairs nether_wart soul_sand soul_soil spawner chest obsidian nether_portal lava bedrock blackstone gilded_blackstone basalt quartz",
        "the_end": "end_stone obsidian bedrock end_portal end_gateway dragon_egg chorus_plant chorus_flower purpur_block purpur_pillar purpur_stairs purpur_slab end_rod chest",
    }
    for dimension, names in manual_blocks.items():
        for name in names.split():
            add(dimension, name, "vanilla/builtin_feature_or_structure", 1 if name in {"end_stone", "obsidian", "cobblestone", "stone", "netherrack", "basalt"} else 3)
    extras = {
        "overworld": "villager wandering_trader trader_llama cat iron_golem snow_golem fox allay bee warden elder_guardian evoker vindicator pillager ravager vex witch silverfish endermite skeleton_horse breeze bogged sniffer armadillo tadpole frog turtle",
        "the_nether": "blaze wither wither_skeleton piglin_brute hoglin strider",
        "the_end": "shulker enderman ender_dragon endermite",
    }
    for dimension, names in extras.items():
        creatures[dimension].update(names.split())
    def loot_items(value, inherited=()):
        if isinstance(value, dict):
            functions = (*inherited, *value.get("functions", []))
            if value.get("type") == "minecraft:item":
                yield value, functions
            for key, child in value.items():
                if key != "functions":
                    yield from loot_items(child, functions)
        elif isinstance(value, list):
            for child in value:
                yield from loot_items(child, inherited)

    def number_bounds(value):
        if isinstance(value, (int, float)):
            return int(value), int(value)
        if value.get("type") == "minecraft:uniform":
            return number_bounds(value["min"])[0], number_bounds(value["max"])[1]
        raise ValueError(f"未审计的附魔等级提供器: {value}")

    for path, table in data.items():
        if not path.startswith("data/minecraft/loot_table/"):
            continue
        short = path.removeprefix("data/minecraft/loot_table/")
        if short.startswith("entities/"):
            dimensions = [dimension for dimension, names in creatures.items() if Path(short).stem in names]
            stage = 2
        elif short.startswith("chests/"):
            dimensions, stage = structure_dimensions(short), 3
        elif short.startswith(("gameplay/", "archaeology/", "spawners/", "dispensers/", "pots/")):
            dimensions, stage = (["the_nether"] if "piglin" in short else ["overworld"]), 3
        else:
            continue
        for node, functions in loot_items(table):
            if node.get("type") == "minecraft:item":
                for dimension in dimensions:
                    add(dimension, node["name"], path, stage)
                    for function in functions:
                        kind = function.get("function", "")
                        if kind in {"minecraft:enchant_randomly", "minecraft:enchant_with_levels"}:
                            options = function.get("options", "#minecraft:on_random_loot")
                            low, high = number_bounds(function["levels"]) if "levels" in function else (0, 0)
                            mode = "random" if kind == "minecraft:enchant_randomly" else "levels"
                            for option in options if isinstance(options, list) else [options]:
                                enchanted[(dimension, node["name"])].setdefault(option, set()).add((mode, low, high))
                        if kind == "minecraft:set_potion":
                            potions[(dimension, node["name"])].add(function["id"])
    # 代码生成的交易／生态产物没有独立战利品表，显式声明其合法来源。
    for name in "emerald apple bread carrot potato beetroot wheat sugar_cane cactus bamboo kelp sweet_berries glow_berries honeycomb honey_bottle milk_bucket egg rabbit_foot turtle_scute armadillo_scute experience_bottle bell glass clock compass map filled_map enchanted_book saddle name_tag leather_horse_armor diamond_horse_armor golden_horse_armor iron_horse_armor bucket shears ominous_bottle trident totem_of_undying music_disc_otherside music_disc_relic music_disc_creator music_disc_creator_music_box music_disc_precipice pottery_sherd torchflower_seeds pitcher_pod sea_pickle ink_sac glow_ink_sac slime_ball snowball red_mushroom brown_mushroom flint gunpowder phantom_membrane nautilus_shell scute".split():
        if name in items:
            add("overworld", name, "vanilla/trading_fishing_or_ecology", 4)
    code_products = {
        "kelp": ("overworld", "world/level/levelgen/feature/KelpFeature.java"),
        "elytra": ("the_end", "world/level/levelgen/structure/structures/EndCityPieces.java"),
        "dragon_breath": ("the_end", "world/item/BottleItem.java"),
        "nether_star": ("the_nether", "world/entity/boss/wither/WitherBoss.java"),
        "dragon_egg": ("the_end", "world/level/dimension/end/EndDragonFight.java"),
    }
    for item, (dimension, source) in code_products.items():
        add(dimension, item, "java/net/minecraft/" + source, balance["resources"][item][2])
    add("the_end", "chorus_fruit", "data/minecraft/loot_table/blocks/chorus_plant.json", 1)
    # 报价只能调整已有来源的阶段，不能充当自然来源证据。
    for item, (dimension, category, stage, _) in balance["resources"].items():
        if (dimension, ALIASES.get(item, item)) not in origins:
            raise ValueError(f"报价资源缺少自然来源: {dimension}/{item}")
    for item in ("cocoa_beans", "honeycomb", "honey_bottle", "milk_bucket"):
        add("overworld", item, "vanilla/ecology_harvest", 2)
    for leaf in ("oak", "dark_oak"):
        add("overworld", "apple", f"data/minecraft/loot_table/blocks/{leaf}_leaves.json", 2)
    enchanted[("overworld", "minecraft:enchanted_book")].setdefault("#minecraft:tradeable", set()).add(("random", 0, 0))

    baseline = {item: (category, stage) for item, (_, category, stage, _) in balance["resources"].items()}
    baseline.update({"emerald": ("rare", 3), "glowstone_dust": ("uncommon", 2), "gunpowder": ("organic", 2),
                     "porkchop": ("organic", 2), "cod": ("organic", 2), "salmon": ("organic", 2),
                     "chicken": ("organic", 2), "mutton": ("organic", 2), "rabbit": ("organic", 2),
                     "totem_of_undying": ("treasure", 4), "trident": ("treasure", 4)})
    recipes = {path.removeprefix("data/minecraft/recipe/").removesuffix(".json"): value
               for path, value in data.items() if path.startswith("data/minecraft/recipe/")}
    crafted = defaultdict(list)
    for recipe_id, recipe in recipes.items():
        result = recipe.get("result", {})
        if isinstance(result, dict) and "id" in result:
            crafted[result["id"].removeprefix("minecraft:")].append(recipe_id)
    raw = set(baseline) | set(ALIASES.values()) | set("stone cobblestone deepslate andesite diorite granite dirt coarse_dirt mud sand gravel clay snowball netherrack basalt blackstone end_stone obsidian crying_obsidian prismarine_shard prismarine_crystals cobweb wool white_wool bone coal charcoal quartz string slime_ball brown_mushroom red_mushroom nether_wart wheat potato carrot beetroot pumpkin ice packed_ice blue_ice experience_bottle milk_bucket honey_bottle".split())
    raw.update(item for item in items if item.endswith("_smithing_template"))
    forms = {}
    for form, family in ALIASES.items():
        if form not in items:
            continue
        if form in crafted:
            forms[form] = {"recipes": crafted[form]}
        else:
            count = 6 if "lapis" in form else 5 if "redstone" in form else 3 if "copper" in form else 1
            forms[form] = {"cost": {"minecraft:" + family: count}, "count": 1}
    for item in items:
        if item.startswith(("exposed_", "weathered_", "oxidized_")) and "copper" in item:
            base = item.split("_", 1)[1]
            if base == "copper":
                base = "copper_block"
            if base in items:
                forms[item] = {"cost": {"minecraft:" + base: 1}, "count": 1}
    processing = {}
    pending_products = []
    rows, unresolved = [], []
    for (dimension, family), provenance in sorted(origins.items()):
        stage = source_stages[(dimension, family)]
        category = "bulk" if family in blocks else "organic" if stage == 2 else "treasure"
        category, stage = baseline.get(family, (category, stage))
        if family in crafted and family not in raw:
            processing[family] = crafted[family]
            pending_products.append((dimension, family, category, stage, provenance))
            continue
        if family in {"potion", "splash_potion", "lingering_potion", "enchanted_book"}:
            continue
        if family.startswith("potted_"):
            forms[family] = {"cost": {"minecraft:flower_pot": 1, "minecraft:" + family[7:]: 1}, "count": 1, "block": True}
            continue
        key = "minecraft:" + family
        if family in {"water", "lava", "powder_snow"}:
            key, category, stage = "arsenalgraft:fluid/" + family, "fluid", 6
        elif family not in items:
            if family in blocks:
                key, category, stage = "arsenalgraft:block/" + family, "special", 6
            else:
                unresolved.append({"dimension": dimension, "id": family, "origins": sorted(provenance)})
                continue
        if family in {"bedrock", "end_portal_frame", "budding_amethyst", "spawner", "trial_spawner", "vault"}:
            key, category, stage = "arsenalgraft:block/" + family, "special", 6
        if family in {"milk_bucket", "honey_bottle"}:
            key, category, stage = "arsenalgraft:fluid/" + ("milk" if family == "milk_bucket" else "honey"), "organic", 2
        if family == "filled_map":
            key = "minecraft:map"
        losses = []
        for sacrifice in balance["sacrifices"]:
            if sacrifice["dimension"] != dimension:
                continue
            if family in sacrifice["production_loss"] or "minecraft:" + family in sacrifice["targets"]:
                losses.append(sacrifice["id"])
        if dimension == "overworld" and family == "milk_bucket":
            losses.append("bovine_life")
        row = {"dimension": "minecraft:" + dimension, "resource": key, "category": category,
               "stage": stage, "lost_with": losses, "origin": sorted(provenance)[0], "origins": sorted(provenance)}
        species = sorted({Path(p).stem for p in provenance if "/entities/" in p})
        if family in {"beef", "milk_bucket"}:
            species = ["cow", "mooshroom"]
        if family == "honey_bottle":
            species = ["bee"]
        if dimension == "overworld" and family == "leather":
            for creature in ["cow", "mooshroom", "horse", "llama", "trader_llama", "rabbit"]:
                cattle = creature in {"cow", "mooshroom"}
                rows.append({**row, "species": creature, "lost_with": losses if cattle else [],
                             "weight_numerator": 3 if cattle else 1, "weight_denominator": 8 if cattle else 16})
        elif species:
            rows.extend({**row, "species": creature, "weight_numerator": 1, "weight_denominator": len(species)} for creature in species)
        else:
            rows.append(row)
    for dimension, names in sorted(creatures.items()):
        for creature in sorted(names):
            losses = [s["id"] for s in balance["sacrifices"] if s["dimension"] == dimension
                      and "minecraft:" + creature in s["targets"]]
            rows.append({"dimension": "minecraft:" + dimension, "resource": "arsenalgraft:living/" + creature,
                         "category": "boss" if creature in {"wither", "ender_dragon"} else "living", "stage": 6,
                         "lost_with": losses, "origin": "vanilla/ecology_or_structure", "species": creature})
    # 每件装备只是一份额度，选择附魔不另开产线；只展开原版来源声明的附魔标签。
    variants = {}
    def enchant_ids(option, seen=None):
        seen = set() if seen is None else seen
        if not option.startswith("#"):
            return {option}
        if option in seen:
            return set()
        seen.add(option)
        tag = data.get("data/minecraft/tags/enchantment/" + option.removeprefix("#minecraft:") + ".json", {})
        result = set()
        for value in tag.get("values", []):
            result.update(enchant_ids(value if isinstance(value, str) else value["id"], seen))
        return result
    enchanted_sources = set()
    for (dimension, item), options in sorted(enchanted.items()):
        resource = "arsenalgraft:enchanted/" + item.removeprefix("minecraft:").replace("enchanted_book", "book")
        allowed = []
        for option, rules in sorted(options.items()):
            for enchantment in sorted(enchant_ids(option)):
                for mode, low, high in sorted(rules):
                    allowed.append({"id": enchantment, "mode": mode, "min": low, "max": high})
        variants.setdefault(resource, {})["minecraft:" + dimension] = allowed
        if (dimension, resource) not in enchanted_sources:
            enchanted_sources.add((dimension, resource))
            rows.append({"dimension": "minecraft:" + dimension, "resource": resource, "category": "treasure",
                         "stage": 4, "lost_with": [], "origin": "vanilla/enchanted_loot"})
    for (dimension, item), options in sorted(potions.items()):
        resource = "arsenalgraft:potion/" + item.removeprefix("minecraft:")
        variants.setdefault(resource, {})["minecraft:" + dimension] = sorted(options)
        rows.append({"dimension": "minecraft:" + dimension, "resource": resource, "category": "treasure",
                     "stage": 4, "lost_with": [], "origin": "vanilla/potion_loot"})
    # 只有本维度的原料闭包能做出的自然成品才转入加工；模板复制与异维度原料不能凭空补第一份。
    tags = {path.removeprefix("data/minecraft/tags/item/").removesuffix(".json"): value["values"]
            for path, value in data.items() if path.startswith("data/minecraft/tags/item/")}
    native_products = complete_native_products(rows, pending_products, recipes, tags, forms)
    write_json(OUT / "sources.json", rows)
    write_json(OUT / "natural-objects.json", {dimension: {item: sorted(p) for item, p in sorted(objects.items())}
                                              for dimension, objects in sorted(natural.items())})
    write_json(OUT / "source-audit.json", {"minecraft": "1.21.1", "sources": len(rows),
                "by_dimension": dict(Counter(row["dimension"] for row in rows)), "unresolved": unresolved,
                "technical_exclusions": sorted(OMIT), "processed_from_materials": processing,
                "creatures": {d: sorted(v) for d, v in creatures.items()}, "native_products": native_products})
    write_json(OUT / "delivery-forms.json", forms)
    write_json(OUT / "item-variants.json", variants)
    # 保留原版配方身份及原料选择，运行时只执行确定的配方类型。
    write_json(OUT / "vanilla-recipes.json", recipes)
    write_json(OUT / "vanilla-item-tags.json", tags)
    print(json.dumps({"sources": len(rows), "unresolved": unresolved}, ensure_ascii=False))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server-pack", type=Path, required=True)
    parser.add_argument("--client-pack", type=Path, required=True)
    args = parser.parse_args()
    balance = json.loads((DESIGN / "balance.json").read_text(encoding="utf-8"))
    prices(balance)
    core_assets()
    with ZipFile(args.server_pack) as server, ZipFile(args.client_pack) as client:
        catalogue(server, client, balance)


def core_assets():
    """自生专用构件使用原版材质组成，不提供材料掉落或普通方块物品。"""
    assets = ROOT / "src/main/resources/assets/arsenalgraft"
    textures = {
        "mechanical": ["polished_deepslate", "iron_block", "cyan_stained_glass", "copper_block", "lodestone_top"],
        "flesh": ["bone_block_side", "red_terracotta", "red_stained_glass", "crimson_stem", "shroomlight"],
        "magic": ["end_stone_bricks", "purpur_block", "purple_stained_glass", "amethyst_block", "crying_obsidian"],
    }
    for route, palette in textures.items():
        for part, texture in zip(["frame", "shell", "vessel", "conduit", "transit"], palette):
            name = f"core_{route}_{part}"
            model = {"parent": "minecraft:block/cube_all", "textures": {"all": "minecraft:block/" + texture}}
            if part == "vessel":
                model["render_type"] = "minecraft:translucent"
            write_json(assets / "models/block" / (name + ".json"), model)
            write_json(assets / "blockstates" / (name + ".json"), {"variants": {"": {"model": "arsenalgraft:block/" + name}}})


if __name__ == "__main__":
    main()
