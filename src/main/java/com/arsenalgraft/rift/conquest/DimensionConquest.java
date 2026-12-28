package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 一个维度只有一份进度与产能；产权单位的身份是首次资格玩家的 UUID。 */
public final class DimensionConquest {
    public static final long DORMANCY_TICKS = 24L * 60 * 60 * 20;

    private final ResourceLocation dimension;
    private ResourceLocation source;
    private ConquestDimensions.Profile profile;
    int stage;
    int firstClears;
    int mountainFeeds;
    long lastSettlement;
    long ownershipVersion;
    final Map<UUID, UUID> units = new LinkedHashMap<>();
    final Map<UUID, Long> lastSeen = new LinkedHashMap<>();
    final Set<UUID> activeOwners = new LinkedHashSet<>();
    final Map<String, CompoundTag> losses = new LinkedHashMap<>();
    private final Set<ResourceLocation> seededSamples = new LinkedHashSet<>();
    private final WorldReserve reserve = new WorldReserve();
    private final Set<String> extractedSites = new LinkedHashSet<>();
    private final Set<String> channelSites = new LinkedHashSet<>();
    private boolean condensed;

    public DimensionConquest(ResourceLocation dimension, long clock) {
        this.dimension = dimension;
        this.source = dimension;
        lastSettlement = clock;
    }

    public ResourceLocation dimension() { return dimension; }
    public ResourceLocation source() { return source; }
    public ConquestDimensions.Profile profile() {
        if (profile == null) profile = ConquestDimensions.get(source);
        return profile;
    }
    public java.util.List<ConquestCatalog.Source> sources() {
        return profile() == null ? java.util.List.of() : profile().sources();
    }

    public void bindSource(ResourceLocation source, ConquestDimensions.Profile profile) {
        if (!this.source.equals(source) && (!this.source.equals(dimension) || stage > 0 || !units.isEmpty()))
            throw new IllegalStateException("不能改变已登记世界的来源类型");
        this.source = source;
        if (this.profile == null) this.profile = profile;
        registerReserves();
    }

    /** 登记各原料池储量；幂等，晋级／搬核／重登都不会重置。 */
    public void registerReserves() {
        if (!condensed) reserve.sizeForSources(sources());
    }

    public WorldReserve reserve() { return reserve; }

    /** 客户端快照只读，查产线时不创建池或重新估算储量。 */
    public boolean exhausted(ConquestCatalog.Source source) {
        return reserve.exhausted(source.category());
    }

    public boolean canProduce(ConquestCatalog.Source source) {
        return !condensed && !exhausted(source)
                && source.rateEighths(stage, losses.keySet(), seededSamples) > 0;
    }

    /** 该世界已通过实物投喂或搬山精炼完成定标的母本频段。 */
    public Set<ResourceLocation> seededSamples() { return Collections.unmodifiableSet(seededSamples); }

    public boolean isSeeded(ResourceLocation resource) {
        return resource != null && seededSamples.contains(resource);
    }

    public boolean seedSample(ResourceLocation resource) {
        return resource != null && seededSamples.add(resource);
    }

    public int mountainFeeds() { return mountainFeeds; }

    public void recordMountainFeed() { mountainFeeds++; }

    /** 该世界已经结算过的主动提取地点；同一地点不重复发奖。 */
    public Set<String> extractedSites() { return Collections.unmodifiableSet(extractedSites); }

    public boolean markExtracted(String site) { return extractedSites.add(site); }

    void noteChannelSite(String key) { channelSites.add(key); }

    void expireChannelSites() {
        extractedSites.removeAll(channelSites);
        channelSites.clear();
    }

