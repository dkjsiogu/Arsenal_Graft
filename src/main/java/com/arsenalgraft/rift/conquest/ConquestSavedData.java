package com.arsenalgraft.rift.conquest;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.math.BigInteger;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 全存档的征服账本。只按有玩家在线的模拟 tick 计时，不强制加载核心区块。 */
public final class ConquestSavedData extends SavedData {
    private com.arsenalgraft.realm.RealmCreationLedger realmCreations = new com.arsenalgraft.realm.RealmCreationLedger();
    private com.arsenalgraft.realm.RealmWorkLedger realmWorks = new com.arsenalgraft.realm.RealmWorkLedger();
    private long clock;
    private final Map<ResourceLocation, DimensionConquest> dimensions = new LinkedHashMap<>();
    private final Map<UUID, ResourceAccount> accounts = new LinkedHashMap<>();
    private final Map<UUID, CoreRecord> cores = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> livingModes = new LinkedHashMap<>();
    final Map<UUID, CompoundTag> offlineBodies = new LinkedHashMap<>();
    final Map<UUID, Map<UUID, CompoundTag>> returnedInstances = new LinkedHashMap<>();
    final Set<UUID> retiredHosts = new java.util.LinkedHashSet<>();
    private final Set<UUID> transfers = new java.util.LinkedHashSet<>();

    public boolean giveResource(UUID order, UUID from, UUID to, ResourceLocation item, long amount) {
        if (amount <= 0 || from.equals(to) || transfers.contains(order)) return false;
        settleAll();
        ResourceAccount sender = account(from).copy(), receiver = account(to).copy();
        if (!sender.pay(Map.of(item, amount))) return false;
        receiver.credit(item, amount);
        accounts.put(from, sender); accounts.put(to, receiver); transfers.add(order); setDirty();
        return true;
    }

    public boolean giveUnit(UUID order, ResourceLocation dimension, UUID origin, UUID from, UUID to, long version) {
        if (transfers.contains(order) || dimension(dimension).ownershipVersion() != version) return false;
        if (!transfer(dimension, origin, from, to)) return false;
        transfers.add(order); setDirty(); return true;
    }

