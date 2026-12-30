package com.arsenalgraft.client.rift;

import com.arsenalgraft.api.MaterialSubstitutes;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** 终端使用的个人库存和公共维度快照，不在客户端推算余额。 */
public final class ClientConquestState {
    public record OverlayUnit(int entityId, String kind, boolean charging, boolean exposed, boolean broken) {}

    private static CompoundTag snapshot = new CompoundTag();
    private static List<DimensionConquest> dimensions = List.of();
    @Nullable private static DimensionConquest currentDimension;
    private static long receivedAt;
    private static List<ConquestCatalog.Source> sources = List.of();
    private static Set<ResourceLocation> producing = Set.of();
    private static java.util.Map<Integer, OverlayUnit> overlayUnits = java.util.Map.of();
    private static int battleElapsedSnapshot = -1;

    private ClientConquestState() {}

    public static void accept(CompoundTag state) {
        snapshot = state.copy();
        dimensions = snapshot.getList("Dimensions", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast).map(DimensionConquest::load).toList();
        String current = snapshot.getString("Dimension");
        currentDimension = dimensions.stream().filter(row -> row.dimension().toString().equals(current))
                .findFirst().orElse(null);
        if (state.contains("Sources")) sources = state.getList("Sources", Tag.TAG_COMPOUND).stream()
                .map(tag -> ConquestCatalog.Source.load((CompoundTag) tag)).toList();
        producing = producingResources(currentDimension, sources, state.getList("LivingModes", Tag.TAG_STRING));
        CompoundTag battle = snapshot.getCompound("Battle");
        overlayUnits = parseOverlayUnits(battle);
        battleElapsedSnapshot = battle.isEmpty() || battle.getBoolean("Done") ? -1 : battle.getInt("Elapsed");
        var level = net.minecraft.client.Minecraft.getInstance().level;
        receivedAt = level == null ? 0 : level.getGameTime();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.acceptClient(state);
        com.arsenalgraft.rift.model.CoreModelCollision.acceptClient(state);
        ConquestTerrainVisibility.accept(state);
    }

