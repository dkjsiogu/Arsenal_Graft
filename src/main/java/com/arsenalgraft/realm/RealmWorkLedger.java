package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 家园改造的已付款计划与重放凭据；同一世界的施工按顺序提交。 */
public final class RealmWorkLedger {
    private final Map<UUID, Work> orders = new LinkedHashMap<>();
    private final Map<UUID, UUID> pendingWorlds = new LinkedHashMap<>();

    public Work get(UUID order) { return orders.get(order); }
    public Work pending(UUID world) { return get(pendingWorlds.get(world)); }
    public Collection<Work> pending() { return pendingWorlds.values().stream().map(orders::get).toList(); }

    public void add(Work work) {
        if (orders.containsKey(work.id()) || pendingWorlds.containsKey(work.world()))
            throw new IllegalStateException("此订单或世界已有未完成的改造");
        orders.put(work.id(), work); pendingWorlds.put(work.world(), work.id());
    }

    public void rollback(UUID id) {
        Work work = orders.remove(id);
        if (work != null) pendingWorlds.remove(work.world(), id);
    }

    public void complete(UUID id) {
        Work work = orders.get(id);
        if (work != null) pendingWorlds.remove(work.world(), id);
    }

    public void retry(UUID id) {
        Work work = orders.get(id);
        if (work != null) {
            UUID pending = pendingWorlds.putIfAbsent(work.world(), id);
            if (pending != null && !pending.equals(id)) throw new IllegalStateException("不能覆盖另一笔未完成的改造");
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(); ListTag rows = new ListTag();
        orders.values().forEach(work -> {
            CompoundTag row = work.save(); row.putBoolean("Pending", work.id().equals(pendingWorlds.get(work.world())));
            rows.add(row);
        });
        tag.put("Orders", rows); return tag;
    }

    public static RealmWorkLedger load(CompoundTag tag) {
        RealmWorkLedger ledger = new RealmWorkLedger();
        for (Tag entry : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            Work work = Work.load(row);
            if (ledger.orders.putIfAbsent(work.id(), work) != null) throw new IllegalArgumentException("重复的世界改造订单");
            if (row.getBoolean("Pending") && ledger.pendingWorlds.putIfAbsent(work.world(), work.id()) != null)
                throw new IllegalArgumentException("世界存在重叠的未完成改造");
        }
        return ledger;
    }

    public record Work(UUID id, UUID world, UUID payer, long sequence, String mode, BlockPos anchor,
                       Direction direction, int[] cells, Map<ResourceLocation, Long> costs) {
        public Work {
            if (sequence <= 0 || mode.isBlank() || cells.length > 768 || direction == null || direction.getAxis().isVertical())
                throw new IllegalArgumentException("无效的世界改造范围");
            anchor = anchor.immutable(); cells = cells.clone(); costs = Map.copyOf(costs);
            if (costs.values().stream().anyMatch(amount -> amount <= 0)) throw new IllegalArgumentException("无效的世界改造费用");
            java.util.BitSet seen = new java.util.BitSet(768);
            for (int cell : cells) {
                if (cell < 0 || cell >= 768 || seen.get(cell)) throw new IllegalArgumentException("重复或越界的施工方块");
                seen.set(cell);
            }
        }
        @Override public int[] cells() { return cells.clone(); }
        public int size() { return cells.length; }
        public int cell(int index) { return cells[index]; }
        public BlockPos position(int cell) { return anchor.offset(cell % 16, cell / 256, cell / 16 % 16); }
        public boolean contains(BlockPos pos) {
            return pos.getX() >= anchor.getX() && pos.getX() < anchor.getX() + 16
                    && pos.getZ() >= anchor.getZ() && pos.getZ() < anchor.getZ() + 16
                    && pos.getY() >= anchor.getY() && pos.getY() < anchor.getY() + 3;
        }
        public boolean sameOrder(Work other) {
            return id.equals(other.id) && world.equals(other.world) && payer.equals(other.payer) && sequence == other.sequence
                    && mode.equals(other.mode) && anchor.equals(other.anchor) && direction == other.direction
                    && java.util.Arrays.equals(cells, other.cells) && costs.equals(other.costs);
        }
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag(); tag.putUUID("Id", id); tag.putUUID("World", world); tag.putUUID("Payer", payer);
            tag.putLong("Sequence", sequence); tag.putString("Mode", mode); tag.putLong("Anchor", anchor.asLong());
            tag.putString("Direction", direction.getName()); tag.putIntArray("Cells", cells);
            CompoundTag price = new CompoundTag(); costs.forEach((item, amount) -> price.putLong(item.toString(), amount));
            tag.put("Costs", price); return tag;
        }
        public static Work load(CompoundTag tag) {
            Map<ResourceLocation, Long> price = new LinkedHashMap<>(); CompoundTag costs = tag.getCompound("Costs");
            costs.getAllKeys().forEach(key -> price.put(ResourceLocation.parse(key), costs.getLong(key)));
            return new Work(tag.getUUID("Id"), tag.getUUID("World"), tag.getUUID("Payer"), tag.getLong("Sequence"),
                    tag.getString("Mode"), BlockPos.of(tag.getLong("Anchor")), Direction.byName(tag.getString("Direction")),
                    tag.getIntArray("Cells"), price);
        }
    }
}
