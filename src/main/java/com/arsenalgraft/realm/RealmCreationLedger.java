package com.arsenalgraft.realm;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 造界订单、费用和来源研究随征服账户一起保存，世界物化可以幂等重试。 */
public final class RealmCreationLedger {
    private final Map<UUID, Creation> orders = new LinkedHashMap<>();
    private final Set<UUID> pending = new LinkedHashSet<>();
    private final Set<ResourceLocation> discovered = new LinkedHashSet<>();
    private final Map<UUID, Set<ResourceLocation>> imprints = new LinkedHashMap<>();
    private final Map<UUID, UUID> homes = new LinkedHashMap<>();

    public Creation get(UUID order) { return orders.get(order); }
    public UUID home(UUID owner) { return homes.get(owner); }
    public Collection<Creation> pending() { return pending.stream().map(orders::get).toList(); }
    public Set<ResourceLocation> discovered() { return Set.copyOf(discovered); }
    public boolean remember(ResourceLocation source) { return discovered.add(source); }
    public Set<ResourceLocation> imprints(UUID owner) { return Set.copyOf(imprints.getOrDefault(owner, Set.of())); }
    public boolean learn(UUID owner, ResourceLocation source) {
        discovered.add(source);
        return imprints.computeIfAbsent(owner, ignored -> new LinkedHashSet<>()).add(source);
    }
    public void forget(UUID owner, ResourceLocation source) {
        var known = imprints.get(owner);
        if (known != null) known.remove(source);
    }

    public void add(UUID order, RealmRecord record, Map<ResourceLocation, Long> costs) {
        if (orders.containsKey(order) || record.kind() == RealmRecord.Kind.HOME && homes.containsKey(record.owner()))
            throw new IllegalStateException("造界订单或家园已存在");
        orders.put(order, new Creation(order, record.save(), costs));
        pending.add(order);
        if (record.kind() == RealmRecord.Kind.HOME) homes.put(record.owner(), record.id());
    }

    public void rollback(UUID order) {
        Creation removed = orders.remove(order);
        pending.remove(order);
        if (removed != null && removed.record().kind() == RealmRecord.Kind.HOME)
            homes.remove(removed.record().owner(), removed.record().id());
    }

    public void applied(UUID order) { pending.remove(order); }
    public void retry(UUID order) { if (orders.containsKey(order)) pending.add(order); }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        orders.forEach((id, creation) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("Order", id); row.put("World", creation.world.copy());
            row.putBoolean("Pending", pending.contains(id));
            CompoundTag costs = new CompoundTag();
            creation.costs.forEach((item, count) -> costs.putLong(item.toString(), count));
            row.put("Costs", costs); list.add(row);
        });
        tag.put("Orders", list);
        ListTag known = new ListTag();
        discovered.forEach(id -> known.add(StringTag.valueOf(id.toString())));
        tag.put("Discovered", known);
        ListTag personal = new ListTag();
        imprints.forEach((owner, sources) -> {
            CompoundTag row = new CompoundTag(); row.putUUID("Owner", owner);
            ListTag ids = new ListTag(); sources.forEach(id -> ids.add(StringTag.valueOf(id.toString())));
            row.put("Sources", ids); personal.add(row);
        });
        tag.put("Imprints", personal);
        return tag;
    }

    public static RealmCreationLedger load(CompoundTag tag) {
        RealmCreationLedger ledger = new RealmCreationLedger();
        for (Tag value : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value, price = row.getCompound("Costs");
            Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
            price.getAllKeys().forEach(key -> costs.put(ResourceLocation.parse(key), price.getLong(key)));
            UUID id = row.getUUID("Order");
            ledger.add(id, RealmRecord.load(row.getCompound("World")), costs);
            if (!row.getBoolean("Pending")) ledger.applied(id);
        }
        tag.getList("Discovered", Tag.TAG_STRING).forEach(value -> ledger.discovered.add(ResourceLocation.parse(value.getAsString())));
        for (Tag value : tag.getList("Imprints", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value;
            row.getList("Sources", Tag.TAG_STRING).forEach(source -> ledger.learn(row.getUUID("Owner"),
                    ResourceLocation.parse(source.getAsString())));
        }
        return ledger;
    }

    public static final class Creation {
        private final UUID order;
        private final CompoundTag world;
        private final Map<ResourceLocation, Long> costs;
        private Creation(UUID order, CompoundTag world, Map<ResourceLocation, Long> costs) {
            this.order = order; this.world = world.copy(); this.costs = Map.copyOf(costs);
        }
        public UUID order() { return order; }
        public RealmRecord record() { return RealmRecord.load(world); }
        public Map<ResourceLocation, Long> costs() { return costs; }
        public boolean matches(UUID owner, ResourceLocation source, RealmRecord.Kind kind) {
            return world.getUUID("Owner").equals(owner) && world.getString("Source").equals(source.toString())
                    && world.getString("Kind").equals(kind.name());
        }
    }
}
