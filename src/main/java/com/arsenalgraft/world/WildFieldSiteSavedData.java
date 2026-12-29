package com.arsenalgraft.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent index for the sparse, deterministic wilderness body-engineering sites. */
public final class WildFieldSiteSavedData extends SavedData {
    public static final String FILE_ID = "arsenalgraft_wild_sites";

    public enum SiteType {
        MECHANICAL_RELAY("mechanical_relay", 0xFFB15C),
        FLESH_CHRYSALIS("flesh_chrysalis", 0xE05248),
        AXIOM_OBELISK("axiom_obelisk", 0xB6A0FF);

        private final String id;
        private final int accentColor;

        SiteType(String id, int accentColor) {
            this.id = id;
            this.accentColor = accentColor;
        }

        public String id() {
            return id;
        }

        public int accentColor() {
            return accentColor;
        }

        public static SiteType fromId(String id) {
            for (SiteType type : values()) {
                if (type.id.equals(id)) return type;
            }
            return MECHANICAL_RELAY;
        }
    }

    /** A record is immutable so callers cannot mutate the saved-data index behind its back. */
    public record SiteRecord(String sectorKey, SiteType type, BlockPos pos,
                             boolean guardianSpawned, boolean cleared, Set<UUID> discoveredBy) {
        public SiteRecord {
            sectorKey = sectorKey == null ? "" : sectorKey;
            type = type == null ? SiteType.MECHANICAL_RELAY : type;
            pos = pos == null ? BlockPos.ZERO : pos.immutable();
            discoveredBy = discoveredBy == null
                    ? Set.of()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(discoveredBy));
        }

        SiteRecord withGuardianSpawned(boolean value) {
            return new SiteRecord(sectorKey, type, pos, value, cleared, discoveredBy);
        }

        SiteRecord withCleared(boolean value) {
            return new SiteRecord(sectorKey, type, pos, guardianSpawned, value, discoveredBy);
        }

        SiteRecord withDiscovery(UUID playerId) {
            Set<UUID> players = new LinkedHashSet<>(discoveredBy);
            players.add(playerId);
            return new SiteRecord(sectorKey, type, pos, guardianSpawned, cleared, players);
        }
    }

    private final Map<String, SiteRecord> sites = new LinkedHashMap<>();

    public static WildFieldSiteSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(WildFieldSiteSavedData::new, WildFieldSiteSavedData::load, null), FILE_ID);
    }

    public Collection<SiteRecord> allSites() {
        return Collections.unmodifiableCollection(sites.values());
    }

    public SiteRecord getSector(String sectorKey) {
        return sites.get(sectorKey);
    }

    public boolean hasSiteWithin(BlockPos pos, int minDistance) {
        if (pos == null) return false;
        double range = Math.max(0, minDistance);
        double rangeSqr = range * range;
        return sites.values().stream().anyMatch(site -> site.pos().distSqr(pos) < rangeSqr);
    }

    public void recordSite(String sectorKey, SiteType type, BlockPos pos) {
        if (sectorKey == null || sectorKey.isBlank() || pos == null) return;
        if (sites.containsKey(sectorKey)) return;
        sites.put(sectorKey, new SiteRecord(sectorKey, type, pos, false, false, Set.of()));
        setDirty();
    }

    public void markGuardianSpawned(String sectorKey) {
        update(site -> site.withGuardianSpawned(true), sectorKey);
    }

    public void markCleared(String sectorKey) {
        update(site -> site.withCleared(true), sectorKey);
    }

    public boolean markDiscovered(String sectorKey, UUID playerId) {
        if (playerId == null) return false;
        SiteRecord site = sites.get(sectorKey);
        if (site == null || site.discoveredBy().contains(playerId)) return false;
        sites.put(sectorKey, site.withDiscovery(playerId));
        setDirty();
        return true;
    }

    public int distinctDiscoveredTypes(UUID playerId) {
        if (playerId == null) return 0;
        EnumSet<SiteType> types = EnumSet.noneOf(SiteType.class);
        for (SiteRecord site : sites.values()) {
            if (site.discoveredBy().contains(playerId)) types.add(site.type());
        }
        return types.size();
    }

    private void update(java.util.function.UnaryOperator<SiteRecord> mapper, String sectorKey) {
        SiteRecord site = sites.get(sectorKey);
        if (site == null) return;
        SiteRecord updated = mapper.apply(site);
        if (!updated.equals(site)) {
            sites.put(sectorKey, updated);
            setDirty();
        }
    }

    public static WildFieldSiteSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        WildFieldSiteSavedData data = new WildFieldSiteSavedData();
        ListTag entries = tag.getList("Sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag row = entries.getCompound(i);
            String sector = row.getString("Sector");
            if (sector.isBlank()) continue;
            BlockPos pos = new BlockPos(row.getInt("X"), row.getInt("Y"), row.getInt("Z"));
            Set<UUID> discovered = new LinkedHashSet<>();
            ListTag players = row.getList("DiscoveredBy", Tag.TAG_COMPOUND);
            for (int p = 0; p < players.size(); p++) {
                CompoundTag player = players.getCompound(p);
                if (player.hasUUID("Player")) discovered.add(player.getUUID("Player"));
            }
            data.sites.put(sector, new SiteRecord(sector,
                    SiteType.fromId(row.getString("Type")), pos,
                    row.getBoolean("GuardianSpawned"), row.getBoolean("Cleared"), discovered));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        for (SiteRecord site : sites.values()) {
            CompoundTag row = new CompoundTag();
            row.putString("Sector", site.sectorKey());
            row.putString("Type", site.type().id());
            row.putInt("X", site.pos().getX());
            row.putInt("Y", site.pos().getY());
            row.putInt("Z", site.pos().getZ());
            row.putBoolean("GuardianSpawned", site.guardianSpawned());
            row.putBoolean("Cleared", site.cleared());
            ListTag players = new ListTag();
            for (UUID playerId : site.discoveredBy()) {
                CompoundTag player = new CompoundTag();
                player.putUUID("Player", playerId);
                players.add(player);
            }
            row.put("DiscoveredBy", players);
            entries.add(row);
        }
        tag.put("Sites", entries);
        return tag;
    }
}
