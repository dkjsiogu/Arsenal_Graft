package com.arsenalgraft.realm;

import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 家园地块由服务器报价；确认绑定原选区、权限版本、材料和世界施工序号。 */
public final class RealmShaping {
    private static final List<String> MODES = List.of("terrain", "day", "night", "cycle", "clear", "rain", "weather", "light", "heavy", "flow", "off");
    private final MinecraftServer server;
    private final RealmConstruction construction;
    private final Map<UUID, Quote> quotes = new HashMap<>();

    private record Quote(RealmWorkLedger.Work work, long permission, int until) {}

    RealmShaping(MinecraftServer server) { this.server = server; construction = new RealmConstruction(server); }

    public static Component name(String mode) {
        if (mode.startsWith("biome:")) return Component.translatable(net.minecraft.Util.makeDescriptionId("biome", ResourceLocation.parse(mode.substring(6))));
        return Component.translatable("gui.arsenalgraft.shaping." + mode);
    }

    public boolean quote(ServerPlayer player, UUID world, String mode) {
        quotes.remove(player.getUUID());
        RealmRecord record = current(player, world);
        if (record == null || !options(player).contains(mode)) return false;
        if (ConquestSavedData.get(server).realmWorks().pending(world) != null) {
            RealmControl.message(player, "work_busy"); return false;
        }
        var currentField = record.field(player.blockPosition());
        BlockPos anchor = mode.equals("off") && currentField != null ? currentField.anchor() : selection(player.blockPosition(), player.getDirection());
        if (!available(player, anchor)) { RealmControl.message(player, "work_unloaded"); return false; }
        var work = plan(player, record, UUID.randomUUID(), mode, anchor, player.getDirection());
        if (noChange(player, record, work)) { RealmControl.message(player, "work_unchanged"); return false; }
        quotes.put(player.getUUID(), new Quote(work, record.permissionVersion(), server.getTickCount() + 400));
        RealmControl.message(player, "work_quoted");
        return true;
    }

