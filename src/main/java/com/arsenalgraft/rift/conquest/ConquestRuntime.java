package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.LocalText;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.network.SyncConquestPacket;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 种核、局部挑战和建筑交通；长期进度全部保存在维度账本中。 */
public final class ConquestRuntime {
    private static final Map<UUID, ConquestBattle> BATTLES = new LinkedHashMap<>();
    private static final Map<UUID, LinkedHashSet<UUID>> PARTIES = new HashMap<>();
    private static final Map<UUID, BlockPos> SELECTED_SEEDS = new HashMap<>();
    private static final Map<UUID, UUID> SELECTED_CORES = new HashMap<>();
    private static final Map<UUID, Travel> TRAVEL = new HashMap<>();
    private static final Map<UUID, SourceSent> SOURCES_SENT = new HashMap<>();
    private record SourceSent(net.minecraft.server.network.ServerGamePacketListenerImpl connection,
                              ConquestDimensions.Profile profile, net.minecraft.resources.ResourceLocation dimension) {}
    private static final TicketType<UUID> TRAVEL_TICKET = TicketType.create("arsenalgraft_core_travel", UUID::compareTo, 60);

    private ConquestRuntime() {}
    public static void invalidateSources(UUID player) { SOURCES_SENT.remove(player); }

    public static void tick(MinecraftServer server) {
        ConquestSavedData data = ConquestSavedData.get(server);
        data.tick(server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).collect(Collectors.toSet()));
        ConquestPvP.tick(server);
        CoreBuildConfirmation.tick(server);
        CoreBuilder.tick(server, data);
        List.copyOf(BATTLES.values()).forEach(ConquestBattle::tick);
        tickTravel(server, data.clock());
        WorldLossRuntime.tick();
        if (data.clock() % 20 == 0) {
            server.getPlayerList().getPlayers().forEach(ConquestRuntime::sync);
        } else if (data.clock() % 5 == 0 && !BATTLES.isEmpty()) {
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                if (battle(sp.getUUID()) != null) sync(sp);
            }
        }
    }

    public static void stop() {
        BATTLES.values().forEach(battle -> battle.finish(false, LocalText.encode("message.arsenalgraft.conquest.result_saved")));
        BATTLES.clear();
        PARTIES.clear();
        SELECTED_SEEDS.clear();
        SELECTED_CORES.clear();
        TRAVEL.values().forEach(Travel::release);
        TRAVEL.clear();
        SOURCES_SENT.clear();
        CoreBuilder.reset();
        CoreBuildConfirmation.reset();
        ConquestSacrifices.stop();
        com.arsenalgraft.realm.RealmCondensation.stop();
    }

    public static ConquestBattle battle(UUID player) {
        return BATTLES.values().stream().filter(battle -> battle.party().contains(player) && !battle.done()).findFirst().orElse(null);
    }

    /** 施工、战斗与尚未抵达的交通都必须完成后才能关闭世界。 */
    public static boolean keepsDimensionActive(ServerLevel level) {
        var dimension = level.dimension().location();
        return BATTLES.values().stream().anyMatch(battle -> !battle.done() && battle.core().dimension().equals(dimension))
                || TRAVEL.values().stream().anyMatch(travel -> travel.level() == level)
                || ConquestSavedData.get(level.getServer()).cores().stream().anyMatch(core -> core.dimension().equals(dimension)
                && switch (core.status()) {
                    case CHECKING, WARNING, REMOVING, CLEARING, BUILDING -> true;
                    default -> false;
                });
    }

    public static ConquestBattle battleForUnit(UUID unit) {
        return BATTLES.values().stream().filter(battle -> !battle.done() && battle.unitIds().contains(unit)).findFirst().orElse(null);
    }

    public record CombatContext(int stage, double avgGraftScore) {}

    public static CombatContext activeCombatContext(ServerLevel level, BlockPos pos) {
        var dimension = level.dimension().location();
        for (ConquestBattle battle : BATTLES.values()) {
            if (battle.done() || !battle.core().dimension().equals(dimension)) continue;
            if (!battle.core().layout().challengeBounds().inflate(32.0D).contains(Vec3.atCenterOf(pos))) continue;
            List<ServerPlayer> members = battle.participants();
            double totalScore = 0.0D;
            for (ServerPlayer member : members) {
                var data = member.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                totalScore += com.arsenalgraft.combat.CombatSurvivalScaling.graftPowerScore(data.getAllModifications());
            }
            double avg = members.isEmpty() ? 0.0D : totalScore / members.size();
            return new CombatContext(battle.stage(), avg);
        }
        return null;
    }

    public static ConquestBattle battleById(UUID id) {
        return BATTLES.values().stream().filter(battle -> !battle.done() && battle.id().equals(id)).findFirst().orElse(null);
    }

    public static CoreRecord core(ServerPlayer player) {
        ConquestBattle battle = battle(player.getUUID());
        if (battle != null) return battle.core();
        var data = ConquestSavedData.get(player.server);
        UUID selected = SELECTED_CORES.get(player.getUUID());
        if (selected != null) {
            CoreRecord viewed = data.cores().stream().filter(core -> core.id().equals(selected)
                    && core.dimension().equals(player.level().dimension().location())
                    && core.status() != CoreRecord.Status.RETIRED
                    && core.layout().challengeBounds().contains(player.position())).findFirst().orElse(null);
            if (viewed != null) return viewed;
            SELECTED_CORES.remove(player.getUUID());
        }
        return data.core(player.getUUID(), player.level().dimension().location());
    }

    public static void selectCore(ServerPlayer player, BlockPos pos) {
        CoreBuildConfirmation.cancel(player.getUUID());
        ConquestSavedData.get(player.server).cores().stream().filter(core -> core.dimension().equals(
                player.level().dimension().location()) && core.placed.containsKey(pos.asLong()))
                .findFirst().ifPresent(core -> SELECTED_CORES.put(player.getUUID(), core.id()));
        sync(player);
    }

    public static void selectSeed(ServerPlayer player, BlockPos pos) {
        CoreBuildConfirmation.cancel(player.getUUID());
        if (player.serverLevel().getBlockState(pos).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            SELECTED_SEEDS.put(player.getUUID(), pos.immutable());
            SELECTED_CORES.remove(player.getUUID());
        }
        sync(player);
    }

    private static BlockPos seed(ServerPlayer player) {
        BlockPos selected = SELECTED_SEEDS.get(player.getUUID());
        if (selected != null && selected.distSqr(player.blockPosition()) <= 32 * 32
                && player.serverLevel().getBlockState(selected).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) return selected;
        for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-12, -6, -12),
                player.blockPosition().offset(12, 6, 12))) {
            if (player.serverLevel().getBlockState(pos).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) return pos.immutable();
        }
        return null;
    }

    public static void preview(ServerPlayer player, RiftRitualRoute route) {
        if (battle(player.getUUID()) != null) { tell(player, Component.translatable("message.arsenalgraft.conquest.battle_running")); return; }
        CoreBuildConfirmation.cancel(player.getUUID());
        BlockPos seed = seed(player);
        if (seed == null) { tell(player, Component.translatable("message.arsenalgraft.conquest.need_seed")); return; }
        ConquestSavedData data = ConquestSavedData.get(player.server);
        var dimension = player.level().dimension().location();
        var realm = com.arsenalgraft.realm.RealmSavedData.get(player.server).get(dimension);
        if (realm != null && !realm.mayBuild(player.getUUID())) {
            tell(player, Component.translatable("message.arsenalgraft.conquest.need_permission")); return;
        }
        if (realm != null && realm.kind() == com.arsenalgraft.realm.RealmRecord.Kind.HOME) {
            tell(player, Component.translatable("message.arsenalgraft.conquest.home_world")); return;
        }
        if (data.dimension(dimension).profile() == null) {
            tell(player, Component.translatable("message.arsenalgraft.conquest.no_catalog")); return;
        }
        int stage = Math.max(1, data.dimension(dimension).stage());
        BlockPos aligned = CoreLayout.align(seed);
        boolean compactSky = player.level().dimensionType().hasCeiling()
                || (player.level().getMaxBuildHeight() - aligned.getY())
                < new CoreLayout(aligned, route, 6, false, 0).height();
        CoreLayout layout = new CoreLayout(aligned, route, stage, compactSky, 0);
        CoreRecord core = data.core(player.getUUID(), dimension);
        if (core == null) {
            core = new CoreRecord(player.getUUID(), dimension, seed, layout);
            data.addCore(core);
        } else {
            CoreBuilder.restart(core);
            core.preview(layout, seed);
        }
        SELECTED_CORES.put(player.getUUID(), core.id());
        data.setDirty();
        sync(player);
    }

    public static void adjustPreview(ServerPlayer player, int height, boolean rotate) {
        CoreRecord core = owned(player);
        if (core == null || battle(player.getUUID()) != null) return;
        CoreBuildConfirmation.cancel(player.getUUID());
        CoreLayout old = core.requested();
        core.preview(new CoreLayout(old.center().offset(0, height, 0), old.route(), old.stage(), old.lowCeiling(),
                old.rotation() + (rotate ? 1 : 0)), core.seed());
        CoreBuilder.restart(core);
        ConquestSavedData.get(player.server).setDirty();
        sync(player);
    }

    public static void build(ServerPlayer player, UUID coreId, UUID press) {
        CoreRecord core = owned(player);
        if (core == null || !CoreBuildConfirmation.consume(player, core, coreId, press)) return;
        CoreBuilder.restart(core);
        core.approveDestruction();
        core.begin();
        ConquestSavedData.get(player.server).setDirty();
        com.arsenalgraft.progression.ArsenalProgression.recordMegastructureActivation(player);
        com.arsenalgraft.network.BodySignalEventPacket.send(player,
                com.arsenalgraft.network.BodySignalEventPacket.EventKind.CORE_EXPAND, core.requested().stage());
        tell(player, Component.translatable("message.arsenalgraft.conquest.bounds_confirmed"));
        sync(player);
    }

    public static void dismantle(ServerPlayer player) {
        CoreRecord core = owned(player);
        if (core == null || battle(player.getUUID()) != null) return;
        CoreBuildConfirmation.cancel(player.getUUID());
        CoreBuilder.restart(core);
        core.dismantle();
        ConquestSavedData.get(player.server).setDirty();
    }

    private static CoreRecord owned(ServerPlayer player) {
        CoreRecord core = core(player);
        return core != null && core.owner().equals(player.getUUID()) ? core : null;
    }

    public static void join(ServerPlayer player, UUID leader) {
        if (battle(player.getUUID()) != null || battle(leader) != null) return;
        ServerPlayer owner = player.server.getPlayerList().getPlayer(leader);
        if (owner == null || owner.serverLevel() != player.serverLevel()) return;
        CoreRecord core = owned(owner);
        if (core == null || !core.layout().challengeBounds().contains(player.position())) return;
        LinkedHashSet<UUID> team = PARTIES.computeIfAbsent(leader, ignored -> new LinkedHashSet<>(List.of(leader)));
        if (team.size() >= 4) { tell(player, Component.translatable("message.arsenalgraft.conquest.party_full")); return; }
        PARTIES.values().forEach(other -> { if (other != team) other.remove(player.getUUID()); });
        team.add(player.getUUID());
        tell(player, Component.translatable("message.arsenalgraft.conquest.joined", owner.getName()));
        sync(player);
        sync(owner);
    }

    public static void leave(ServerPlayer player) {
        PARTIES.values().forEach(team -> team.remove(player.getUUID()));
        sync(player);
    }

    /** 开战提示与终端共用的近战输出估算，读真实属性与机械臂上的武器。 */
    public static int meleeOutput(ServerPlayer player) {
        int armWeapons = com.arsenalgraft.combat.MechanicalArmWeaponCache.getWeapons(player).size();
        return (int) Math.round(ConquestCombat.meleeOutput(player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                player.getAttributeValue(Attributes.ATTACK_SPEED), armWeapons));
    }

    /** 保留实测计量查询接口（去 RPG 化后 outputFloor 为 0，不再弹传统秒伤锁警告）。 */
    public static OutputCheck outputCheck(ServerPlayer player, ConquestCombat.Budget budget, double difficulty) {
        boolean measured = budget.measuredOutput();
        return new OutputCheck(budget.outputFloor(difficulty), measured ? ConquestOutputMeter.peak(player) : meleeOutput(player), measured);
    }

    public record OutputCheck(int floor, int value, boolean measured) {
        public boolean known() { return value >= 0; }
        public boolean lacking() { return known() && value < floor; }
    }

    public static void challenge(ServerPlayer player, int requestedStage) {
        CoreRecord core = owned(player);
        if (core == null || !core.ready()) { tell(player, Component.translatable("message.arsenalgraft.conquest.core_not_ready")); return; }
        if (battle(player.getUUID()) != null) return;
        if (!core.layout().challengeBounds().contains(player.position())) { tell(player, Component.translatable("message.arsenalgraft.conquest.enter_area")); return; }
        var data = ConquestSavedData.get(player.server);
        var dimension = data.dimension(core.dimension());
        int stage = requestedStage > 0 ? requestedStage
                : dimension.qualified(player.getUUID()) ? Math.min(6, dimension.stage() + 1) : 1;
        if (stage < 1 || stage > 6 || stage > dimension.stage() + 1) return;
        List<UUID> party = new ArrayList<>(PARTIES.getOrDefault(player.getUUID(), new LinkedHashSet<>(List.of(player.getUUID()))));
        if (!party.contains(player.getUUID())) party.addFirst(player.getUUID());
        party.removeIf(id -> {
            ServerPlayer member = player.server.getPlayerList().getPlayer(id);
            return member == null || !member.isAlive() || member.serverLevel() != player.serverLevel()
                    || !core.layout().challengeBounds().contains(member.position()) || battle(id) != null;
        });
        if (stage > 1 && party.stream().anyMatch(id -> !dimension.qualified(id))) {
            tell(player, Component.translatable("message.arsenalgraft.conquest.need_qualifier"));
            return;
        }
        ConquestBattle battle = new ConquestBattle(core, player.serverLevel(), stage, party);
        for (UUID id : party) {
            ServerPlayer member = player.server.getPlayerList().getPlayer(id);
            if (member == null) continue;
            outputCheck(member, ConquestCombat.budget(stage), battle.difficulty());
            List<ConquestStageReadiness.CheckItem> checks =
                    ConquestStageReadiness.evaluateForStage(member, stage, data, dimension, core);
            List<ConquestStageReadiness.CheckItem> missing = checks.stream()
                    .filter(item -> !item.met()).toList();
            if (!missing.isEmpty()) {
                var first = missing.getFirst();
                tell(member, Component.translatable(
                        "message.arsenalgraft.conquest.readiness_advisory",
                        stage, checks.size() - missing.size(), checks.size(),
                        Component.translatable(first.labelKey()))
                        .withStyle(net.minecraft.ChatFormatting.GOLD));
            }
        }
        BATTLES.put(core.id(), battle);
        for (UUID id : party) {
            ServerPlayer member = player.server.getPlayerList().getPlayer(id);
            if (member != null) {
                com.arsenalgraft.progression.ArsenalProgression.recordMegastructureActivation(member);
                if (OpeningDefense.enabled(core.dimension(), stage)) {
                    tell(member, Component.translatable("opening.arsenalgraft.intro", stage).withStyle(net.minecraft.ChatFormatting.AQUA));
                }
                com.arsenalgraft.network.BodySignalEventPacket.send(member,
                        com.arsenalgraft.network.BodySignalEventPacket.EventKind.CORE_EXPAND, stage);
                sync(member);
            }
        }
    }

    public static void abort(ServerPlayer player) {
        ConquestBattle battle = battle(player.getUUID());
        if (battle != null && battle.core().owner().equals(player.getUUID())) battle.finish(false, LocalText.encode("message.arsenalgraft.conquest.result_aborted"));
        sync(player);
    }

    public static void cancelTravel(UUID playerId) {
        Travel removed = TRAVEL.remove(playerId);
        if (removed != null) removed.release();
    }

    public static void travel(ServerPlayer player, int destination) {
        CoreRecord core = core(player);
        if (core == null || !core.ready() || destination < 0 || destination > 4 || TRAVEL.containsKey(player.getUUID())) return;
        boolean nearNode = battle(player.getUUID()) != null
                && core.layout().challengeBounds().contains(player.position());
        for (int node = 0; node <= 4 && !nearNode; node++) {
            if (core.layout().arrival(node).distanceToSqr(player.position()) <= 36) nearNode = true;
        }
        if (!nearNode) { tell(player, Component.translatable("message.arsenalgraft.conquest.travel_far")); return; }
        BlockPos pos = core.layout().node(destination);
        player.serverLevel().getChunkSource().addRegionTicket(TRAVEL_TICKET, new ChunkPos(pos), 1, player.getUUID());
        TRAVEL.put(player.getUUID(), new Travel(core, player.serverLevel(), destination,
                ConquestSavedData.get(player.server).clock() + ConquestCombat.TRAVEL_TICKS, player.getUUID()));
        tell(player, Component.translatable("message.arsenalgraft.conquest.travel_start"));
    }

    private static void tickTravel(MinecraftServer server, long now) {
        var iterator = TRAVEL.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Travel travel = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.serverLevel() != travel.level
                    || !travel.core.ready()
                    || !travel.core.layout().challengeBounds().contains(player.position())) {
                travel.release();
                iterator.remove();
                continue;
            }
            if (now < travel.arrival) continue;
            BlockPos pos = travel.core.layout().node(travel.node);
            if (!travel.level.hasChunkAt(pos)) continue;
            if (travel.level.getBlockState(pos).isAir() && travel.level.getBlockState(pos.above()).isAir()) {
                Vec3 at = travel.core.layout().arrival(travel.node);
                player.teleportTo(travel.level, at.x, at.y, at.z, player.getYRot(), player.getXRot());
            } else tell(player, Component.translatable("message.arsenalgraft.conquest.travel_blocked"));
            travel.release();
            iterator.remove();
        }
    }

    public static void sync(ServerPlayer player) {
        if (player == null) return;
        ConquestSavedData data = ConquestSavedData.get(player.server);
        data.settleAll();
        CompoundTag snapshot = new CompoundTag();
        snapshot.putLong("Clock", data.clock());
        snapshot.put(com.arsenalgraft.progression.OpeningJourney.KEY, data.openingOffers(player.getUUID()).save());
        snapshot.putInt("CleanupChunks", WorldLossRuntime.queuedChunks());
        snapshot.putString("World", player.server.getWorldData().getLevelName());
        snapshot.putString("Dimension", player.level().dimension().location().toString());
        if (data.hasFieldOutpost()) {
            snapshot.putLong("FieldOutpostPos", data.fieldOutpostPos().asLong());
            snapshot.putBoolean("FieldOutpostDiscovered", data.fieldOutpostDiscovered(player.getUUID()));
            snapshot.putBoolean("FieldOutpostTableRepaired", data.isFieldOutpostTableRepaired());
        }
        DimensionConquest current = data.dimension(player.level().dimension().location());
        snapshot.putString("DimensionSource", current.source().toString());
        int nextStage = current.qualified(player.getUUID()) ? Math.min(6, current.stage() + 1) : 1;
        snapshot.putInt("NextStage", nextStage);
        double difficulty = current.profile() == null ? 1 : current.profile().difficulty();
        OutputCheck output = outputCheck(player, ConquestCombat.budget(nextStage), difficulty);
        snapshot.putInt("OutputFloor", output.floor());
        snapshot.putInt("OutputValue", output.value());
        snapshot.putBoolean("OutputMeasured", output.measured());
        CoreRecord core = core(player);
        snapshot.put("Readiness", ConquestStageReadiness.toTag(
                ConquestStageReadiness.evaluate(player, data, current, core)));
        SourceSent sent = new SourceSent(player.connection, current.profile(), current.dimension());
        if (!sent.equals(SOURCES_SENT.put(player.getUUID(), sent))) {
            ListTag sources = new ListTag();
            current.sources().forEach(source -> sources.add(source.save()));
            snapshot.put("Sources", sources);
        }
        CompoundTag stock = new CompoundTag();
        data.account(player.getUUID()).balances().forEach((id, balance) -> stock.putLong(id.toString(), balance.whole()));
        snapshot.put("Stock", stock);
        ListTag modes = new ListTag();
        data.livingModes(player.getUUID()).forEach(mode -> modes.add(net.minecraft.nbt.StringTag.valueOf(mode)));
        snapshot.put("LivingModes", modes);
        CompoundTag offers = new CompoundTag();
        var modifications = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        java.util.stream.Stream.concat(modifications.getAllModifications().stream(), modifications.getStoredModifications().stream())
                .forEach(mod -> {
                    var template = mod.getTemplate();
                    if (template == null) return;
                    int next = mod.getLevel() + 1;
                    CompoundTag offer = new CompoundTag();
                    offer.putInt("Level", next);
                    offer.putBoolean("Available", next <= template.getLevelable().maxLevel());
                    offer.putString("Chip", "arsenalgraft:" + com.arsenalgraft.api.GraftTier.requiredFor(template, next).itemName());
                    offer.putLong("Chips", template.getLevelable().upgradeChipCost(template.getChipCost(), next));
                    CompoundTag costs = new CompoundTag();
                    template.getLevelable().requirementsFor(next).forEach(cost -> costs.putLong(cost.itemId().toString(), cost.count()));
                    offer.put("Costs", costs);
                    offers.put(mod.getId(), offer);
                });
        snapshot.put("UpgradeOffers", offers);
        snapshot.put("Sacrifices", ConquestSacrifices.snapshot(player));
        ListTag dimensions = new ListTag();
        var activeDimensions = player.server.levelKeys().stream().map(ResourceKey::location).collect(Collectors.toSet());
        data.dimensions().stream().filter(dimension -> activeDimensions.contains(dimension.dimension()))
                .forEach(dimension -> dimensions.add(dimension.snapshot()));
        snapshot.put("Dimensions", dimensions);
        if (core != null) snapshot.put("Core", core.save(false));
        BlockPos activeSeed = seed(player);
        if (activeSeed != null) snapshot.putLong("SelectedSeed", activeSeed.asLong());
        ListTag nearby = new ListTag();
        data.cores().stream().filter(other -> other.dimension().equals(player.level().dimension().location())
                && (other.placedCount() > 0 || CoreBuilder.working(other.status()))
                && (other.layout().center().distSqr(player.blockPosition()) < 512 * 512
                    || other.requested().center().distSqr(player.blockPosition()) < 512 * 512))
                .limit(12).forEach(other -> nearby.add(other.save(false)));
        snapshot.put("NearbyCores", nearby);
        ConquestBattle battle = battle(player.getUUID());
        if (battle == null && core != null) battle = BATTLES.get(core.id());
        if (battle != null) snapshot.put("Battle", battle.snapshot());
        ListTag teammates = new ListTag();
        PARTIES.getOrDefault(player.getUUID(), new LinkedHashSet<>(List.of(player.getUUID()))).forEach(id -> {
            ServerPlayer member = player.server.getPlayerList().getPlayer(id);
            CompoundTag row = new CompoundTag();
            row.putUUID("Id", id);
            row.putString("Name", member == null ? id.toString() : member.getName().getString());
            teammates.add(row);
        });
        snapshot.put("Party", teammates);
        ListTag players = new ListTag();
        player.server.getPlayerList().getPlayers().forEach(member -> {
            CompoundTag row = new CompoundTag(); row.putUUID("Id", member.getUUID());
            row.putString("Name", member.getName().getString()); players.add(row);
        });
        snapshot.put("Players", players);
        ListTag contentions = new ListTag();
        for (ConquestSavedData.Contention contention : data.contentions(player.getUUID())) {
            CompoundTag row = new CompoundTag();
            UUID other = contention.a().equals(player.getUUID()) ? contention.b() : contention.a();
            ServerPlayer opponent = player.server.getPlayerList().getPlayer(other);
            row.putString("Dimension", contention.dimension().toString());
            row.putUUID("Opponent", other);
            row.putString("OpponentName", opponent == null ? other.toString().substring(0, 8) : opponent.getName().getString());
            row.putLong("Until", contention.until());
            row.putBoolean("Settled", contention.settled().contains(player.getUUID()));
            row.putBoolean("Resolved", !contention.settled().isEmpty());
            row.putBoolean("Issued", contention.a().equals(player.getUUID()));
            contentions.add(row);
        }
        snapshot.put("Contentions", contentions);
        snapshot.putBoolean("PvP", player.server.isPvpAllowed());
        PacketDistributor.sendToPlayer(player, new SyncConquestPacket(snapshot));
    }

    public static void tell(ServerPlayer player, String message) { player.sendSystemMessage(Component.literal(message)); }

    /** 语言键提示：文案进 zh_cn.json + en_us.json，客户端按自己的语言渲染。 */
    public static void tell(ServerPlayer player, Component message) { player.sendSystemMessage(message); }

    private record Travel(CoreRecord core, ServerLevel level, int node, long arrival, UUID player) {
        void release() { level.getChunkSource().removeRegionTicket(TRAVEL_TICKET, new ChunkPos(core.layout().node(node)), 1, player); }
    }
}
