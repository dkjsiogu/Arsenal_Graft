package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.ModificationDataSync;
import com.arsenalgraft.rift.conquest.ConquestHostRecovery;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import com.arsenalgraft.rift.conquest.ManifestationLedger;
import com.arsenalgraft.rift.conquest.WorldPart;
import com.arsenalgraft.rift.conquest.WorldPartBenefits;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 凝结仪式：把一座幻化世界收束成唯一成果，并把收益绑定到玩家的具体改造实例。
 *
 * <p>玩家链路：发起（选世界部分与受益实例）→ 全体产权人逐个明确同意 → 二次确认（先布置、再提交）。
 * 提交按序执行：要求界域内无人、关闭门户、返还托管在宿主中的真实改造实例并逐件核对、
 * 结清进行中订单、登记唯一成果、消费成果生成不可变凭据、把收益绑定到实例、休眠世界。</p>
 *
 * <p>凝结不可逆：成果与凭据以世界 id 作为订单号，重复提交返回同一份成果与同一张凭据；
 * 实例绑定只补不覆盖。世界部分、产权与凭据口径沿用既有账本，不在此重算。</p>
 */
public final class RealmCondensation {
    /** 二次确认：第一次点击布置，至少一秒后第二次点击才提交。 */
    public static final int HOLD_TICKS = 20;
    /** 凝结前世界必须达到的阶段（设计基线：九项献祭按 S6）。 */
    public static final int REQUIRED_STAGE = 6;
    /** 一名玩家最多承载的世界部分数量（沿用献祭现行规则）。 */
    private static final int MAX_PARTS_PER_PLAYER = 3;
    private static final double HOST_SCAN = 3.0E7D;
    private static final Map<UUID, Ritual> RITUALS = new LinkedHashMap<>();
    private static final Map<UUID, String> RETURNS = new LinkedHashMap<>();

    private RealmCondensation() {}

    /** 一条前置检查；{@code key} 对应 {@code realm.arsenalgraft.condense.<key>} 文案。 */
    public record Check(String key, boolean ok, String detail) {}

    /** 提交结果：失败给出可读理由与细节，成功给出成果、订单与凭据。 */
    public record Outcome(boolean ok, String key, String detail, UUID result, UUID order, UUID receipt) {}

    private static final class Ritual {
        final UUID world;
        final ResourceLocation dimension;
        UUID author;
        String part = "";
        UUID instance;
        boolean armed;
        long armedAt = -1;
        final Set<UUID> approved = new LinkedHashSet<>();

        Ritual(UUID world, ResourceLocation dimension, UUID author) {
            this.world = world;
            this.dimension = dimension;
            this.author = author;
        }

        boolean arranged(String part, UUID instance, UUID proposer) {
            return author.equals(proposer) && this.part.equals(part) && Objects.equals(this.instance, instance);
        }
    }

    public static void stop() { RITUALS.clear(); RETURNS.clear(); }

    /** 最近一次凝结的返还回执（宿主数与实例数、宿主 UUID）；界面与实机断言共用同一份身份与数量。 */
    public static String lastReturn(RealmRecord record) {
        return record == null ? "" : RETURNS.getOrDefault(record.id(), "");
    }

    /** 发起或改选凝结仪式：目标世界部分、受益实例或发起者一变，原有同意与二次确认全部作废。 */
    public static boolean propose(ServerPlayer player, RealmRecord record, String partId, UUID instance) {
        if (record == null || !owners(player.getServer(), record).contains(player.getUUID())) return false;
        if (ConquestSavedData.get(player.getServer()).manifestations().condensed(record.dimension())) return false;
        String part = partId == null ? "" : partId;
        Ritual ritual = RITUALS.get(record.id());
        if (ritual == null) {
            ritual = new Ritual(record.id(), record.dimension(), player.getUUID());
            RITUALS.put(record.id(), ritual);
        } else if (!ritual.arranged(part, instance, player.getUUID())) {
            ritual.author = player.getUUID();
            ritual.approved.clear();
            ritual.armed = false;
            ritual.armedAt = -1;
        }
        ritual.part = part;
        ritual.instance = instance;
        ritual.approved.add(player.getUUID());
        return true;
    }

    /** 产权人对本次受益安排明确同意或撤回。 */
    public static void approve(ServerPlayer player, RealmRecord record, boolean agreed) {
        approveFor(player.getServer(), record, player.getUUID(), agreed);
    }

