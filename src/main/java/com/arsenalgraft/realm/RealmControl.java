package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.RealmStatePacket;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestDimensions;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import com.arsenalgraft.rift.conquest.WorldReserve;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 正式造界操作与按需分页同步；所有价格、权限和世界身份由服务器决定。 */
public final class RealmControl {
    private static final UUID NONE = new UUID(0, 0);
    private final MinecraftServer server;
    /** 休眠世界的缩略图两次下发之间至少隔这么久（刻）。 */
    private static final int PREVIEW_INTERVAL = 100;
    private final Map<UUID, Query> viewers = new HashMap<>();
    private final Map<UUID, Integer> lastActions = new HashMap<>();
    private final Map<UUID, Integer> previews = new HashMap<>();

    private record Query(String view, int page, int size, UUID selected, int until) {
        Query select(UUID world) { return new Query(view, page, size, world, until); }
    }

    RealmControl(MinecraftServer server) { this.server = server; }

    public static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("realm.arsenalgraft." + key, args), false);
    }

    public void handle(ServerPlayer player, ConquestActionPacket packet) {
        int now = server.getTickCount();
        if (packet.action() == ConquestActionPacket.Action.REALM_SYNC) {
            String view = switch (packet.key()) { case "sources", "access", "shaping", "condense" -> packet.key(); default -> "worlds"; };
            viewers.put(player.getUUID(), new Query(view, Math.max(0, packet.value()),
                    (int) Math.max(1, Math.min(6, packet.amount())), packet.target(), now + 100));
            send(player); return;
        }
        if (now - lastActions.getOrDefault(player.getUUID(), -20) < 4) return;
        lastActions.put(player.getUUID(), now);
        viewers.putIfAbsent(player.getUUID(), new Query("worlds", 0, 4, NONE, now + 100));
        var runtime = RealmRuntime.get(server);
        var worlds = RealmSavedData.get(server);
        RealmRecord selected = worlds.get(packet.target());
        if (selected != null && !selected.mayVisit(player.getUUID())) selected = null;
        try {
            boolean success = switch (packet.action()) {
                case REALM_HOME, REALM_MANIFEST -> {
                    var source = packet.action() == ConquestActionPacket.Action.REALM_HOME ? Level.OVERWORLD.location()
                            : ResourceLocation.tryParse(packet.key());
                    var kind = packet.action() == ConquestActionPacket.Action.REALM_HOME ? RealmRecord.Kind.HOME : RealmRecord.Kind.MANIFESTATION;
                    RealmRecord created = source == null ? null : runtime.fabrication().create(player, kind, source, packet.order());
                    if (created != null) viewers.computeIfPresent(player.getUUID(), (id, query) -> query.select(created.id()));
                    yield created != null;
                }
                case REALM_RESEARCH -> {
                    var source = ResourceLocation.tryParse(packet.key());
                    yield source != null && runtime.fabrication().research(player, source);
                }
                case REALM_OPEN -> !runtime.returns().pending(player.getUUID()) && runtime.gates().open(player, selected);
                case REALM_RETURN -> !runtime.returns().pending(player.getUUID()) && runtime.gates().returnGate(player);
                case REALM_CLOSE -> { runtime.gates().close(player.getUUID()); yield true; }
                case REALM_ESCAPE -> runtime.returns().start(player, false);
                case REALM_WORK_QUOTE -> runtime.shaping().quote(player, packet.target(), packet.key());
                case REALM_WORK_CONFIRM -> runtime.shaping().confirm(player, packet.target(), packet.key(), packet.order());
                case REALM_GUEST, REALM_BUILDER, REALM_REVOKE -> access(player, selected, packet);
                case REALM_CONDENSE_TARGET -> RealmCondensation.propose(player, selected, packet.key(), packet.order());
                case REALM_CONDENSE_APPROVE -> { RealmCondensation.approve(player, selected, packet.value() == 1); yield true; }
                case REALM_CONDENSE_ARM -> { RealmCondensation.arm(player, selected, packet.value() == 1); yield true; }
                case REALM_CONDENSE_COMMIT -> condense(player, selected);
                case REALM_CHANNEL_BIND -> bindChannel(player, selected);
                case REALM_EXTRACT -> extract(player, selected, packet);
                default -> false;
            };
            if (!success) RealmFeedback.send(player, "realm.arsenalgraft.action_failed");
        } catch (RuntimeException failure) {
            ArsenalGraft.LOGGER.error("[realm] 世界改造操作未完成 {} {}", player.getUUID(), packet.action(), failure);
            player.displayClientMessage(Component.translatable("realm.arsenalgraft.save_retry"), false);
        }
        ConquestRuntime.sync(player); send(player);
    }

    private boolean access(ServerPlayer player, RealmRecord world, ConquestActionPacket packet) {
        if (world == null || !world.owner().equals(player.getUUID())) return false;
        UUID member;
        var online = server.getPlayerList().getPlayerByName(packet.key());
        if (online != null) member = online.getUUID();
        else {
            try { member = UUID.fromString(packet.key()); }
            catch (IllegalArgumentException ignored) { return false; }
            if (packet.action() != ConquestActionPacket.Action.REALM_REVOKE
                    && !world.members().contains(member) && !world.guests().contains(member)) return false;
        }
        Boolean builder = packet.action() == ConquestActionPacket.Action.REALM_REVOKE ? null
                : packet.action() == ConquestActionPacket.Action.REALM_BUILDER;
        boolean changed = RealmSavedData.get(server).changeAccess(server, player.getUUID(), world, member, builder);
        if (changed) {
            ServerPlayer target = server.getPlayerList().getPlayer(member);
            if (target != null) {
                HomeCreatorRuntime.refreshHomeHover(target);
                com.arsenalgraft.network.WillWorldPacket.syncTo(target);
            }
        }
        return changed;
    }

    private boolean condense(ServerPlayer player, RealmRecord record) {
        RealmCondensation.Outcome outcome = RealmCondensation.commit(player, record);
        if (outcome.ok()) RealmControl.message(player, "condense.done", outcome.detail());
        else RealmControl.message(player, "condense." + outcome.key(), outcome.detail());
        return outcome.ok();
    }

    /** 切换抽取通道：先结清旧世界尚未结算的时间分段，再改绑到这个世界。 */
    private boolean bindChannel(ServerPlayer player, RealmRecord record) {
        if (record == null) { message(player, "channel.no_world"); return true; }
        ConquestSavedData data = ConquestSavedData.get(server);
        boolean bound = data.bindChannel(player.getUUID(), record.dimension());
        if (bound) message(player, "channel.bound", worldName(record),
                data.channelState(player.getUUID()).quotaRemaining());
        else message(player, "channel.refused");
        return true;
    }

    /** 一次主动抽取：上限、窗口额度与世界身份都由账本判定，被拒时给出可读理由。 */
    private boolean extract(ServerPlayer player, RealmRecord record, ConquestActionPacket packet) {
        ResourceLocation resource = ResourceLocation.tryParse(packet.key());
        ConquestSavedData data = ConquestSavedData.get(server);
        if (record == null || resource == null) { message(player, "extract.unbound", ""); return true; }
        long granted = data.pull(record.dimension(), player.getUUID(), resource, packet.amount());
        ConquestSavedData.Channel state = data.channelState(player.getUUID());
        if (granted > 0L) message(player, "extract.done", granted, material(resource), state.quotaRemaining());
        else message(player, "extract." + refusal(state.refusal()), state.detail());
        return true;
    }

    private static String refusal(String reason) {
        return switch (reason) {
            case "over_limit", "quota", "unbound", "condensed", "unknown", "empty", "site", "share" -> reason;
            default -> "failed";
        };
    }

    private static Component worldName(RealmRecord record) {
        return Component.translatable(record.conquestProfile().getString("Name"));
    }

    private static Component material(ResourceLocation resource) {
        var item = BuiltInRegistries.ITEM.get(resource);
        return item == net.minecraft.world.item.Items.AIR
                ? Component.literal(resource.toString()) : Component.translatable(item.getDescriptionId());
    }

    public void clear(UUID player) {
        viewers.remove(player);
        lastActions.remove(player);
        previews.remove(player);
        RealmRuntime.get(server).shaping().clear(player);
    }
    void tick() {
        if (server.getTickCount() % 20 != 0) return;
        viewers.entrySet().removeIf(entry -> entry.getValue().until() < server.getTickCount()
                || server.getPlayerList().getPlayer(entry.getKey()) == null);
        lastActions.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        previews.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        List.copyOf(viewers.keySet()).forEach(id -> send(server.getPlayerList().getPlayer(id)));
    }

    private void send(ServerPlayer player) {
        if (player == null) return;
        Query query = viewers.get(player.getUUID());
        if (query == null) return;
        PacketDistributor.sendToPlayer(player, new RealmStatePacket(snapshot(player, query)));
        RealmRecord selected = RealmSavedData.get(server).get(query.selected());
        if (selected != null && selected.mayVisit(player.getUUID())) preview(player, selected.dimension());
    }

    /**
     * 列表里点到的是休眠世界时，直读存档里最后一份沙盘快照发给客户端当缩略图。
     * 这条路径不取 {@code ServerLevel}、不准备世界、不发票据，因此看这一眼不会把界域唤醒。
     */
    private void preview(ServerPlayer player, ResourceLocation dimension) {
        if (RealmRuntime.get(server).active(dimension)) return;
        int now = server.getTickCount();
        Integer last = previews.get(player.getUUID());
        if (last != null && now - last < PREVIEW_INTERVAL) return;
        if (RealmSandboxView.sendStored(server, player, dimension) > 0) previews.put(player.getUUID(), now);
    }

    private CompoundTag snapshot(ServerPlayer player, Query query) {
        var data = ConquestSavedData.get(server);
        var worlds = RealmSavedData.get(server);
        var runtime = RealmRuntime.get(server);
        var current = worlds.get(player.level().dimension().location());
        boolean unlocked = RealmFabrication.unlocked(data, player.getUUID());
        boolean home = current != null && current.kind() == RealmRecord.Kind.HOME && current.mayBuild(player.getUUID());
        CompoundTag state = new CompoundTag();
        state.putString("Dimension", player.level().dimension().location().toString()); state.putString("View", query.view());
        state.putBoolean("Unlocked", unlocked); state.putBoolean("InHome", home);
        UUID ownHome = data.realmCreations().home(player.getUUID());
        if (ownHome != null) state.putUUID("Home", ownHome);
        state.putBoolean("CanCreateHome", ownHome == null && unlocked && data.account(player.getUUID()).canPay(RealmFabrication.HOME_COST));
        state.put("HomeCost", costs(player, RealmFabrication.HOME_COST));
        state.put("ResearchCost", costs(player, RealmFabrication.RESEARCH_COST));
        state.put("Gate", runtime.gates().snapshot(player.getUUID()));
        state.putBoolean("Returning", runtime.returns().pending(player.getUUID()));
        state.putBoolean("RecoveryPending", runtime.fabrication().recoveryPending());
        CompoundTag offline = new CompoundTag();
        offline.putLong("Ticks", data.offlineTicks());
        offline.putLong("Windows", data.offlineWindows());
        offline.putBoolean("Open", data.offlineOpen());
        state.put("Offline", offline);
        if (current != null) state.put("Current", world(player, current));
        if (query.view().equals("shaping")) state.put("Shaping", runtime.shaping().snapshot(player, query.page(), query.size()));
        RealmRecord selected = worlds.get(query.selected());
        if (selected != null && selected.mayVisit(player.getUUID())) {
            CompoundTag row = world(player, selected);
            row.put("Extract", extractState(player, selected));
            state.put("Selected", row);
        }
        if (query.view().equals("condense") && selected != null && selected.mayVisit(player.getUUID()))
            state.put("Condense", RealmCondensation.snapshot(player, selected));
        ListTag entries = new ListTag();
        int total;
        if (query.view().equals("shaping")) {
            total = 0;
        } else if (query.view().equals("sources")) {
            var profiles = ConquestDimensions.all().stream().filter(this::registered)
                    .sorted(java.util.Comparator.comparing(profile -> profile.source().toString())).toList();
            total = profiles.size();
            profiles.stream().skip((long) page(query, total) * query.size()).limit(query.size())
                    .forEach(profile -> entries.add(source(player, profile, home && unlocked)));
        } else if (query.view().equals("access")) {
            var ids = new java.util.LinkedHashSet<UUID>();
            if (selected != null && selected.owner().equals(player.getUUID())) {
                ids.addAll(selected.members()); ids.addAll(selected.guests()); ids.remove(selected.owner());
            }
            total = ids.size();
            RealmRecord allowed = selected;
            ids.stream().skip((long) page(query, total) * query.size()).limit(query.size()).forEach(id -> {
                CompoundTag row = new CompoundTag(); row.putUUID("Id", id); row.putString("Name", name(id));
                row.putBoolean("Builder", allowed.mayBuild(id)); entries.add(row);
            });
        } else {
            total = worlds.accessibleCount(player.getUUID());
            worlds.page(player.getUUID(), page(query, total) * query.size(), query.size()).forEach(record -> entries.add(world(player, record)));
        }
        state.putInt("Page", page(query, total)); state.putInt("Pages", Math.max(1, (total + query.size() - 1) / query.size()));
        state.putInt("Total", total); state.put("Entries", entries);
        return state;
    }

    private static int page(Query query, int total) { return Math.min(query.page(), Math.max(0, (total - 1) / query.size())); }
    private boolean registered(ConquestDimensions.Profile profile) {
        return server.registryAccess().registryOrThrow(Registries.LEVEL_STEM)
                .containsKey(ResourceKey.create(Registries.LEVEL_STEM, profile.source()));
    }
    private CompoundTag source(ServerPlayer player, ConquestDimensions.Profile profile, boolean home) {
        var data = ConquestSavedData.get(server);
        boolean learned = data.realmCreations().imprints(player.getUUID()).contains(profile.source());
        CompoundTag row = new CompoundTag(); row.putString("Source", profile.source().toString()); row.putString("Name", profile.nameKey());
        row.putBoolean("Learned", learned); row.putBoolean("Manifestation", profile.manifestation());
        row.putBoolean("Discovered", data.realmCreations().discovered().contains(profile.source()));
        row.putBoolean("CanResearch", !learned && row.getBoolean("Discovered") && data.account(player.getUUID()).canPay(RealmFabrication.RESEARCH_COST));
        row.putBoolean("CanCreate", home && learned && profile.manifestation() && data.account(player.getUUID()).canPay(profile.seedCost()));
        row.put("Costs", costs(player, profile.seedCost()));
        CompoundTag reserve = sourceReserve(player, profile.source());
        if (reserve != null) row.put("Reserve", reserve);
        return row;
    }

    /** 来源行上的储量：玩家自己在这个来源下的一座世界（优先抽取通道绑定的那一座）。 */
    private CompoundTag sourceReserve(ServerPlayer player, ResourceLocation source) {
        ConquestSavedData data = ConquestSavedData.get(server);
        ResourceLocation channel = data.channel(player.getUUID());
        ResourceLocation found = null;
        for (RealmRecord record : RealmSavedData.get(server).worlds()) {
            if (!record.source().equals(source) || !record.owner().equals(player.getUUID())) continue;
            if (record.dimension().equals(channel)) { found = record.dimension(); break; }
            if (found == null) found = record.dimension();
        }
        DimensionConquest dimension = found == null ? null : data.known(found);
        return dimension == null ? null : reserve(dimension);
    }

    /** 世界行上的储量读数：剩余／已交付／永久失效（各原料池合计，明细见抽取界面）。 */
    private CompoundTag reserve(DimensionConquest dimension) {
        CompoundTag tag = new CompoundTag();
        long remaining = 0L, delivered = 0L, voided = 0L;
        ListTag pools = new ListTag();
        for (Map.Entry<String, WorldReserve.Pool> entry : dimension.reserve().pools().entrySet()) {
            WorldReserve.Pool pool = entry.getValue();
            remaining = Math.addExact(remaining, pool.remaining());
            delivered = Math.addExact(delivered, pool.delivered());
            voided = Math.addExact(voided, pool.voided());
            CompoundTag poolTag = new CompoundTag();
            poolTag.putString("Pool", entry.getKey());
            poolTag.putLong("Initial", pool.initial());
            poolTag.putLong("Remaining", pool.remaining());
            poolTag.putLong("Delivered", pool.delivered());
            poolTag.putLong("Voided", pool.voided());
            pools.add(poolTag);
        }
        tag.putBoolean("Registered", !pools.isEmpty());
        tag.putLong("Remaining", remaining);
        tag.putLong("Delivered", delivered);
        tag.putLong("Voided", voided);
        tag.put("Pools", pools);
        return tag;
    }

    /** 选中世界的抽取通道读数：显式上限、本窗额度、最近交付与拒绝理由。 */
    private CompoundTag extractState(ServerPlayer player, RealmRecord record) {
        ConquestSavedData data = ConquestSavedData.get(server);
        DimensionConquest dimension = data.known(record.dimension());
        ConquestSavedData.Channel state = data.channelState(player.getUUID());
        CompoundTag tag = new CompoundTag();
        tag.putLong("Limit", ConquestSavedData.EXTRACT_LIMIT);
        tag.putLong("Quota", ConquestSavedData.EXTRACT_WINDOW_QUOTA);
        tag.putLong("Window", ConquestSavedData.EXTRACT_WINDOW_TICKS);
        tag.putLong("Used", state.used());
        tag.putLong("Left", state.quotaRemaining());
        tag.putLong("Last", state.delivered());
        tag.putString("Refusal", state.refusal());
        tag.putString("Detail", state.detail());
        tag.putBoolean("Bound", record.dimension().equals(state.world()));
        tag.putBoolean("Own", dimension != null && dimension.heldUnits(player.getUUID()) > 0);
        tag.putBoolean("Condensed", dimension != null && dimension.condensed());
        ListTag resources = new ListTag();
        if (dimension != null) {
            java.util.LinkedHashSet<ResourceLocation> seen = new java.util.LinkedHashSet<>();
            for (ConquestCatalog.Source source : dimension.sources()) {
                if (!seen.add(source.resource())) continue;
                WorldReserve.Pool pool = dimension.reserve().pools().get(source.category().name());
                CompoundTag row = new CompoundTag();
                row.putString("Resource", source.resource().toString());
                row.putString("Category", source.category().name());
                row.putLong("Remaining", pool == null ? 0L : pool.remaining());
                resources.add(row);
            }
        }
        tag.put("Resources", resources);
        return tag;
    }

    private CompoundTag world(ServerPlayer player, RealmRecord record) {
        CompoundTag row = new CompoundTag(); row.putUUID("Id", record.id()); row.putUUID("Owner", record.owner());
        row.putString("OwnerName", name(record.owner())); row.putString("Kind", record.kind().name());
        row.putString("Source", record.source().toString()); row.putString("Dimension", record.dimension().toString());
        var profile = record.conquestProfile();
        row.putString("Name", profile.getString("Name"));
        row.putBoolean("Active", RealmRuntime.get(server).active(record.dimension()));
        row.putBoolean("CanBuild", record.mayBuild(player.getUUID())); row.putBoolean("Own", record.owner().equals(player.getUUID()));
        row.putLong("PermissionVersion", record.permissionVersion());
        row.putInt("Stage", record.kind() == RealmRecord.Kind.HOME ? 0 : ConquestSavedData.get(server).dimension(record.dimension()).stage());
        row.putBoolean("Unit", ConquestSavedData.get(server).dimension(record.dimension()).units().containsValue(player.getUUID()));
        row.putBoolean("Condensed", ConquestSavedData.get(server).manifestations().condensed(record.dimension()));
        DimensionConquest dimension = ConquestSavedData.get(server).known(record.dimension());
        if (dimension != null) row.put("Reserve", reserve(dimension));
        return row;
    }
    private String name(UUID id) {
        var player = server.getPlayerList().getPlayer(id);
        return player == null ? server.getProfileCache().get(id).map(com.mojang.authlib.GameProfile::getName).orElse(id.toString().substring(0, 8))
                : player.getGameProfile().getName();
    }
    private ListTag costs(ServerPlayer player, Map<ResourceLocation, Long> costs) {
        ListTag list = new ListTag(); var account = ConquestSavedData.get(server).account(player.getUUID());
        costs.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            CompoundTag row = new CompoundTag(); row.putString("Item", entry.getKey().toString());
            row.putLong("Count", entry.getValue()); row.putLong("Available", account.count(entry.getKey())); list.add(row);
        }); return list;
    }
}
