package com.arsenalgraft.realm;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 休眠世界仅保留描述；加载此账本不会创建 ServerLevel 或区块票据。 */
public final class RealmSavedData extends SavedData {
    private final Map<ResourceLocation, RealmRecord> worlds = new LinkedHashMap<>();
    private final Map<UUID, Map<ResourceLocation, RealmArrival>> returns = new LinkedHashMap<>();
    private final Map<UUID, RealmArrival> nativeReturns = new LinkedHashMap<>();
    private final Map<UUID, java.util.LinkedHashSet<ResourceLocation>> access = new LinkedHashMap<>();

    public static RealmSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(RealmSavedData::new, RealmSavedData::load, null), "arsenalgraft_realms");
    }

    public RealmRecord get(UUID id) { return worlds.get(RealmRecord.dimension(id)); }
    public RealmRecord get(ResourceLocation dimension) { return worlds.get(dimension); }
    public Collection<RealmRecord> worlds() { return Collections.unmodifiableCollection(worlds.values()); }
    public int accessibleCount(UUID player) { return access.getOrDefault(player, new java.util.LinkedHashSet<>()).size(); }
    public java.util.List<RealmRecord> page(UUID player, int offset, int size) {
        var ids = access.get(player);
        return ids == null ? java.util.List.of() : ids.stream().skip(Math.max(0, offset)).limit(size).map(worlds::get).toList();
    }
    public RealmArrival returnTo(UUID player, ResourceLocation world) { return returns.getOrDefault(player, Map.of()).get(world); }
    public RealmArrival nativeReturn(UUID player) { return nativeReturns.get(player); }
    public void rememberReturn(UUID player, RealmRecord destination, RealmArrival from) {
        Map<ResourceLocation, RealmArrival> routes = returns.computeIfAbsent(player, ignored -> new LinkedHashMap<>());
        boolean nativeFrom = !worlds.containsKey(from.dimension());
        if (destination.kind() != RealmRecord.Kind.HOME || nativeFrom || !routes.containsKey(destination.dimension()))
            routes.put(destination.dimension(), from);
        if (nativeFrom) nativeReturns.put(player, from);
        setDirty();
    }

    public void add(RealmRecord record) {
        if (worlds.putIfAbsent(record.dimension(), record) != null) throw new IllegalStateException("世界身份已经存在");
        record.members().forEach(player -> index(player, record));
        record.guests().forEach(player -> index(player, record));
        setDirty();
    }

    private void index(UUID player, RealmRecord record) {
        var ids = access.computeIfAbsent(player, ignored -> new java.util.LinkedHashSet<>());
        if (record.mayVisit(player)) ids.add(record.dimension()); else ids.remove(record.dimension());
        if (ids.isEmpty()) access.remove(player);
    }

    public boolean changeAccess(MinecraftServer server, UUID actor, RealmRecord world, UUID player, Boolean builder) {
        if (!world.owner().equals(actor) || world.owner().equals(player)) return false;
        var previous = world.permissions();
        if (builder == null) world.revoke(player); else world.invite(player, builder);
        if (previous.version() == world.permissionVersion()) return true;
        index(player, world); setDirty();
        try { flush(server); }
        catch (RuntimeException failure) { world.restorePermissions(previous); index(player, world); setDirty(); throw failure; }
        var online = server.getPlayerList().getPlayer(player);
        if (online != null && online.level().dimension().location().equals(world.dimension()) && !world.mayBuild(player)) {
            if (online.containerMenu != online.inventoryMenu) online.closeContainer();
            if (!world.mayVisit(player)) RealmRuntime.get(server).returns().start(online, true);
        }
        return true;
    }

    /** 身份先落盘再创建运行实例，写入失败明确传回调用者。 */
    public void flush(MinecraftServer server) {
        com.arsenalgraft.persistence.SavedDataCommit.flush(server, "arsenalgraft_realms", this);
    }

    public static RealmSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        RealmSavedData data = new RealmSavedData();
        for (Tag entry : tag.getList("Worlds", Tag.TAG_COMPOUND)) {
            RealmRecord record = RealmRecord.load((CompoundTag) entry);
            data.add(record);
        }
        for (Tag value : tag.getList("Returns", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value;
            var player = row.getUUID("Player");
            data.returns.computeIfAbsent(player, ignored -> new LinkedHashMap<>()).put(
                    ResourceLocation.parse(row.getString("World")), RealmArrival.load(row.getCompound("At")));
        }
        for (Tag value : tag.getList("NativeReturns", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value;
            data.nativeReturns.put(row.getUUID("Player"), RealmArrival.load(row.getCompound("At")));
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", 2);
        ListTag list = new ListTag();
        worlds.values().forEach(record -> list.add(record.save()));
        tag.put("Worlds", list);
        ListTag routes = new ListTag(), nativeRoutes = new ListTag();
        returns.forEach((player, destinations) -> destinations.forEach((world, arrival) -> {
            CompoundTag row = new CompoundTag(); row.putUUID("Player", player);
            row.putString("World", world.toString()); row.put("At", arrival.save()); routes.add(row);
        }));
        nativeReturns.forEach((player, arrival) -> {
            CompoundTag row = new CompoundTag(); row.putUUID("Player", player); row.put("At", arrival.save()); nativeRoutes.add(row);
        });
        tag.put("Returns", routes); tag.put("NativeReturns", nativeRoutes);
        return tag;
    }
}