    /** 代替离线共有人完成一次明确同意：实机夹具与离线授权共用同一条同意通道。 */
    public static boolean approveFor(MinecraftServer server, RealmRecord record, UUID owner, boolean agreed) {
        Ritual ritual = record == null ? null : RITUALS.get(record.id());
        if (ritual == null || !owners(server, record).contains(owner)) return false;
        if (agreed) ritual.approved.add(owner);
        else ritual.approved.remove(owner);
        ritual.armed = false;
        ritual.armedAt = -1;
        return true;
    }

    /** 只有受益人（发起者）能布置或取消二次确认。 */
    public static void arm(ServerPlayer player, RealmRecord record, boolean begin) {
        if (record == null) return;
        Ritual ritual = RITUALS.get(record.id());
        if (ritual == null || !ritual.author.equals(player.getUUID())) return;
        ritual.armed = begin;
        ritual.armedAt = begin ? ConquestSavedData.get(player.getServer()).clock() : -1;
        if (begin) ritual.approved.add(player.getUUID());
    }

    /** 提交凝结：全部前置通过后才执行不可逆步骤；重复提交返回同一份成果与同一张凭据。 */
    public static Outcome commit(ServerPlayer player, RealmRecord record) {
        if (record == null) return new Outcome(false, "no_world", "", null, null, null);
        var data = ConquestSavedData.get(player.getServer());
        ManifestationLedger.Result existing = data.manifestations().resultFor(record.dimension());
        ManifestationLedger.Receipt issued = data.manifestations().receipt(record.id());
        if (existing != null && issued != null) {
            bind(player, issued.instance(), issued.part());
            return new Outcome(true, "already", "", existing.id(), issued.order(), issued.order());
        }
        Ritual ritual = RITUALS.get(record.id());
        if (ritual == null) return new Outcome(false, "no_ritual", "", null, null, null);
        if (!ritual.author.equals(player.getUUID())) return new Outcome(false, "author_only", "", null, null, null);
        if (!ritual.armed || data.clock() - ritual.armedAt < HOLD_TICKS)
            return new Outcome(false, "confirm_required", "", null, null, null);
        Check failed = checks(player, record).stream().filter(check -> !check.ok()).findFirst().orElse(null);
        if (failed != null) return new Outcome(false, failed.key(), failed.detail(), null, null, null);
        MinecraftServer server = player.getServer();
        var runtime = RealmRuntime.get(server);
        ServerLevel level = server.getLevel(record.key());
        if (level == null || !runtime.active(record.dimension())) {
            runtime.wake(record, true);
            return new Outcome(false, "waking", "", null, null, null);
        }
        loadHostArea(level);
        if (level != null && !level.players().isEmpty())
            return new Outcome(false, "players_inside", Integer.toString(level.players().size()), null, null, null);
        runtime.gates().closeDimension(record.dimension());
        if (runtime.gates().holds(record.dimension()) || runtime.returns().holds(record.dimension()))
            return new Outcome(false, "gate", "", null, null, null);
        int returned = 0;
        List<BodyHostEntity> carriers = hosts(level);
        StringBuilder report = new StringBuilder(carriers.size() + " 个宿主／");
        for (BodyHostEntity host : carriers) {
            int count = ConquestHostRecovery.returnAll(host);
            if (count < 0)
                return new Outcome(false, "hosts_unowned", host.getUUID().toString().substring(0, 8), null, null, null);
            returned += count;
            report.append(host.getUUID().toString(), 0, 8).append(' ');
        }
        String pending = pendingOrders(data, record);
        if (pending != null) return new Outcome(false, "orders", pending, null, null, null);
        Set<UUID> missing = missingConsents(server, record, ritual.approved);
        if (!missing.isEmpty()) return new Outcome(false, "consent", names(server, missing), null, null, null);
        ManifestationLedger.Result result = data.condenseRealm(record.dimension(), ritual.part, ritual.author);
        data.flush(server);
        ManifestationLedger.Receipt receipt = data.substituteSacrifice(record.id(), result.id(), ritual.part,
                ritual.author, ritual.instance, Set.copyOf(ritual.approved));
        if (receipt == null) return new Outcome(false, "consume_failed", "", result.id(), null, null);
        data.flush(server);
        bind(player, ritual.instance, ritual.part);
        try {
            runtime.sleep(record.dimension());
        } catch (RuntimeException failure) {
            ArsenalGraft.LOGGER.error("[realm] 凝结已记账，世界尚未卸载 {}", record.dimension(), failure);
        }
        RITUALS.remove(record.id());
        String receiptReport = report.append(returned).append(" 件实例").toString();
        RETURNS.put(record.id(), receiptReport);
        ConquestRuntime.sync(player);
        return new Outcome(true, "condensed", receiptReport, result.id(), receipt.order(), receipt.order());
    }