    void restoreChannelSites(long window) {
        var legacyKey = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote("channel:" + dimension + ":")
                + "[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}:([0-9]+):[0-9]+:[A-Z]+");
        String current = Long.toString(window);
        extractedSites.removeIf(site -> {
            var match = legacyKey.matcher(site);
            if (!match.matches()) return false;
            if (!current.equals(match.group(1))) return true;
            channelSites.add(site);
            return false;
        });
    }

    /** 凝结后不得进入也不再产出；幂等。 */
    public boolean condensed() { return condensed; }

    public void condense() { condensed = true; }
    public int stage() { return stage; }
    public void setStageForValidation(int s) { this.stage = Math.clamp(s, 0, 6); }
    public long ownershipVersion() { return ownershipVersion; }
    public long lastSettlement() { return lastSettlement; }
    public Map<UUID, UUID> units() { return Collections.unmodifiableMap(units); }
    public Set<String> losses() { return Collections.unmodifiableSet(losses.keySet()); }
    public Map<String, CompoundTag> lossRecords() { return Collections.unmodifiableMap(losses); }
    public boolean qualified(UUID player) { return units.containsKey(player); }
    public boolean active(UUID player) { return activeOwners.contains(player); }

    public int heldUnits(UUID owner) {
        return (int) units.values().stream().filter(owner::equals).count();
    }

    public int activeUnits() {
        return (int) units.values().stream().filter(activeOwners::contains).count();
    }

    /** 休眠不授予他人对永久缺失的决定权。 */
    public boolean soleOwner(UUID owner) {
        return !units.isEmpty() && units.values().stream().allMatch(owner::equals);
    }

    Set<UUID> nextActive(long now, Set<UUID> online) {
        Set<UUID> next = new LinkedHashSet<>();
        for (UUID owner : units.values()) {
            if (online.contains(owner) || now - lastSeen.getOrDefault(owner, now) < DORMANCY_TICKS) {
                next.add(owner);
            }
        }
        return next;
    }

    public CompoundTag save() { return save(true); }
    public CompoundTag snapshot() { return save(false); }

    private CompoundTag save(boolean persistent) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", dimension.toString());
        tag.putString("Source", source.toString());
        if (persistent && profile() != null) tag.put("Profile", profile.save());
        tag.putInt("Stage", stage);
        tag.putInt("FirstClears", firstClears);
        tag.putInt("MountainFeeds", mountainFeeds);
        tag.putBoolean("Condensed", condensed);
        tag.putLong("LastSettlement", lastSettlement);
        tag.putLong("OwnershipVersion", ownershipVersion);
        ListTag seeded = new ListTag();
        seededSamples.forEach(item -> seeded.add(StringTag.valueOf(item.toString())));
        tag.put("SeededSamples", seeded);
        ListTag ownership = new ListTag();
        units.forEach((origin, owner) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Origin", origin);
            entry.putUUID("Owner", owner);
            ownership.add(entry);
        });
        tag.put("Units", ownership);
        ListTag presence = new ListTag();
        lastSeen.forEach((owner, seen) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putLong("LastSeen", seen);
            entry.putBoolean("Active", activeOwners.contains(owner));
            presence.add(entry);
        });
        tag.put("Presence", presence);
        CompoundTag missing = new CompoundTag();
        losses.forEach((id, record) -> {
            if (persistent) {
                missing.put(id, record.copy());
            } else {
                CompoundTag visible = new CompoundTag();
                for (String key : record.getAllKeys()) {
                    if (!key.equals("InstanceData") && !key.equals("HolderPlayer") && !key.equals("HolderPod")) {
                        visible.put(key, record.get(key).copy());
                    }
                }
                missing.put(id, visible);
            }
        });
        tag.put("Losses", missing);
        tag.put("Reserve", reserve.save());
        if (persistent) {
            ListTag sites = new ListTag();
            extractedSites.forEach(site -> sites.add(StringTag.valueOf(site)));
            tag.put("ExtractedSites", sites);
        }
        return tag;
    }

    public static DimensionConquest load(CompoundTag tag) {
        DimensionConquest data = new DimensionConquest(ResourceLocation.parse(tag.getString("Dimension")),
                tag.getLong("LastSettlement"));
        if (tag.contains("Source")) data.source = ResourceLocation.parse(tag.getString("Source"));
        if (tag.contains("Profile")) data.profile = ConquestDimensions.Profile.load(tag.getCompound("Profile"));
        data.stage = tag.getInt("Stage");
        data.firstClears = tag.getInt("FirstClears");
        data.mountainFeeds = tag.getInt("MountainFeeds");
        data.condensed = tag.getBoolean("Condensed");
        data.ownershipVersion = tag.getLong("OwnershipVersion");
        ListTag seeded = tag.getList("SeededSamples", Tag.TAG_STRING);
        for (int i = 0; i < seeded.size(); i++) {
            ResourceLocation parsed = ResourceLocation.tryParse(seeded.getString(i));
            if (parsed != null) data.seededSamples.add(parsed);
        }
        ListTag units = tag.getList("Units", Tag.TAG_COMPOUND);
        for (int i = 0; i < units.size(); i++) {
            CompoundTag unit = units.getCompound(i);
            data.units.put(unit.getUUID("Origin"), unit.getUUID("Owner"));
        }
        ListTag presence = tag.getList("Presence", Tag.TAG_COMPOUND);
        for (int i = 0; i < presence.size(); i++) {
            CompoundTag entry = presence.getCompound(i);
            UUID owner = entry.getUUID("Owner");
            data.lastSeen.put(owner, entry.getLong("LastSeen"));
            if (entry.getBoolean("Active")) data.activeOwners.add(owner);
        }
        CompoundTag losses = tag.getCompound("Losses");
        losses.getAllKeys().forEach(key -> data.losses.put(key, losses.getCompound(key).copy()));
        if (tag.contains("Reserve")) data.reserve.merge(WorldReserve.load(tag.getCompound("Reserve")));
        if (tag.contains("Profile")) data.registerReserves();
        ListTag sites = tag.getList("ExtractedSites", Tag.TAG_STRING);
        for (int i = 0; i < sites.size(); i++) data.extractedSites.add(sites.getString(i));
        return data;
    }
}
