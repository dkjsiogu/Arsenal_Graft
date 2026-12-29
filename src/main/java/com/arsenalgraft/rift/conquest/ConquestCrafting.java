package com.arsenalgraft.rift.conquest;

import net.minecraft.network.chat.Component;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;

/** 有确定结果的原版加工和本模组芯片配方，批量计数始终留在账面。 */
public final class ConquestCrafting {
    private static final JsonObject TAGS = ConquestCatalog.readData("vanilla-item-tags").getAsJsonObject();
    private static final Map<ResourceLocation, Recipe> RECIPES = load();

    private ConquestCrafting() {}

    public static Collection<Recipe> recipes() { return RECIPES.values(); }
    public static Recipe recipe(ResourceLocation id) { return RECIPES.get(id); }

    public static boolean craft(ServerPlayer player, ResourceLocation id, long batches) {
        Recipe recipe = RECIPES.get(id);
        if (recipe == null || batches < 1 || batches > 1_000_000_000L) return false;
        var data = ConquestSavedData.get(player.server);
        data.settleAll();
        Map<ResourceLocation, Long> costs = recipe.costs(player, batches);
        if (costs == null) { ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.craft_missing")); return false; }
        Map<ResourceLocation, Long> outputs = new LinkedHashMap<>();
        outputs.put(recipe.output(), Math.multiplyExact(recipe.count(), batches));
        costs.forEach((item, count) -> {
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(item));
            ItemStack remainder = stack.getCraftingRemainingItem();
            if (!remainder.isEmpty()) outputs.merge(BuiltInRegistries.ITEM.getKey(remainder.getItem()), count, Math::addExact);
        });
        for (var output : outputs.entrySet()) Math.addExact(data.account(player.getUUID()).count(output.getKey()), output.getValue());
        List<TemplateRequirement> requirements = costs.entrySet().stream()
                .map(entry -> new TemplateRequirement(entry.getKey(), entry.getValue())).toList();
        MaterialPayment payment = MaterialPayment.prepare(player, requirements, GraftTier.BASIC, 0);
        if (payment == null) return false;
        return Boolean.TRUE.equals(payment.execute(() -> {
            outputs.forEach((item, count) -> data.account(player.getUUID()).credit(item, count));
            data.setDirty();
            return true;
        }));
    }

