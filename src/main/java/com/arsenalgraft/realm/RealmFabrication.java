package com.arsenalgraft.realm;

import com.arsenalgraft.rift.conquest.ConquestDimensions;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 从正常库存凝聚界种；已付款的身份先恢复，再允许玩家开门。 */
public final class RealmFabrication {
    public static final Map<ResourceLocation, Long> HOME_COST = Map.of(
            ResourceLocation.withDefaultNamespace("copper_ingot"), 64L,
            ResourceLocation.withDefaultNamespace("iron_ingot"), 32L,
            ResourceLocation.withDefaultNamespace("coal"), 32L);
    public static final Map<ResourceLocation, Long> RESEARCH_COST = Map.of(
            ResourceLocation.withDefaultNamespace("paper"), 8L,
            ResourceLocation.withDefaultNamespace("copper_ingot"), 32L);
    private final MinecraftServer server;
    private final Map<UUID, Survey> surveys = new HashMap<>();
    private boolean recovered;
    private int retryAt;
    private boolean recoveryPending;

    private record Survey(ResourceLocation world, Set<ChunkPos> chunks) {}
    RealmFabrication(MinecraftServer server) { this.server = server; }
    public boolean recoveryPending() { return recoveryPending; }

    public static boolean unlocked(ConquestSavedData data, UUID player) {
        return data.dimensions().stream().anyMatch(dimension -> dimension.stage() > 0 && dimension.qualified(player));
    }

    public RealmRecord create(ServerPlayer player, RealmRecord.Kind kind, ResourceLocation source, UUID order) {
        var data = ConquestSavedData.get(server);
        var old = data.realmCreations().get(order);
        if (old != null) {
            if (!old.matches(player.getUUID(), source, kind)) throw new IllegalArgumentException("造界请求与原订单不一致");
            return materialize(old);
        }
        if (!unlocked(data, player.getUUID())) {
            RealmControl.message(player, "qualification_required"); return null;
        }
        if (kind == RealmRecord.Kind.HOME) {
            if (!source.equals(Level.OVERWORLD.location())) return null;
            UUID home = data.realmCreations().home(player.getUUID());
            if (home != null) return RealmSavedData.get(server).get(home);
        } else {
            RealmRecord current = RealmSavedData.get(server).get(player.level().dimension().location());
            if (current == null || current.kind() != RealmRecord.Kind.HOME || !current.mayBuild(player.getUUID())) {
                RealmControl.message(player, "home_required"); return null;
            }
            if (!data.realmCreations().imprints(player.getUUID()).contains(source)) {
                RealmControl.message(player, "imprint_required"); return null;
            }
        }
        var profile = ConquestDimensions.get(source);
        if (profile == null || kind == RealmRecord.Kind.MANIFESTATION && !profile.manifestation()
                || !server.registryAccess().registryOrThrow(Registries.LEVEL_STEM)
                .containsKey(ResourceKey.create(Registries.LEVEL_STEM, source))) {
            RealmControl.message(player, "source_unavailable"); return null;
        }
        var costs = kind == RealmRecord.Kind.HOME ? HOME_COST : profile.seedCost();
        if (!data.account(player.getUUID()).canPay(costs)) {
            RealmControl.message(player, "materials_missing"); return null;
        }
        RealmRecord record = RealmWorldData.create(server, player.getUUID(), source, kind);
        if (data.createRealm(order, record, costs, () -> data.flush(server)) == null) return null;
        RealmRecord applied = materialize(data.realmCreations().get(order));
        RealmControl.message(player, kind == RealmRecord.Kind.HOME ? "home_created" : "manifest_created");
        return applied;
    }

    public RealmRecord materialize(RealmCreationLedger.Creation creation) {
        var worlds = RealmSavedData.get(server);
        RealmRecord expected = creation.record(), actual = worlds.get(expected.id());
        if (actual == null) { worlds.add(expected); actual = expected; }
        else if (!actual.owner().equals(expected.owner()) || !actual.source().equals(expected.source())
                || actual.kind() != expected.kind() || actual.seed() != expected.seed() || !actual.stem().equals(expected.stem()))
            throw new IllegalStateException("已付款的世界身份与保存内容不一致");
        worlds.flush(server);
        var data = ConquestSavedData.get(server);
        if (actual.kind() == RealmRecord.Kind.MANIFESTATION) data.dimension(actual.dimension()).bindSource(actual.source(),
                ConquestDimensions.Profile.load(actual.conquestProfile()));
        data.realmCreations().applied(creation.order());
        try { data.flush(server); }
        catch (RuntimeException failure) { data.realmCreations().retry(creation.order()); throw failure; }
        return actual;
    }

    public boolean research(ServerPlayer player, ResourceLocation source) {
        var data = ConquestSavedData.get(server);
        if (ConquestDimensions.get(source) == null || !data.realmCreations().discovered().contains(source)) return false;
        return data.researchRealmSource(player.getUUID(), source, RESEARCH_COST, () -> data.flush(server));
    }

    void tick() {
        if (server.getTickCount() % 20 != 0 || server.getTickCount() < retryAt) return;
        try {
            recover();
            survey();
            recoveryPending = false;
        } catch (RuntimeException failure) {
            retryAt = server.getTickCount() + 200;
            recoveryPending = true;
            com.arsenalgraft.ArsenalGraft.LOGGER.error("[realm] 造界保存尚未完成，十秒后重试原身份", failure);
        }
    }

    private void recover() {
        var data = ConquestSavedData.get(server);
        var pending = data.realmCreations().pending().stream().findFirst().orElse(null);
        if (pending != null) materialize(pending);
        if (recovered) return;
        for (var dimension : data.dimensions()) if (dimension.stage() > 0 && dimension.profile() != null)
            data.realmCreations().remember(dimension.source());
        data.setDirty(); data.flush(server);
        recovered = true;
    }

    private void survey() {
        var data = ConquestSavedData.get(server);
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            online.add(player.getUUID());
            var world = player.level().dimension().location();
            RealmRecord realm = RealmSavedData.get(server).get(world);
            if (realm != null && realm.kind() == RealmRecord.Kind.HOME) continue;
            var dimension = data.dimension(world);
            if (dimension.profile() == null || data.realmCreations().imprints(player.getUUID()).contains(dimension.source())) continue;
            Survey survey = surveys.compute(player.getUUID(), (id, old) -> old != null && old.world.equals(world)
                    ? old : new Survey(world, new HashSet<>()));
            if (player.onGround() && !player.isSpectator()) survey.chunks.add(player.chunkPosition());
            if (survey.chunks.size() < 4 && !dimension.qualified(player.getUUID())) continue;
            if (data.realmCreations().learn(player.getUUID(), dimension.source())) {
                data.setDirty();
                try { data.flush(server); }
                catch (RuntimeException failure) { data.realmCreations().forget(player.getUUID(), dimension.source()); throw failure; }
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("realm.arsenalgraft.imprint_learned",
                        net.minecraft.network.chat.Component.translatable(dimension.profile().nameKey())), false);
            }
            surveys.remove(player.getUUID());
        }
        surveys.keySet().retainAll(online);
    }
}