    static java.util.Map<Integer, OverlayUnit> parseOverlayUnits(CompoundTag battle) {
        if (battle == null || battle.isEmpty() || !battle.contains("OverlayUnits", Tag.TAG_LIST)) {
            return java.util.Map.of();
        }
        ListTag list = battle.getList("OverlayUnits", Tag.TAG_COMPOUND);
        if (list.isEmpty()) return java.util.Map.of();
        java.util.Map<Integer, OverlayUnit> map = new java.util.HashMap<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag row = list.getCompound(i);
            int id = row.getInt("EntityId");
            String kind = row.getString("Kind");
            if (kind.isEmpty()) continue;
            map.put(id, new OverlayUnit(id, kind,
                    row.getBoolean("Charging"), row.getBoolean("Exposed"), row.getBoolean("Broken")));
        }
        return java.util.Map.copyOf(map);
    }

    @Nullable
    public static OverlayUnit overlayUnit(int entityId) {
        return overlayUnits.get(entityId);
    }

    public static int battleElapsed() {
        if (battleElapsedSnapshot < 0) return -1;
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) return battleElapsedSnapshot;
        return battleElapsedSnapshot + (int) Math.min(5L, Math.max(0L, level.getGameTime() - receivedAt));
    }

    static void setBattleElapsedForTest(int elapsed, long receivedTick) {
        battleElapsedSnapshot = elapsed;
        receivedAt = receivedTick;
    }

    static void setOverlayUnitsForTest(java.util.Map<Integer, OverlayUnit> units) {
        overlayUnits = units == null ? java.util.Map.of() : java.util.Map.copyOf(units);
    }
    /** 收到快照时一次解码并缓存的维度列表与当前维度，避免每帧重复反序列化。 */
    public static List<DimensionConquest> dimensions() { return dimensions; }
    @Nullable public static DimensionConquest currentDimension() { return currentDimension; }
    public static CompoundTag snapshot() { return snapshot; }
    public static BlockPos fieldOutpostPos() {
        return snapshot.contains("FieldOutpostPos") ? BlockPos.of(snapshot.getLong("FieldOutpostPos")) : null;
    }
    public static boolean fieldOutpostDiscovered() { return snapshot.getBoolean("FieldOutpostDiscovered"); }
    public static boolean fieldOutpostTableRepaired() { return snapshot.getBoolean("FieldOutpostTableRepaired"); }
    public static List<ConquestCatalog.Source> sources() { return sources; }
    public static Set<ResourceLocation> producing() { return producing; }

    /** 每次同步只计算一次，按资源合并仍有产出的来源，供仓库与镇守页共用。 */
    static Set<ResourceLocation> producingResources(@Nullable DimensionConquest dimension,
                                                    List<ConquestCatalog.Source> sources,
                                                    ListTag modes) {
        if (dimension == null || dimension.stage() == 0 || dimension.activeUnits() == 0) return Set.of();
        Set<String> live = new HashSet<>();
        for (Tag mode : modes) live.add(mode.getAsString());
        String prefix = dimension.dimension() + "|";
        Set<ResourceLocation> result = new HashSet<>();
        for (var source : sources) {
            if (!dimension.canProduce(source)) continue;
            if (!source.species().isEmpty() && source.living() != live.contains(prefix + source.species())) continue;
            result.add(source.resource());
        }
        return Set.copyOf(result);
    }

    public static long clock() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return snapshot.getLong("Clock") + (level == null ? 0 : Math.max(0, level.getGameTime() - receivedAt));
    }
    public static void clear() {
        snapshot = new CompoundTag();
        dimensions = List.of();
        currentDimension = null;
        receivedAt = 0;
        sources = List.of();
        producing = Set.of();
        overlayUnits = java.util.Map.of();
        battleElapsedSnapshot = -1;
        com.arsenalgraft.rift.conquest.WorldLossRuntime.clearClient();
        com.arsenalgraft.rift.model.CoreModelCollision.clearClient();
        ConquestCoreRenderer.clear();
        ConquestTerrainVisibility.clear();
    }
    public static long count(ResourceLocation item) { return snapshot.getCompound("Stock").getLong(item.toString()); }

    /** 精确统计某物品的账本库存与玩家主背包可替代堆叠之和；玩家为空时仅读账本。 */
    public static long countExactWithInventory(ResourceLocation item, @Nullable Player player) {
        return countWithInventory(item, player, stack -> item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    public static long countExactWithInventory(Item item, @Nullable Player player) {
        return countWithInventory(BuiltInRegistries.ITEM.getKey(item), player, stack -> stack.is(item));
    }

    private static long countWithInventory(ResourceLocation item, @Nullable Player player,
                                           Predicate<ItemStack> matches) {
        long total = count(item);
        if (player == null) return total;
        for (var stack : player.getInventory().items) {
            if (MaterialPayment.fungible(stack) && matches.test(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 按可替代组展开后汇总账本库存与玩家主背包，供订单与装备改造报价复用。 */
    public static long countWithSubstitutes(ResourceLocation requirement, @Nullable Player player) {
        long total = 0;
        for (ResourceLocation item : MaterialSubstitutes.accepted(requirement)) {
            total += countExactWithInventory(item, player);
        }
        return total;
    }

    /** 与 {@link #countWithSubstitutes} 口径相同，但跳过未注册物品 ID，供工坊模板判定使用。 */
    public static long countRegisteredWithSubstitutes(ResourceLocation requirement, @Nullable Player player) {
        long total = 0;
        for (ResourceLocation item : MaterialSubstitutes.accepted(requirement)) {
            if (BuiltInRegistries.ITEM.containsKey(item)) {
                total += countExactWithInventory(BuiltInRegistries.ITEM.get(item), player);
            }
        }
        return total;
    }

    /** 服务端下发的本人争夺行；剩余时间用客户端时钟推进，不在客户端推算归属。 */
    public record ActiveContention(ResourceLocation dimension, UUID opponent, String opponentName,
                                   long until, boolean settled, boolean resolved, boolean issued) {
        public long remainingTicks() { return Math.max(0L, until - clock()); }
    }

    public static java.util.List<ActiveContention> contentions() {
        return snapshot.getList("Contentions", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast)
                .map(row -> new ActiveContention(ResourceLocation.parse(row.getString("Dimension")),
                        row.getUUID("Opponent"), row.getString("OpponentName"), row.getLong("Until"),
                        row.getBoolean("Settled"), row.getBoolean("Resolved"), row.getBoolean("Issued")))
                .toList();
    }

    /** 维度显示名：已知三维度走语言键，其余退回路径名。 */
    public static Component dimensionName(ResourceLocation dimension) {
        String path = dimension.getPath();
        if (path.equals("overworld") || path.equals("the_nether") || path.equals("the_end")) {
            return Component.translatable("gui.arsenalgraft.conquest.dimension." + path);
        }
        return Component.literal(path);
    }

    static boolean ownsSeed(net.minecraft.core.BlockPos pos) {
        for (var entry : snapshot.getList("NearbyCores", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var core = (CompoundTag) entry;
            if (core.getLong("Seed") == pos.asLong()) return true;
        }
        return false;
    }
}