    public static long available(ServerPlayer player, ResourceLocation item) {
        long count = ConquestSavedData.get(player.server).account(player.getUUID()).count(item);
        for (ItemStack stack : player.getInventory().items) {
            if (MaterialPayment.fungible(stack) && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item)) {
                count = Math.addExact(count, stack.getCount());
            }
        }
        return count;
    }

    private static Map<ResourceLocation, Recipe> load() {
        Map<ResourceLocation, Recipe> result = new LinkedHashMap<>();
        var vanilla = ConquestCatalog.readData("vanilla-recipes").getAsJsonObject();
        vanilla.entrySet().forEach(entry -> add(result, ResourceLocation.withDefaultNamespace(entry.getKey()), entry.getValue().getAsJsonObject()));
        String[] own = {"graft", "graft_arcane", "graft_resonant", "graft_axiom", "rift_mechanical_altar",
                "clinical_surgical_table", "sealed_graft_pod",
                "rift_host_deployment_node", "magic_golem_adapter", "mechanical_automaton_adapter", "flesh_golem_adapter"};
        for (String name : own) {
            var stream = ConquestCrafting.class.getResourceAsStream("/data/arsenalgraft/recipe/" + name + ".json");
            if (stream == null) {
                com.arsenalgraft.ArsenalGraft.LOGGER.warn("[conquest] Missing workshop recipe resource: {}", name);
                continue;
            }
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                add(result, ResourceLocation.fromNamespaceAndPath("arsenalgraft", name), JsonParser.parseReader(reader).getAsJsonObject());
            } catch (java.io.IOException e) { throw new IllegalStateException("Cannot read workshop recipe", e); }
        }
        ConquestCatalog.readData("delivery-forms").getAsJsonObject().entrySet().forEach(entry -> {
            JsonObject form = entry.getValue().getAsJsonObject();
            if (!form.has("cost")) return;
            List<Ingredient> ingredients = new ArrayList<>();
            form.getAsJsonObject("cost").entrySet().forEach(cost -> ingredients.add(new Ingredient(
                    List.of(ResourceLocation.parse(cost.getKey())), cost.getValue().getAsLong())));
            var id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "form/" + entry.getKey());
            ResourceLocation output = form.has("block") ? ResourceLocation.fromNamespaceAndPath("arsenalgraft", "block/" + entry.getKey())
                    : ResourceLocation.withDefaultNamespace(entry.getKey());
            result.put(id, new Recipe(id, output, form.get("count").getAsLong(), ingredients, false));
        });
        return java.util.Collections.unmodifiableMap(result);
    }

    private static void add(Map<ResourceLocation, Recipe> result, ResourceLocation id, JsonObject row) {
        if (!row.has("result") || !row.get("result").isJsonObject()) return;
        JsonObject output = row.getAsJsonObject("result");
        if (!output.has("id") || output.has("components")) return;
        List<Ingredient> ingredients = new ArrayList<>();
        String type = row.get("type").getAsString();
        boolean fuel = false;
        switch (type) {
            case "minecraft:crafting_shaped" -> {
                JsonObject keys = row.getAsJsonObject("key");
                Map<Character, Long> counts = new LinkedHashMap<>();
                row.getAsJsonArray("pattern").forEach(line -> line.getAsString().chars().filter(value -> value != ' ')
                        .forEach(value -> counts.merge((char) value, 1L, Long::sum)));
                counts.forEach((key, count) -> ingredients.add(new Ingredient(choices(keys.get(key.toString()), new LinkedHashSet<>()), count)));
            }
            case "minecraft:crafting_shapeless" -> row.getAsJsonArray("ingredients").forEach(
                    ingredient -> ingredients.add(new Ingredient(choices(ingredient, new LinkedHashSet<>()), 1)));
            case "minecraft:stonecutting" -> ingredients.add(new Ingredient(choices(row.get("ingredient"), new LinkedHashSet<>()), 1));
            case "minecraft:smelting", "minecraft:blasting", "minecraft:smoking", "minecraft:campfire_cooking" -> {
                ingredients.add(new Ingredient(choices(row.get("ingredient"), new LinkedHashSet<>()), 1));
                fuel = true;
            }
            case "minecraft:smithing_transform" -> {
                for (String input : List.of("template", "base", "addition")) ingredients.add(new Ingredient(choices(row.get(input), new LinkedHashSet<>()), 1));
            }
            default -> { return; }
        }
        if (ingredients.isEmpty() || ingredients.stream().anyMatch(ingredient -> ingredient.options().isEmpty())) return;
        result.put(id, new Recipe(id, ResourceLocation.parse(output.get("id").getAsString()),
                output.has("count") ? output.get("count").getAsLong() : 1, List.copyOf(ingredients), fuel));
    }

    private static List<ResourceLocation> choices(JsonElement element, Set<String> seen) {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        if (element.isJsonArray()) element.getAsJsonArray().forEach(option -> result.addAll(choices(option, new LinkedHashSet<>(seen))));
        else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("item")) result.add(ResourceLocation.parse(object.get("item").getAsString()));
            else if (object.has("tag")) {
                String tag = object.get("tag").getAsString().replace("minecraft:", "");
                if (seen.add(tag) && TAGS.has(tag)) {
                    for (JsonElement entry : TAGS.getAsJsonArray(tag)) {
                        String value = entry.isJsonObject() ? entry.getAsJsonObject().get("id").getAsString() : entry.getAsString();
                        if (value.startsWith("#")) {
                            JsonObject nested = new JsonObject();
                            nested.addProperty("tag", value.substring(1));
                            result.addAll(choices(nested, new LinkedHashSet<>(seen)));
                        } else result.add(ResourceLocation.parse(value));
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    public record Ingredient(List<ResourceLocation> options, long count) {}

    /** 报价按实际批数展开，替代品混用、同一物品重复出现和熔炼燃料都按扣款顺序计算。 */
    public record Line(List<ResourceLocation> options, long required, long allocated, boolean fuel) {
        public boolean enough() { return allocated == required; }
    }

    public record Quote(List<Line> lines, Map<ResourceLocation, Long> costs) {
        public boolean affordable() { return lines.stream().allMatch(Line::enough); }
    }

    public record Recipe(ResourceLocation id, ResourceLocation output, long count, List<Ingredient> ingredients, boolean fuel) {
        public Map<ResourceLocation, Long> costs(ServerPlayer player, long batches) {
            var quote = quote(batches, item -> player.isCreative() ? Long.MAX_VALUE : available(player, item));
            return quote.affordable() ? quote.costs() : null;
        }

        public Quote quote(long batches, ToLongFunction<ResourceLocation> stock) {
            if (batches < 1 || batches > 1_000_000_000L) throw new IllegalArgumentException("Invalid batch count");
            Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
            List<Line> lines = new ArrayList<>();
            for (Ingredient ingredient : ingredients) {
                lines.add(allocate(stock, costs, ingredient.options(), Math.multiplyExact(ingredient.count(), batches), false));
            }
            if (fuel) lines.add(allocate(stock, costs, List.of(ResourceLocation.withDefaultNamespace("coal"),
                    ResourceLocation.withDefaultNamespace("charcoal")), (batches + 7) / 8, true));
            return new Quote(List.copyOf(lines), java.util.Collections.unmodifiableMap(costs));
        }

        private static Line allocate(ToLongFunction<ResourceLocation> stock, Map<ResourceLocation, Long> costs,
                                     List<ResourceLocation> options, long count, boolean fuel) {
            long left = count;
            for (ResourceLocation item : options) {
                long take = Math.min(left, Math.max(0, stock.applyAsLong(item) - costs.getOrDefault(item, 0L)));
                if (take > 0) costs.merge(item, take, Math::addExact);
                left -= take;
                if (left == 0) break;
            }
            return new Line(options, count, count - left, fuel);
        }
    }
}