    /** 前置清单：界域已加载时会先把出生区拉回内存，逐件清点托管实例。 */
    public static List<Check> checks(ServerPlayer player, RealmRecord record) {
        List<Check> checks = new ArrayList<>();
        MinecraftServer server = player.getServer();
        var data = ConquestSavedData.get(server);
        var runtime = RealmRuntime.get(server);
        DimensionConquest realm = data.dimension(record.dimension());
        Ritual ritual = RITUALS.get(record.id());
        Set<UUID> owners = owners(server, record);
        checks.add(new Check("kind", record.kind() == RealmRecord.Kind.MANIFESTATION, record.kind().name()));
        checks.add(new Check("owner", owners.contains(player.getUUID()), owners.size() + " 位产权人"));
        checks.add(new Check("stage", realm.stage() >= REQUIRED_STAGE, "S" + realm.stage() + "／S" + REQUIRED_STAGE));
        WorldPart part = ritual == null ? null : WorldPart.ALL.get(ritual.part);
        boolean partOk = part != null && part.dimension().equals(record.source()) && !part.unavailable(realm.losses());
        checks.add(new Check("part", partOk, part == null ? "" : part.name()));
        String problem = part == null ? "尚未选择世界部分" : instanceProblem(player, part, ritual.instance);
        checks.add(new Check("instance", problem == null, problem == null ? "" : problem));
        ServerLevel level = runtime.active(record.dimension()) ? server.getLevel(record.key()) : null;
        if (level != null) loadHostArea(level);
        checks.add(new Check("players_inside", level == null || level.players().isEmpty(),
                level == null ? "" : Integer.toString(level.players().size())));
        checks.add(new Check("gate", true,
                runtime.gates().holds(record.dimension()) || runtime.returns().holds(record.dimension())
                        ? "提交时自动关闭" : ""));
        int hosted = 0;
        boolean owned = true;
        for (BodyHostEntity host : hosts(level))
            for (InstalledModification mod : host.modificationInventory().getAllModifications()) {
                hosted++;
                if (ownerOf(host, mod) == null) owned = false;
            }
        checks.add(new Check("hosts", level == null || owned, level == null ? "休眠待清点" : hosted + " 件"));
        String pending = pendingOrders(data, record);
        checks.add(new Check("orders", pending == null, pending == null ? "" : pending));
        Set<UUID> missing = ritual == null ? owners : missingConsents(server, record, ritual.approved);
        checks.add(new Check("consent", missing.isEmpty(), missing.isEmpty()
                ? owners.size() + "／" + owners.size() : names(server, missing)));
        return checks;
    }

    /** 界面快照：前置清单、产权人同意状态、可选世界部分、当前安排与已生成的成果凭据。 */
    public static CompoundTag snapshot(ServerPlayer player, RealmRecord record) {
        var data = ConquestSavedData.get(player.getServer());
        DimensionConquest realm = data.dimension(record.dimension());
        CompoundTag tag = new CompoundTag();
        tag.putUUID("World", record.id());
        tag.putBoolean("Condensed", data.manifestations().condensed(record.dimension()));
        Ritual ritual = RITUALS.get(record.id());
        if (ritual != null) {
            tag.putString("Part", ritual.part);
            if (ritual.instance != null) tag.putUUID("Instance", ritual.instance);
            tag.putBoolean("Armed", ritual.armed);
            tag.putBoolean("Author", ritual.author.equals(player.getUUID()));
        }
        ListTag checks = new ListTag();
        for (Check check : checks(player, record)) {
            CompoundTag row = new CompoundTag();
            row.putString("Key", check.key());
            row.putBoolean("Ok", check.ok());
            row.putString("Detail", check.detail());
            checks.add(row);
        }
        tag.put("Checks", checks);
        ListTag parts = new ListTag();
        WorldPart.ALL.values().stream().filter(part -> part.dimension().equals(record.source())).forEach(part -> {
            CompoundTag row = new CompoundTag();
            row.putString("Id", part.id());
            row.putString("Name", part.name());
            row.putBoolean("Ok", !part.unavailable(realm.losses()));
            parts.add(row);
        });
        tag.put("Parts", parts);
        ListTag owners = new ListTag();
        for (UUID id : owners(player.getServer(), record)) {
            CompoundTag row = new CompoundTag();
            row.putUUID("Id", id);
            row.putString("Name", name(player.getServer(), id));
            row.putBoolean("Approved", ritual != null && ritual.approved.contains(id));
            owners.add(row);
        }
        tag.put("Owners", owners);
        ManifestationLedger.Result result = data.manifestations().resultFor(record.dimension());
        if (result != null) tag.putUUID("Result", result.id());
        ManifestationLedger.Receipt receipt = data.manifestations().receipt(record.id());
        if (receipt != null) {
            tag.putUUID("Order", receipt.order());
            tag.putUUID("Bound", receipt.instance());
            tag.putString("BoundPart", receipt.part());
        }
        return tag;
    }

