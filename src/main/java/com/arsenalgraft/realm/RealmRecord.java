package com.arsenalgraft.realm;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.PrimaryLevelData;

import java.util.UUID;

/** 世界身份与运行实例分离；种子和生成配置一经创建便固定。 */
public final class RealmRecord {
    public enum Kind { HOME, MANIFESTATION }

    private final UUID id, owner;
    private final ResourceLocation source;
    private final Kind kind;
    private final long seed;
    private final CompoundTag stem;
    private CompoundTag state;
    private RealmServerLevel runningLevel;
    private CompoundTag conquestProfile = new CompoundTag();
    private final java.util.Set<UUID> members = new java.util.LinkedHashSet<>();
    private final java.util.Set<UUID> guests = new java.util.LinkedHashSet<>();
    private long permissionVersion;
    private long editSequence;
    private final java.util.Map<Long, RealmFields.Field> fields = new java.util.LinkedHashMap<>();

    RealmRecord(UUID id, UUID owner, ResourceLocation source, Kind kind, long seed, CompoundTag stem, CompoundTag state) {
        this.id = id; this.owner = owner; this.source = source; this.kind = kind; this.seed = seed;
        this.stem = stem.copy(); this.state = state.copy();
    }

    public UUID id() { return id; }
    public UUID owner() { return owner; }
    public ResourceLocation source() { return source; }
    public Kind kind() { return kind; }
    public long seed() { return seed; }
    public ResourceLocation dimension() { return dimension(id); }
    public ResourceKey<Level> key() { return ResourceKey.create(Registries.DIMENSION, dimension()); }
    public CompoundTag stem() { return stem.copy(); }
    public CompoundTag state() { return state.copy(); }
    public CompoundTag conquestProfile() { return conquestProfile.copy(); }
    void conquestProfile(CompoundTag profile) { conquestProfile = profile.copy(); }
    public java.util.Set<UUID> members() {
        var all = new java.util.LinkedHashSet<>(members); all.add(owner); return java.util.Set.copyOf(all);
    }
    public java.util.Set<UUID> guests() { return java.util.Set.copyOf(guests); }
    public boolean mayBuild(UUID player) { return owner.equals(player) || members.contains(player); }
    public boolean mayVisit(UUID player) { return mayBuild(player) || guests.contains(player); }
    public long permissionVersion() { return permissionVersion; }
    public long editSequence() { return editSequence; }
    void editSequence(long sequence) { editSequence = sequence; }
    public RealmFields.Field field(net.minecraft.core.BlockPos pos) {
        var field = fields.get(new net.minecraft.world.level.ChunkPos(pos).toLong());
        return field != null && field.contains(pos) ? field : null;
    }
    void field(RealmFields.Field field) { fields.put(new net.minecraft.world.level.ChunkPos(field.anchor()).toLong(), field); }
    void removeField(net.minecraft.core.BlockPos anchor) { fields.remove(new net.minecraft.world.level.ChunkPos(anchor).toLong()); }
    public void invite(UUID player, boolean builder) {
        if (owner.equals(player)) return;
        if (builder ? members.contains(player) : guests.contains(player)) return;
        guests.remove(player); members.remove(player);
        (builder ? members : guests).add(player); permissionVersion++;
    }
    public void revoke(UUID player) {
        if (members.remove(player) | guests.remove(player)) permissionVersion++;
    }
    record Permissions(java.util.Set<UUID> members, java.util.Set<UUID> guests, long version) {}
    Permissions permissions() { return new Permissions(java.util.Set.copyOf(members), guests(), permissionVersion); }
    void restorePermissions(Permissions previous) {
        members.clear(); members.addAll(previous.members()); guests.clear(); guests.addAll(previous.guests());
        permissionVersion = previous.version();
    }

    static ResourceLocation dimension(UUID id) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", "realm/" + id); }
    void attach(RealmServerLevel level) { runningLevel = level; }

    void detach() {
        state = captureState(); runningLevel = null;
    }

    private CompoundTag captureState() {
        if (runningLevel == null) return state.copy();
        var data = (PrimaryLevelData) runningLevel.getLevelData();
        if (runningLevel.getDragonFight() != null) data.setEndDragonFightData(runningLevel.getDragonFight().saveData());
        data.setWorldBorder(runningLevel.getWorldBorder().createSettings());
        return data.createTag(runningLevel.registryAccess(), null);
    }

    /** 保存时直接捕获正在运行的世界数据，避免主世界先保存导致时间落后。 */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id); tag.putUUID("Owner", owner);
        tag.putString("Source", source.toString()); tag.putString("Kind", kind.name());
        tag.putLong("Seed", seed); tag.put("Stem", stem.copy());
        tag.put("ConquestProfile", conquestProfile.copy()); tag.putLong("PermissionVersion", permissionVersion);
        tag.putLong("EditSequence", editSequence);
        var regions = new net.minecraft.nbt.ListTag(); fields.values().forEach(field -> regions.add(field.save()));
        tag.put("Fields", regions);
        var builders = new net.minecraft.nbt.ListTag(); var visitors = new net.minecraft.nbt.ListTag();
        members.forEach(member -> builders.add(net.minecraft.nbt.StringTag.valueOf(member.toString())));
        guests.forEach(guest -> visitors.add(net.minecraft.nbt.StringTag.valueOf(guest.toString())));
        tag.put("Members", builders); tag.put("Guests", visitors);
        tag.put("WorldData", captureState());
        return tag;
    }

    public static RealmRecord load(CompoundTag tag) {
        RealmRecord record = new RealmRecord(tag.getUUID("Id"), tag.getUUID("Owner"), ResourceLocation.parse(tag.getString("Source")),
                Kind.valueOf(tag.getString("Kind")), tag.getLong("Seed"), tag.getCompound("Stem"), tag.getCompound("WorldData"));
        record.conquestProfile = tag.getCompound("ConquestProfile").copy();
        record.permissionVersion = tag.getLong("PermissionVersion");
        record.editSequence = tag.getLong("EditSequence");
        tag.getList("Fields", net.minecraft.nbt.Tag.TAG_COMPOUND).forEach(value -> record.field(RealmFields.Field.load((CompoundTag) value)));
        tag.getList("Members", net.minecraft.nbt.Tag.TAG_STRING).forEach(value -> record.members.add(UUID.fromString(value.getAsString())));
        tag.getList("Guests", net.minecraft.nbt.Tag.TAG_STRING).forEach(value -> record.guests.add(UUID.fromString(value.getAsString())));
        return record;
    }
}
