package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 核心归属及实际创建的构件清单，迁址和拆除只处理本清单。 */
public final class CoreRecord {
    public enum Status { PREVIEW, CHECKING, REMOVING, BUILDING, READY, BLOCKED, RETIRED }

    private final UUID id;
    private final UUID owner;
    private final ResourceLocation dimension;
    BlockPos seed;
    CoreLayout layout;
    CoreLayout requested;
    Status status = Status.PREVIEW;
    int builtStage;
    int modelRevision;
    String problem = "";
    boolean dismantling;
    final Map<Long, ResourceLocation> placed = new LinkedHashMap<>();

    public CoreRecord(UUID owner, ResourceLocation dimension, BlockPos seed, CoreLayout layout) {
        this(UUID.randomUUID(), owner, dimension, seed, layout);
    }

    private CoreRecord(UUID id, UUID owner, ResourceLocation dimension, BlockPos seed, CoreLayout layout) {
        this.id = id;
        this.owner = owner;
        this.dimension = dimension;
        this.seed = seed.immutable();
        this.layout = layout;
        requested = layout;
    }

    public UUID id() { return id; }
    public UUID owner() { return owner; }
    public ResourceLocation dimension() { return dimension; }
    public BlockPos seed() { return seed; }
    public CoreLayout layout() { return layout; }
    public CoreLayout requested() { return requested; }
    public Status status() { return status; }
    public int builtStage() { return builtStage; }
    public int modelRevision() { return modelRevision; }
    public int placedCount() { return placed.size(); }
    public String problem() { return problem; }
    public boolean ready() { return status == Status.READY; }

    public void preview(CoreLayout next, BlockPos seed) {
        requested = next;
        this.seed = seed.immutable();
        status = Status.PREVIEW;
        problem = "";
        dismantling = false;
    }

    public void begin() {
        status = Status.CHECKING;
        problem = "";
    }

    public void dismantle() {
        dismantling = true;
        status = Status.REMOVING;
    }

    public CompoundTag save(boolean withBlocks) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putUUID("Owner", owner);
        tag.putString("Dimension", dimension.toString());
        tag.putLong("Seed", seed.asLong());
        tag.put("Layout", saveLayout(layout));
        tag.put("Requested", saveLayout(requested));
        tag.putString("Status", status.name());
        tag.putInt("BuiltStage", builtStage);
        tag.putInt("ModelRevision", modelRevision);
        tag.putString("Problem", problem);
        tag.putBoolean("Dismantling", dismantling);
        tag.putInt("PlacedCount", placed.size());
        if (withBlocks) {
            Map<ResourceLocation, it.unimi.dsi.fastutil.longs.LongArrayList> groups = new LinkedHashMap<>();
            placed.forEach((pos, block) -> groups.computeIfAbsent(block,
                    ignored -> new it.unimi.dsi.fastutil.longs.LongArrayList()).add(pos.longValue()));
            ListTag list = new ListTag();
            groups.forEach((block, positions) -> {
                CompoundTag group = new CompoundTag();
                group.putString("Block", block.toString());
                group.putLongArray("Positions", positions.toLongArray());
                list.add(group);
            });
            tag.put("Blocks", list);
        }
        return tag;
    }

    public static CompoundTag saveLayout(CoreLayout layout) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Center", layout.center().asLong());
        tag.putString("Route", layout.route().id());
        tag.putInt("Stage", layout.stage());
        tag.putBoolean("LowCeiling", layout.lowCeiling());
        tag.putInt("Rotation", layout.rotation());
        return tag;
    }

    public static CoreLayout loadLayout(CompoundTag tag) {
        return new CoreLayout(BlockPos.of(tag.getLong("Center")), RiftRitualRoute.fromId(tag.getString("Route")),
                tag.getInt("Stage"), tag.getBoolean("LowCeiling"), tag.getInt("Rotation"));
    }

    public static CoreRecord load(CompoundTag tag) {
        CoreRecord core = new CoreRecord(tag.getUUID("Id"), tag.getUUID("Owner"),
                ResourceLocation.parse(tag.getString("Dimension")), BlockPos.of(tag.getLong("Seed")),
                loadLayout(tag.getCompound("Layout")));
        core.requested = loadLayout(tag.getCompound("Requested"));
        core.status = Status.valueOf(tag.getString("Status"));
        core.builtStage = tag.getInt("BuiltStage");
        core.modelRevision = tag.getInt("ModelRevision");
        core.problem = tag.getString("Problem");
        core.dismantling = tag.getBoolean("Dismantling");
        ListTag groups = tag.getList("Blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < groups.size(); i++) {
            CompoundTag group = groups.getCompound(i);
            ResourceLocation block = ResourceLocation.parse(group.getString("Block"));
            for (long position : group.getLongArray("Positions")) core.placed.put(position, block);
        }
        return core;
    }
}
