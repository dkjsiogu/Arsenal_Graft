package com.arsenalgraft.realm;

import com.arsenalgraft.mixin.RealmServerAccess;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.PrimaryLevelData;

import java.util.List;

/** 独立世界数据也在父类构造期间可用，区块随机状态不会沿用主世界种子。 */
public final class RealmServerLevel extends ServerLevel {
    private RealmRecord realm;
    private net.minecraft.core.BlockPos workPosition;
    private static final ChunkProgressListener PROGRESS = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos center) {}
        @Override public void onStatusChange(ChunkPos chunk, ChunkStatus status) {}
        @Override public void start() {}
        @Override public void stop() {}
    };

    RealmServerLevel(MinecraftServer server, RealmRecord record, PrimaryLevelData data, LevelStem stem) {
        super(server, Util.backgroundExecutor(), ((RealmServerAccess) server).arsenalgraft$storageSource(), data,
                record.key(), stem, PROGRESS, false, BiomeManager.obfuscateSeed(record.seed()), List.of(), true, null);
        realm = record;
        getWorldBorder().applySettings(data.getWorldBorder());
        if (record.kind() == RealmRecord.Kind.MANIFESTATION && record.source().equals(net.minecraft.world.level.Level.END.location()))
            setDragonFight(new EndDragonFight(this, record.seed(), data.endDragonFightData()));
    }

    public RealmRecord realm() { return realm; }
    public WorldOptions worldOptions() { return ((PrimaryLevelData) getLevelData()).worldGenOptions(); }
    @Override public long getSeed() { return worldOptions().seed(); }
    @Override public boolean isFlat() { return ((PrimaryLevelData) getLevelData()).isFlatWorld(); }

    boolean placeForWork(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        workPosition = pos.immutable();
        try { return setBlock(pos, state, 2); }
        finally { workPosition = null; }
    }

    @Override public boolean setBlock(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state,
                                      int flags, int recursionLeft) {
        if (realm != null && realm.kind() == RealmRecord.Kind.HOME && !pos.equals(workPosition) && RealmConstruction.locked(this, pos)) return false;
        return super.setBlock(pos, state, flags, recursionLeft);
    }

    @Override public boolean destroyBlock(net.minecraft.core.BlockPos pos, boolean drops, net.minecraft.world.entity.Entity entity,
                                          int recursionLeft) {
        if (realm != null && realm.kind() == RealmRecord.Kind.HOME && RealmConstruction.locked(this, pos)) return false;
        return super.destroyBlock(pos, drops, entity, recursionLeft);
    }
}
