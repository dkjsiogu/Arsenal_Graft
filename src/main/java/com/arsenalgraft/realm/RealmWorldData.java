package com.arsenalgraft.realm;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.storage.PrimaryLevelData;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 冻结生成配置，并为每次唤醒重新解码独立生成器。 */
final class RealmWorldData {
    private RealmWorldData() {}

    static RealmRecord create(MinecraftServer server, UUID owner, ResourceLocation source, RealmRecord.Kind kind) {
        UUID id = UUID.randomUUID();
        long seed = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        var registries = server.registryAccess();
        LevelStem sourceStem = registries.registryOrThrow(Registries.LEVEL_STEM)
                .getOrThrow(ResourceKey.create(Registries.LEVEL_STEM, source));
        LevelStem stem = sourceStem;
        if (kind == RealmRecord.Kind.HOME) {
            var settings = new FlatLevelGeneratorSettings(Optional.of(HolderSet.direct()),
                    registries.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.THE_VOID), List.of());
            stem = new LevelStem(sourceStem.type(), new FlatLevelSource(settings));
        }
        CompoundTag encoded = (CompoundTag) LevelStem.CODEC.encodeStart(
                registries.createSerializationContext(NbtOps.INSTANCE), stem).getOrThrow();
        LevelSettings settings = server.getWorldData().getLevelSettings();
        settings.gameRules().getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
        PrimaryLevelData data = new PrimaryLevelData(settings, options(seed, kind), special(kind), Lifecycle.stable());
        boolean end = kind == RealmRecord.Kind.MANIFESTATION && source.equals(net.minecraft.world.level.Level.END.location());
        data.setSpawn(end ? net.minecraft.server.level.ServerLevel.END_SPAWN_POINT : new net.minecraft.core.BlockPos(0, 80, 0),
                end ? net.minecraft.core.Direction.WEST.toYRot() : 0);
        RealmRecord record = new RealmRecord(id, owner, source, kind, seed, encoded, data.createTag(registries, null));
        var profile = com.arsenalgraft.rift.conquest.ConquestDimensions.get(source);
        if (profile != null) record.conquestProfile(profile.save());
        return record;
    }

    static LevelStem stem(MinecraftServer server, RealmRecord record) {
        return LevelStem.CODEC.parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                record.stem()).getOrThrow();
    }

    static PrimaryLevelData restore(MinecraftServer server, RealmRecord record) {
        var dynamic = new Dynamic<>(NbtOps.INSTANCE, record.state());
        LevelSettings settings = LevelSettings.parse(dynamic, server.getWorldData().getDataConfiguration());
        return PrimaryLevelData.parse(dynamic, settings, special(record.kind()), options(record.seed(), record.kind()), Lifecycle.stable());
    }

    private static WorldOptions options(long seed, RealmRecord.Kind kind) {
        return new WorldOptions(seed, kind != RealmRecord.Kind.HOME, false);
    }

    private static PrimaryLevelData.SpecialWorldProperty special(RealmRecord.Kind kind) {
        return kind == RealmRecord.Kind.HOME ? PrimaryLevelData.SpecialWorldProperty.FLAT : PrimaryLevelData.SpecialWorldProperty.NONE;
    }
}
