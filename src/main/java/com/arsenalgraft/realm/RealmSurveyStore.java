package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 俯视快照随存档落盘：格数据与材质调色板一起保存，重启后同一个材质号仍指向同一方块。
 *
 * <p>载入按行容错：崩溃或断电留下的半截行只丢那一个世界，其余世界照旧加载，也不会把整份存档判死；
 * 材质号超出调色板的行同样按不一致丢弃。世界休眠时不经过 {@code ServerLevel} 也能取到最后一份快照。</p>
 */
final class RealmSurveyStore extends SavedData {
    private static final int SCHEMA = 2;
    private final Map<ResourceLocation, RealmSurvey.Grid> grids = new LinkedHashMap<>();
    private final Map<ResourceLocation, Integer> regrids = new HashMap<>();
    private final RealmSurvey.Palette<BlockState> materials = new RealmSurvey.Palette<>();
    private int dropped;
    private int migrated;
    private boolean paletteUnavailable;

    static RealmSurveyStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(RealmSurveyStore::new, RealmSurveyStore::load, null), "arsenalgraft_survey");
    }

    RealmSurvey.Palette<BlockState> materials() { return materials; }

    /** 指定维度最后一份已知快照；读它不需要世界处于加载状态。 */
    RealmSurvey.Grid lastKnown(ResourceLocation dimension) { return grids.get(dimension); }

    /** 覆盖半径或步长变了就换一张网格，并把旧网格里仍然成立的采样格搬过去，避免沙盘整片空掉。 */
    RealmSurvey.Grid grid(ResourceLocation dimension, int step, int size, int originX, int originZ) {
        RealmSurvey.Grid existing = grids.get(dimension);
        if (existing != null && existing.step() == step && existing.size() == size
                && existing.originX() == originX && existing.originZ() == originZ) return existing;
        RealmSurvey.Grid fresh = RealmSurvey.createGrid(step, size, originX, originZ);
        if (existing != null) {
            migrated += RealmSurvey.migrate(existing, fresh);
            regrids.merge(dimension, 1, Integer::sum);
        }
        grids.put(dimension, fresh);
        setDirty();
        return fresh;
    }

    int regrids(ResourceLocation dimension) { return regrids.getOrDefault(dimension, 0); }
    int migratedCells() { return migrated; }
    int droppedRows() { return dropped; }

    /**
     * 立刻把快照写盘：世界休眠时调用，崩溃后重启仍能读到这一份，而不是丢掉整轮开拓。
     *
     * @return 是否真的写进磁盘；false 时调用方要知道「门内缩略图可能回到未勘测状态」，
     *         不要把它当成一条无害日志（内存副本会留着，并保持脏标记等下一次保存重试）。
     */
    boolean flush(MinecraftServer server) {
        setDirty();
        try {
            server.overworld().getDataStorage().save();
            return true;
        } catch (RuntimeException failure) {
            setDirty();
            ArsenalGraft.LOGGER.error("[realm] 沙盘快照落盘失败，保留内存副本并保持脏标记（下次保存会重试）", failure);
            return false;
        }
    }

    static RealmSurveyStore load(CompoundTag tag, HolderLookup.Provider registries) {
        RealmSurveyStore store = new RealmSurveyStore();
        for (Tag entry : tag.getList("Grids", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            try {
                Map.Entry<ResourceLocation, RealmSurvey.Grid> parsed = read(row);
                store.grids.put(parsed.getKey(), parsed.getValue());
            } catch (RuntimeException damaged) {                store.dropped++;
                ArsenalGraft.LOGGER.warn("[realm] 丢弃一份损坏的沙盘快照（崩溃残留），其余世界不受影响", damaged);
            }
        }
        ListTag palette = tag.getList("Palette", Tag.TAG_COMPOUND);
        if (!palette.isEmpty()) {
            try {
                HolderLookup.RegistryLookup<Block> blocks = registries.lookupOrThrow(Registries.BLOCK);
                for (Tag value : palette) store.materials.id(NbtUtils.readBlockState(blocks, (CompoundTag) value));
            } catch (RuntimeException unavailable) {
                store.paletteUnavailable = true;
                ArsenalGraft.LOGGER.warn("[realm] 材质调色板这次读不出来（方块注册表不可用），先保留格数据", unavailable);
            }
        }
        if (!store.paletteUnavailable) store.dropInconsistent();
        return store;
    }

    private static Map.Entry<ResourceLocation, RealmSurvey.Grid> read(CompoundTag row) {
        ResourceLocation dimension = ResourceLocation.parse(row.getString("Dimension"));
        int step = row.getInt("Step"), size = row.getInt("Size");
        byte[] cells = row.getByteArray("Cells");
        if (step < 1 || size < 1 || size > RealmSurvey.MAX_GRID || cells.length != size * size * Integer.BYTES)
            throw new IllegalArgumentException("沙盘快照行参数与数据长度不一致: " + dimension + " step=" + step + " size=" + size);
        return Map.entry(dimension, RealmSurvey.decode(cells, step, size, row.getInt("OriginX"), row.getInt("OriginZ")));
    }

    /** 材质号必须都能在调色板里找到，否则那一片会画成暗格——按「快照与调色板不一致」整行丢弃。 */
    private void dropInconsistent() {
        grids.entrySet().removeIf(entry -> {
            boolean bad = !consistent(entry.getValue());
            if (bad) {
                dropped++;
                ArsenalGraft.LOGGER.warn("[realm] 丢弃与材质调色板不一致的沙盘快照 {}", entry.getKey());
            }
            return bad;
        });
    }

    private boolean consistent(RealmSurvey.Grid grid) {
        for (int gz = 0; gz < grid.size(); gz++) for (int gx = 0; gx < grid.size(); gx++) {
            int cell = grid.cell(gx, gz);
            if (!RealmSurvey.sampled(cell)) continue;
            int material = RealmSurvey.material(cell);
            if (material >= materials.size()) return false;
            int height = RealmSurvey.height(cell);
            if (height < RealmSurvey.MIN_HEIGHT || height > RealmSurvey.MAX_HEIGHT) return false;
        }
        return true;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", SCHEMA);
        ListTag list = new ListTag();
        grids.forEach((dimension, grid) -> {
            CompoundTag row = new CompoundTag();
            row.putString("Dimension", dimension.toString());
            row.putInt("Step", grid.step());
            row.putInt("Size", grid.size());
            row.putInt("OriginX", grid.originX());
            row.putInt("OriginZ", grid.originZ());
            row.putByteArray("Cells", grid.encode());
            list.add(row);
        });
        tag.put("Grids", list);
        ListTag palette = new ListTag();
        for (int id = 0; id < materials.size(); id++) palette.add(NbtUtils.writeBlockState(materials.value(id)));
        tag.put("Palette", palette);
        return tag;
    }
}