    private static String instanceProblem(ServerPlayer player, WorldPart part, UUID instance) {
        if (instance == null) return "尚未选择受益实例";
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification mod = own.getOwnedModification(instance);
        if (mod == null) return "受益实例不在你的名下";
        if (!mod.getTemplateId().equals(part.template())) return "实例与目标世界部分不匹配";
        if (mod.getLevel() < part.minimumLevel()) return "实例等级需要 Lv" + part.minimumLevel();
        if (!mod.worldPart().isEmpty()) return "该实例已经承载世界部分";
        long bound = Stream.concat(own.getAllModifications().stream(), own.getStoredModifications().stream())
                .filter(carrier -> !carrier.worldPart().isEmpty()).count();
        if (bound >= MAX_PARTS_PER_PLAYER) return "每人最多承载 " + MAX_PARTS_PER_PLAYER + " 份世界部分";
        if (part.id().equals("end_stone") && (!mod.isActive() || own.getModification(mod.getSlotId()) == null))
            return "末地石献祭必须保持奥术战体穿戴并启用";
        return null;
    }

    private static void bind(ServerPlayer player, UUID instance, String part) {
        if (instance == null || part == null || part.isBlank()) return;
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification mod = own.getOwnedModification(instance);
        if (mod == null) return;
        if (mod.worldPart().isEmpty()) mod.bindWorldPart(part);
        else if (!mod.worldPart().equals(part)) return;
        WorldPartBenefits.refresh(player);
        ModificationDataSync.sync(player, "凝结收益");
    }

    /**
     * 清点前先把界域出生区 5×5 区块拉回内存：休眠或区块卸载后，宿主实体不在内存里就清点不到。
     * 实体要等区块加载后的下一个 tick 才进入世界，所以休眠界域由提交先唤醒、下一次提交再清点。
     */
    private static void loadHostArea(ServerLevel level) {
        if (level == null) return;
        BlockPos center = level.getSharedSpawnPos();
        int chunkX = center.getX() >> 4, chunkZ = center.getZ() >> 4;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk(chunkX + dx, chunkZ + dz);
    }

    private static List<BodyHostEntity> hosts(ServerLevel level) {
        if (level == null) return List.of();
        return level.getEntitiesOfClass(BodyHostEntity.class, new AABB(-HOST_SCAN, level.getMinBuildHeight(), -HOST_SCAN,
                HOST_SCAN, level.getMaxBuildHeight(), HOST_SCAN));
    }

    /** 只读清点：该界域世界里仍托管在宿主上的实例件数；界域未加载时返回 -1。 */
    public static int hostedIn(MinecraftServer server, RealmRecord record) {
        ServerLevel level = server.getLevel(record.key());
        if (level == null) return -1;
        loadHostArea(level);
        int hosted = 0;
        for (BodyHostEntity host : hosts(level)) hosted += host.modificationInventory().getAllModifications().size();
        return hosted;
    }

    private static UUID ownerOf(BodyHostEntity host, InstalledModification mod) {
        return mod.manufacturedBy() == null ? host.controller() : mod.manufacturedBy();
    }

    private static String pendingOrders(ConquestSavedData data, RealmRecord record) {
        var work = data.realmWorks().pending(record.id());
        if (work != null) return "世界改造订单 " + work.id().toString().substring(0, 8);
        return data.realmCreations().pending().stream()
                .filter(creation -> creation.record().id().equals(record.id()))
                .map(creation -> "造界订单 " + creation.order().toString().substring(0, 8))
                .findFirst().orElse(null);
    }

    private static Set<UUID> owners(MinecraftServer server, RealmRecord record) {
        return Set.copyOf(ConquestSavedData.get(server).dimension(record.dimension()).units().values());
    }

    private static Set<UUID> missingConsents(MinecraftServer server, RealmRecord record, Set<UUID> approved) {
        Set<UUID> missing = new LinkedHashSet<>(owners(server, record));
        missing.removeAll(approved);
        return missing;
    }

    private static String names(MinecraftServer server, Set<UUID> ids) {
        return ids.stream().map(id -> name(server, id)).sorted().collect(Collectors.joining("、"));
    }

    private static String name(MinecraftServer server, UUID id) {
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        return server.getProfileCache().get(id).map(com.mojang.authlib.GameProfile::getName)
                .orElse(id.toString().substring(0, 8));
    }
}