    public boolean confirm(ServerPlayer player, UUID world, String mode, UUID order) {
        RealmRecord record = current(player, world);
        if (record == null) return false;
        var data = ConquestSavedData.get(server);
        var existing = data.realmWorks().get(order);
        if (existing != null) return existing.world().equals(world) && existing.payer().equals(player.getUUID()) && existing.mode().equals(mode);
        Quote quote = quotes.get(player.getUUID());
        if (quote == null || !quote.work().id().equals(order) || !quote.work().world().equals(world) || !quote.work().mode().equals(mode)
                || quote.until() < server.getTickCount() || record.permissionVersion() != quote.permission()
                || data.realmWorks().pending(world) != null || !options(player).contains(mode)) return expired(player);
        var work = quote.work();
        if (player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(work.anchor().offset(8, 3, 8))) > 48 * 48
                || !available(player, work.anchor()) || !work.sameOrder(plan(player, record, order, mode, work.anchor(), work.direction())))
            return expired(player);
        if (!data.orderRealmWork(work, () -> data.flush(server))) { RealmControl.message(player, "materials_missing"); return false; }
        quotes.remove(player.getUUID());
        RealmControl.message(player, "work_started");
        return true;
    }

    private boolean expired(ServerPlayer player) {
        quotes.remove(player.getUUID()); RealmControl.message(player, "work_expired"); return false;
    }

    public static BlockPos selection(BlockPos feet, Direction direction) {
        BlockPos forward = feet.relative(direction, 12);
        return new BlockPos(Math.floorDiv(forward.getX(), 16) * 16, feet.getY() - 3, Math.floorDiv(forward.getZ(), 16) * 16);
    }

    private RealmRecord current(ServerPlayer player, UUID id) {
        RealmRecord record = RealmSavedData.get(server).get(player.level().dimension().location());
        return record != null && record.id().equals(id) && record.kind() == RealmRecord.Kind.HOME && record.mayBuild(player.getUUID()) ? record : null;
    }

    private boolean available(ServerPlayer player, BlockPos anchor) {
        var level = player.serverLevel(); ChunkPos chunk = new ChunkPos(anchor);
        return !level.isOutsideBuildHeight(anchor) && !level.isOutsideBuildHeight(anchor.above(2))
                && level.getWorldBorder().isWithinBounds(anchor) && level.getWorldBorder().isWithinBounds(anchor.offset(15, 2, 15))
                && level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    private RealmWorkLedger.Work plan(ServerPlayer player, RealmRecord record, UUID id, String mode, BlockPos anchor, Direction direction) {
        List<Integer> cells = new ArrayList<>(); Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
        if (mode.equals("terrain")) {
            for (int cell = 0; cell < 768; cell++) {
                BlockPos pos = anchor.offset(cell % 16, cell / 256, cell / 16 % 16);
                if (!player.level().getBlockState(pos).isAir()) continue;
                cells.add(cell);
                costs.merge(ResourceLocation.withDefaultNamespace(cell / 256 == 2 ? "dirt" : "cobblestone"), 1L, Long::sum);
            }
        } else {
            switch (mode) {
                case "cycle", "weather", "off" -> { }
                case "light" -> { costs.put(ResourceLocation.withDefaultNamespace("amethyst_shard"), 16L); costs.put(ResourceLocation.withDefaultNamespace("ender_pearl"), 4L); }
                case "heavy" -> { costs.put(ResourceLocation.withDefaultNamespace("iron_ingot"), 16L); costs.put(ResourceLocation.withDefaultNamespace("amethyst_shard"), 4L); }
                case "flow" -> { costs.put(ResourceLocation.withDefaultNamespace("copper_ingot"), 16L); costs.put(ResourceLocation.withDefaultNamespace("redstone"), 8L); }
                default -> {
                    costs.put(ResourceLocation.withDefaultNamespace("amethyst_shard"), 4L);
                    if (mode.startsWith("biome:")) costs.put(ResourceLocation.withDefaultNamespace("bone_meal"), 8L);
                }
            }
        }
        return new RealmWorkLedger.Work(id, record.id(), player.getUUID(), record.editSequence() + 1, mode, anchor, direction,
                cells.stream().mapToInt(Integer::intValue).toArray(), costs);
    }

    private boolean noChange(ServerPlayer player, RealmRecord record, RealmWorkLedger.Work work) {
        var rules = player.level().getGameRules();
        return switch (work.mode()) {
            case "terrain" -> work.size() == 0;
            case "cycle" -> rules.getBoolean(GameRules.RULE_DAYLIGHT);
            case "weather" -> rules.getBoolean(GameRules.RULE_WEATHER_CYCLE);
            case "off" -> record.field(work.anchor().above(3)) == null;
            case "light", "heavy", "flow" -> new RealmFields.Field(work.anchor(), work.mode(), work.direction()).equals(record.field(work.anchor().above(3)));
            case "day", "night" -> !rules.getBoolean(GameRules.RULE_DAYLIGHT)
                    && player.level().getDayTime() % 24000 == (work.mode().equals("day") ? 6000 : 18000);
            case "clear", "rain" -> !rules.getBoolean(GameRules.RULE_WEATHER_CYCLE)
                    && player.level().getLevelData().isRaining() == work.mode().equals("rain");
            default -> false;
        };
    }

    private List<String> options(ServerPlayer player) {
        var result = new ArrayList<>(MODES); var data = ConquestSavedData.get(server);
        var stems = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM);
        var biomes = new java.util.TreeSet<String>();
        for (var source : data.realmCreations().imprints(player.getUUID())) {
            if (!data.realmCreations().discovered().contains(source)) continue;
            var stem = stems.get(ResourceKey.create(Registries.LEVEL_STEM, source));
            if (stem != null) stem.generator().getBiomeSource().possibleBiomes()
                    .forEach(biome -> biome.unwrapKey().ifPresent(key -> biomes.add("biome:" + key.location())));
        }
        result.addAll(biomes); return result;
    }

    public CompoundTag snapshot(ServerPlayer player, int page, int size) {
        CompoundTag state = new CompoundTag();
        RealmRecord record = RealmSavedData.get(server).get(player.level().dimension().location());
        boolean allowed = record != null && record.kind() == RealmRecord.Kind.HOME && record.mayBuild(player.getUUID());
        state.putBoolean("Allowed", allowed);
        if (!allowed) return state;
        state.putUUID("World", record.id()); state.putLong("Sequence", record.editSequence());
        var options = options(player); int pages = Math.max(1, (options.size() + size - 1) / size);
        int actualPage = Math.max(0, Math.min(page, pages - 1));
        state.putInt("Page", actualPage); state.putInt("Pages", pages);
        ListTag entries = new ListTag();
        options.stream().skip((long) actualPage * size).limit(size).forEach(mode -> {
            CompoundTag row = new CompoundTag(); row.putString("Mode", mode); entries.add(row);
        });
        state.put("Entries", entries);
        var pending = ConquestSavedData.get(server).realmWorks().pending(record.id());
        if (pending != null) {
            state.putBoolean("Busy", true); state.putString("PendingMode", pending.mode());
            state.putInt("Progress", construction.progress(pending.id())); state.putInt("Total", pending.size());
        }
        Quote quote = quotes.get(player.getUUID());
        if (quote != null && quote.work().world().equals(record.id()) && quote.until() >= server.getTickCount()) {
            var work = quote.work(); CompoundTag value = new CompoundTag(); value.putUUID("Id", work.id());
            value.putString("Mode", work.mode()); value.putLong("Anchor", work.anchor().asLong());
            value.putString("Direction", work.direction().getName()); value.putInt("Blocks", work.size());
            value.putInt("Seconds", Math.max(0, (quote.until() - server.getTickCount()) / 20));
            value.putBoolean("CanPay", ConquestSavedData.get(server).account(player.getUUID()).canPay(work.costs()));
            ListTag costs = new ListTag();
            work.costs().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                CompoundTag cost = new CompoundTag(); cost.putString("Item", entry.getKey().toString()); cost.putLong("Count", entry.getValue());
                cost.putLong("Available", ConquestSavedData.get(server).account(player.getUUID()).count(entry.getKey())); costs.add(cost);
            });
            value.put("Costs", costs); state.put("Quote", value);
        }
        var field = record.field(player.blockPosition());
        if (field != null) state.put("Field", field.save());
        return state;
    }

    boolean holds(RealmRecord record) { return construction.holds(record); }

    void tick() {
        quotes.entrySet().removeIf(entry -> entry.getValue().until() < server.getTickCount()
                || server.getPlayerList().getPlayer(entry.getKey()) == null);
        if (server.getTickCount() % 10 == 0) quotes.forEach((id, quote) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && current(player, quote.work().world()) != null) RealmFields.outline(player, quote.work().anchor(), 0.15);
        });
        construction.tick(); RealmFields.tick(server);
    }
    void clear(UUID player) { quotes.remove(player); }
    void stop() { construction.stop(); quotes.clear(); }
}