    public static ConquestSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(ConquestSavedData::new, ConquestSavedData::load, null), "arsenalgraft_conquest");
    }

    public long clock() { return clock; }
    public com.arsenalgraft.realm.RealmCreationLedger realmCreations() { return realmCreations; }
    public com.arsenalgraft.realm.RealmWorkLedger realmWorks() { return realmWorks; }
    public void flush(MinecraftServer server) {
        com.arsenalgraft.persistence.SavedDataCommit.flush(server, "arsenalgraft_conquest", this);
    }

    public com.arsenalgraft.realm.RealmRecord createRealm(UUID order, com.arsenalgraft.realm.RealmRecord record,
                                                        Map<ResourceLocation, Long> costs, Runnable commit) {
        var existing = realmCreations.get(order);
        if (existing != null) {
            if (!existing.matches(record.owner(), record.source(), record.kind()))
                throw new IllegalArgumentException("造界请求与原订单不一致");
            return existing.record();
        }
        settleAll();
        ResourceAccount before = account(record.owner()), paid = before.copy();
        if (!paid.pay(costs)) return null;
        realmCreations.add(order, record, costs);
        accounts.put(record.owner(), paid); setDirty();
        try {
            commit.run();
        } catch (RuntimeException failure) {
            accounts.put(record.owner(), before); realmCreations.rollback(order); setDirty();
            throw failure;
        }
        return record;
    }

    public boolean researchRealmSource(UUID owner, ResourceLocation source, Map<ResourceLocation, Long> costs, Runnable commit) {
        if (realmCreations.imprints(owner).contains(source)) return true;
        if (!realmCreations.discovered().contains(source)) return false;
        ResourceAccount before = account(owner), paid = before.copy();
        if (!paid.pay(costs)) return false;
        realmCreations.learn(owner, source); accounts.put(owner, paid); setDirty();
        try { commit.run(); }
        catch (RuntimeException failure) {
            accounts.put(owner, before); realmCreations.forget(owner, source); setDirty(); throw failure;
        }
        return true;
    }

    public boolean orderRealmWork(com.arsenalgraft.realm.RealmWorkLedger.Work work, Runnable commit) {
        var existing = realmWorks.get(work.id());
        if (existing != null) {
            if (!existing.sameOrder(work)) throw new IllegalArgumentException("世界改造请求与原订单不一致");
            return true;
        }
        settleAll();
        ResourceAccount before = account(work.payer()), paid = before.copy();
        if (!paid.pay(work.costs())) return false;
        realmWorks.add(work); accounts.put(work.payer(), paid); setDirty();
        try { commit.run(); }
        catch (RuntimeException failure) {
            accounts.put(work.payer(), before); realmWorks.rollback(work.id()); setDirty(); throw failure;
        }
        return true;
    }

    public Collection<CoreRecord> cores() { return Collections.unmodifiableCollection(cores.values()); }

    public CoreRecord core(UUID owner, ResourceLocation dimension) {
        return cores.values().stream().filter(core -> core.owner().equals(owner)
                && core.dimension().equals(dimension) && core.status() != CoreRecord.Status.RETIRED)
                .findFirst().orElse(null);
    }

    public void addCore(CoreRecord core) {
        if (core(core.owner(), core.dimension()) != null) throw new IllegalStateException("Owner already has a main core");
        cores.put(core.id(), core);
        setDirty();
    }

    public DimensionConquest dimension(ResourceLocation id) {
        return dimensions.computeIfAbsent(id, key -> new DimensionConquest(key, clock));
    }

    public Collection<DimensionConquest> dimensions() {
        return Collections.unmodifiableCollection(dimensions.values());
    }

    public ResourceAccount account(UUID owner) {
        return accounts.computeIfAbsent(owner, ignored -> new ResourceAccount());
    }

    public Set<String> livingModes(UUID owner) { return Set.copyOf(livingModes.getOrDefault(owner, Set.of())); }

    public boolean livingMode(UUID owner, ResourceLocation dimension, String species) {
        return livingModes.getOrDefault(owner, Set.of()).contains(dimension + "|" + species);
    }

    public boolean setLivingMode(UUID owner, ResourceLocation dimension, String species, boolean live) {
        if (dimension(dimension).stage() < 6 || dimension(dimension).sources().stream()
                .noneMatch(source -> source.living() && source.species().equals(species))) return false;
        settleAll();
        var modes = livingModes.computeIfAbsent(owner, ignored -> new java.util.LinkedHashSet<>());
        if (live) modes.add(dimension + "|" + species);
        else modes.remove(dimension + "|" + species);
        setDirty();
        return true;
    }

    public void replaceAccount(UUID owner, ResourceAccount account) {
        accounts.put(owner, account);
        setDirty();
    }

    public void tick(Set<UUID> online) {
        if (online.isEmpty()) return;
        clock = Math.incrementExact(clock);
        for (DimensionConquest dimension : dimensions.values()) {
            Set<UUID> next = dimension.nextActive(clock, online);
            if (!next.equals(dimension.activeOwners)) {
                settle(dimension);
                dimension.activeOwners.clear();
                dimension.activeOwners.addAll(next);
                dimension.ownershipVersion++;
            }
            for (UUID owner : online) {
                if (dimension.heldUnits(owner) > 0) dimension.lastSeen.put(owner, clock);
            }
        }
        if (clock % 200 == 0) settleAll();
        setDirty();
    }

    public void settleAll() {
        dimensions.values().forEach(this::settle);
    }

    public void settle(DimensionConquest dimension) {
        long elapsed = clock - dimension.lastSettlement;
        if (elapsed <= 0) return;
        creditProduction(dimension, dimension.stage, elapsed);
        dimension.lastSettlement = clock;
        setDirty();
    }

    /** 先完成全部宽整数运算，再提交账户；溢出不丢失原时段。 */
    private void creditProduction(DimensionConquest dimension, int stage, long ticks) {
        int total = dimension.activeUnits();
        if (stage == 0 || total == 0 || ticks == 0) return;
        Map<UUID, ResourceAccount> pending = new LinkedHashMap<>();
        for (UUID owner : dimension.activeOwners) {
            int held = dimension.heldUnits(owner);
            if (held == 0) continue;
            ResourceAccount account = account(owner).copy();
            for (ConquestCatalog.Source source : dimension.sources()) {
                if (!source.species().isEmpty() && source.living() != livingMode(owner, dimension.dimension(), source.species())) continue;
                long rate = source.rateEighths(stage, dimension.losses());
                if (rate == 0) continue;
                BigInteger numerator = BigInteger.valueOf(rate).multiply(BigInteger.valueOf(ticks))
                        .multiply(BigInteger.valueOf(held)).multiply(BigInteger.valueOf(source.numerator()));
                BigInteger denominator = BigInteger.valueOf(9600L).multiply(BigInteger.valueOf(total))
                        .multiply(BigInteger.valueOf(source.denominator()))
                        .multiply(BigInteger.valueOf(source.category().timeDivisor()));
                account.creditFraction(source.resource(), numerator, denominator);
            }
            pending.put(owner, account);
        }
        accounts.putAll(pending);
    }

    /** 首胜由战斗结算调用；重放与新核心永远不增发该档奖励。 */
    public boolean victory(ResourceLocation id, int stage, Collection<UUID> participants) {
        DimensionConquest dimension = dimension(id);
        if (stage < 1 || stage > 6 || stage > dimension.stage + 1 || participants.isEmpty()) return false;
        settle(dimension);
        if (stage == 1) {
            for (UUID participant : participants) {
                if (dimension.units.putIfAbsent(participant, participant) == null) dimension.ownershipVersion++;
                dimension.lastSeen.put(participant, clock);
                if (dimension.heldUnits(participant) > 0) dimension.activeOwners.add(participant);
            }
        }
        int flag = 1 << (stage - 1);
        if ((dimension.firstClears & flag) == 0) {
            creditProduction(dimension, stage, 20L * 1200);
            dimension.firstClears |= flag;
        }
        dimension.stage = Math.max(dimension.stage, stage);
        setDirty();
        return true;
    }

    public boolean transfer(ResourceLocation id, UUID origin, UUID from, UUID to) {
        DimensionConquest dimension = dimension(id);
        if (from.equals(to) || !from.equals(dimension.units.get(origin))) return false;
        settle(dimension);
        dimension.units.put(origin, to);
        dimension.lastSeen.put(to, clock);
        dimension.activeOwners.add(to);
        if (dimension.heldUnits(from) == 0) dimension.activeOwners.remove(from);
        dimension.ownershipVersion++;
        setDirty();
        return true;
    }

    public int transferAll(ResourceLocation id, UUID from, UUID to) {
        DimensionConquest dimension = dimension(id);
        var origins = dimension.units.entrySet().stream().filter(entry -> entry.getValue().equals(from))
                .map(Map.Entry::getKey).toList();
        int count = 0;
        for (UUID origin : origins) if (transfer(id, origin, from, to)) count++;
        return count;
    }

    /** 调用者已校验材料和受益实例；记录冻结的目标集合与事务身份。 */
    public boolean recordLoss(ResourceLocation id, String loss, CompoundTag record) {
        DimensionConquest dimension = dimension(id);
        if (dimension.losses.containsKey(loss)) return false;
        settle(dimension);
        dimension.losses.put(loss, record.copy());
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", 2);
        tag.put("RealmCreations", realmCreations.save());
        tag.put("RealmWorks", realmWorks.save());
        tag.putLong("Clock", clock);
        ListTag dimensionsTag = new ListTag();
        dimensions.values().forEach(dimension -> dimensionsTag.add(dimension.save()));
        tag.put("Dimensions", dimensionsTag);
        ListTag accountsTag = new ListTag();
        accounts.forEach((owner, account) -> {
            CompoundTag entry = account.save();
            entry.putUUID("Owner", owner);
            accountsTag.add(entry);
        });
        tag.put("Accounts", accountsTag);
        ListTag coresTag = new ListTag();
        cores.values().forEach(core -> coresTag.add(core.save(true)));
        tag.put("Cores", coresTag);
        ListTag modeTags = new ListTag();
        livingModes.forEach((owner, modes) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            ListTag values = new ListTag();
            modes.forEach(value -> values.add(net.minecraft.nbt.StringTag.valueOf(value)));
            entry.put("Modes", values);
            modeTags.add(entry);
        });
        tag.put("LivingModes", modeTags);
        ListTag bodies = new ListTag();
        offlineBodies.forEach((owner, body) -> { CompoundTag entry = body.copy(); entry.putUUID("Owner", owner); bodies.add(entry); });
        tag.put("OfflineBodies", bodies);
        ListTag returned = new ListTag();
        returnedInstances.forEach((owner, instances) -> instances.forEach((id, instance) -> {
            CompoundTag entry = new CompoundTag(); entry.putUUID("Owner", owner); entry.put("Instance", instance.copy()); returned.add(entry);
        }));
        tag.put("ReturnedInstances", returned);
        ListTag retired = new ListTag();
        retiredHosts.forEach(host -> retired.add(net.minecraft.nbt.StringTag.valueOf(host.toString())));
        tag.put("RetiredHosts", retired);
        ListTag transferTags = new ListTag();
        transfers.forEach(order -> transferTags.add(net.minecraft.nbt.StringTag.valueOf(order.toString())));
        tag.put("Transfers", transferTags);
        return tag;
    }

    public static ConquestSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        ConquestSavedData data = new ConquestSavedData();
        data.realmCreations = com.arsenalgraft.realm.RealmCreationLedger.load(tag.getCompound("RealmCreations"));
        data.realmWorks = com.arsenalgraft.realm.RealmWorkLedger.load(tag.getCompound("RealmWorks"));
        data.clock = tag.getLong("Clock");
        ListTag dimensions = tag.getList("Dimensions", Tag.TAG_COMPOUND);
        for (int i = 0; i < dimensions.size(); i++) {
            DimensionConquest dimension = DimensionConquest.load(dimensions.getCompound(i));
            data.dimensions.put(dimension.dimension(), dimension);
        }
        ListTag accounts = tag.getList("Accounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < accounts.size(); i++) {
            CompoundTag entry = accounts.getCompound(i);
            data.accounts.put(entry.getUUID("Owner"), ResourceAccount.load(entry));
        }
        ListTag cores = tag.getList("Cores", Tag.TAG_COMPOUND);
        for (int i = 0; i < cores.size(); i++) {
            CoreRecord core = CoreRecord.load(cores.getCompound(i));
            data.cores.put(core.id(), core);
        }
        for (Tag value : tag.getList("LivingModes", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            Set<String> modes = new java.util.LinkedHashSet<>();
            entry.getList("Modes", Tag.TAG_STRING).forEach(mode -> modes.add(mode.getAsString()));
            data.livingModes.put(entry.getUUID("Owner"), modes);
        }
        for (Tag value : tag.getList("OfflineBodies", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            data.offlineBodies.put(entry.getUUID("Owner"), entry.copy());
        }
        for (Tag value : tag.getList("ReturnedInstances", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value, instance = entry.getCompound("Instance");
            data.returnedInstances.computeIfAbsent(entry.getUUID("Owner"), ignored -> new LinkedHashMap<>())
                    .put(instance.getUUID("SlotId"), instance.copy());
        }
        tag.getList("RetiredHosts", Tag.TAG_STRING).forEach(value -> data.retiredHosts.add(UUID.fromString(value.getAsString())));
        tag.getList("Transfers", Tag.TAG_STRING).forEach(value -> data.transfers.add(UUID.fromString(value.getAsString())));
        return data;
    }
}
