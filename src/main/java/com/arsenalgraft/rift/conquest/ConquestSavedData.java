package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.progression.OpeningJourney;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 全存档征服账本：只按有玩家在线的模拟 tick 计时，不强制加载核心区块。
 *
 * <p>抽取通道状态与分数产能结算分别委托给 {@link ConquestExtractionChannels}
 * 与 {@link ConquestProduction}，对外保持原有持久化格式和账本事务接口不变。</p>
 */
public final class ConquestSavedData extends SavedData {
    /** 主动抽取的单次显式上限；超过整单拒绝，不发部分数量。 */
    public static final long EXTRACT_LIMIT = 1024L;
    /** 抽取通道的额度窗口长度（模拟刻）与窗口内可交付总量。 */
    public static final long EXTRACT_WINDOW_TICKS = 1200L;
    public static final long EXTRACT_WINDOW_QUOTA = 4096L;
    private static final List<ResourceLocation> CANONICAL_DIMENSIONS = List.of(
            ResourceLocation.withDefaultNamespace("overworld"),
            ResourceLocation.withDefaultNamespace("the_nether"),
            ResourceLocation.withDefaultNamespace("the_end")
    );
    private com.arsenalgraft.realm.RealmCreationLedger realmCreations = new com.arsenalgraft.realm.RealmCreationLedger();
    private com.arsenalgraft.realm.RealmWorkLedger realmWorks = new com.arsenalgraft.realm.RealmWorkLedger();
    private ManifestationLedger manifestations = new ManifestationLedger();
    private long clock;
    private final ConquestExtractionChannels extractionChannels = new ConquestExtractionChannels(this);
    private long offlineTicks;
    private long offlineWindows;
    private long offlineClosed;
    private long offlineSince = -1L;
    private final Map<ResourceLocation, DimensionConquest> dimensions = new LinkedHashMap<>();
    private final Map<UUID, ResourceAccount> accounts = new LinkedHashMap<>();
    private final Map<UUID, CoreRecord> cores = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> livingModes = new LinkedHashMap<>();
    final Map<UUID, CompoundTag> offlineBodies = new LinkedHashMap<>();
    final Map<UUID, Map<UUID, CompoundTag>> returnedInstances = new LinkedHashMap<>();
    final Set<UUID> retiredHosts = new LinkedHashSet<>();
    private final Set<UUID> transfers = new LinkedHashSet<>();
    private final Map<UUID, OpeningJourney> journeys = new LinkedHashMap<>();
    private BlockPos fieldOutpostPos;
    private boolean fieldOutpostPlaced;
    private boolean fieldOutpostSkipped;
    private boolean fieldOutpostTableRepaired;
    private final Set<UUID> fieldOutpostDiscoveries = new LinkedHashSet<>();
    private final Set<String> conquestCounterPodClaims = new LinkedHashSet<>();
    private final Set<String> sovereignRewardClaims = new LinkedHashSet<>();
    private final Map<ResourceLocation, com.arsenalgraft.realm.SovereignDecree.Decree> sovereignDecrees = new LinkedHashMap<>();

    public com.arsenalgraft.realm.SovereignDecree.Decree decree(ResourceLocation dimension) {
        if (dimension == null) return com.arsenalgraft.realm.SovereignDecree.Decree.DEFAULT;
        return sovereignDecrees.getOrDefault(dimension, com.arsenalgraft.realm.SovereignDecree.Decree.DEFAULT);
    }

    public void setDecree(ResourceLocation dimension, com.arsenalgraft.realm.SovereignDecree.Decree decree) {
        if (dimension == null) return;
        if (decree == null || decree.isDefault()) {
            if (sovereignDecrees.remove(dimension) != null) setDirty();
        } else {
            sovereignDecrees.put(dimension, decree);
            setDirty();
        }
    }

    public boolean hasFieldOutpost() { return fieldOutpostPlaced && fieldOutpostPos != null; }
    public BlockPos fieldOutpostPos() { return fieldOutpostPos; }
    public boolean fieldOutpostSkipped() { return fieldOutpostSkipped; }
    public boolean isFieldOutpostTableRepaired() { return fieldOutpostTableRepaired; }
    public void markFieldOutpostTableRepaired() {
        if (!fieldOutpostTableRepaired) { fieldOutpostTableRepaired = true; setDirty(); }
    }
    public boolean canClaimConquestCounterPod(UUID playerId, ResourceLocation dimension, int stage) {
        if (playerId == null || dimension == null) return false;
        return !conquestCounterPodClaims.contains(counterPodKey(playerId, dimension, stage));
    }
    public boolean claimConquestCounterPod(UUID playerId, ResourceLocation dimension, int stage) {
        if (playerId == null || dimension == null) return false;
        if (!conquestCounterPodClaims.add(counterPodKey(playerId, dimension, stage))) return false;
        setDirty();
        return true;
    }
    public boolean canClaimSovereignReward(UUID playerId, ResourceLocation dimension, int stage) {
        if (playerId == null || dimension == null) return false;
        return !sovereignRewardClaims.contains(counterPodKey(playerId, dimension, stage));
    }
    public boolean claimSovereignReward(UUID playerId, ResourceLocation dimension, int stage) {
        if (playerId == null || dimension == null) return false;
        if (!sovereignRewardClaims.add(counterPodKey(playerId, dimension, stage))) return false;
        setDirty();
        return true;
    }
    private static String counterPodKey(UUID playerId, ResourceLocation dimension, int stage) {
        return playerId + "|" + dimension + "|" + stage;
    }
    public boolean fieldOutpostDiscovered(UUID player) { return player != null && fieldOutpostDiscoveries.contains(player); }
    public boolean placeFieldOutpost(BlockPos pos) {
        if (pos == null || hasFieldOutpost() || fieldOutpostSkipped) return false;
        fieldOutpostPos = pos.immutable(); fieldOutpostPlaced = true; setDirty(); return true;
    }
    public void skipFieldOutpost() {
        if (!hasFieldOutpost() && !fieldOutpostSkipped) { fieldOutpostSkipped = true; setDirty(); }
    }
    public boolean discoverFieldOutpost(UUID player) {
        if (!hasFieldOutpost() || player == null || !fieldOutpostDiscoveries.add(player)) return false;
        setDirty(); return true;
    }

    public OpeningJourney journey(UUID owner) {
        return journeys.getOrDefault(owner, OpeningJourney.EMPTY);
    }

    /** 展示和扣单均从当前世界账本推导，不能把客户端上报的样本数当作资格。 */
    public OpeningJourney openingOffers(UUID owner) {
        return journey(owner).withSamples(ConquestStageReadiness.shallowSamples(allSeededSamples()));
    }

    public boolean discover(UUID owner, OpeningJourney.Discovery discovery) {
        OpeningJourney before = journey(owner);
        OpeningJourney after = before.discover(discovery);
        if (before == after) return false;
        journeys.put(owner, after);
        setDirty();
        return true;
    }

    /** 只在实际植入或升级成功时核销。用服务端记录挡住重发、重登及不同订单号的重复领取。 */
    public <T> T redeemOpening(UUID owner, OpeningJourney.Offer offer, ResourceLocation template,
                               java.util.function.Supplier<T> action) {
        OpeningJourney previous = offer == OpeningJourney.Offer.SUPPORT ? openingOffers(owner) : journey(owner);
        if (!previous.available(offer)) return null;
        journeys.put(owner, previous.redeem(offer, template));
        boolean success = false;
        try {
            T result = action.get();
            success = result != null;
            if (success) setDirty();
            return result;
        } finally {
            if (!success) journeys.put(owner, previous);
        }
    }

    public boolean giveResource(UUID order, UUID from, UUID to, ResourceLocation item, long amount) {
        if (amount <= 0 || from.equals(to) || transfers.contains(order)) return false;
        settleAll();
        ResourceAccount sender = account(from).copy(), receiver = account(to).copy();
        if (!sender.pay(Map.of(item, amount))) return false;
        receiver.credit(item, amount);
        accounts.put(from, sender); accounts.put(to, receiver); transfers.add(order); setDirty();
        return true;
    }

    public boolean giveUnit(UUID order, ResourceLocation dimension, UUID origin, UUID from, UUID to, long version) {
        if (transfers.contains(order) || dimension(dimension).ownershipVersion() != version) return false;
        if (!transfer(dimension, origin, from, to)) return false;
        transfers.add(order); setDirty(); return true;
    }

    public static ConquestSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(ConquestSavedData::new, ConquestSavedData::load, null), "arsenalgraft_conquest");
    }

    public long clock() { return clock; }
    public com.arsenalgraft.realm.RealmCreationLedger realmCreations() { return realmCreations; }
    public com.arsenalgraft.realm.RealmWorkLedger realmWorks() { return realmWorks; }

    public ManifestationLedger manifestations() { return manifestations; }

    /** 宿主返还收件箱（只读）：凝结仪式逐件核对实例身份与数量用。 */
    public Map<UUID, Map<UUID, CompoundTag>> returnedInstances() {
        return java.util.Collections.unmodifiableMap(returnedInstances);
    }

    /** 已返还后报废的宿主（只读）：用于区分「宿主死亡返还」与「凝结仪式返还」。 */
    public Set<UUID> retiredHosts() { return java.util.Collections.unmodifiableSet(retiredHosts); }

    /**
     * 凝结幻化世界：先结清产能、关闭产出，再登记唯一成果。
     *
     * <p>同一世界重复调用返回同一成果；不写原维度缺失，也不改动原维度阶段与产权。</p>
     */
    public ManifestationLedger.Result condenseRealm(ResourceLocation realm, String part, UUID owner) {
        DimensionConquest dimension = dimension(realm);
        settle(dimension);
        dimension.condense();
        ManifestationLedger.Result result = manifestations.condense(realm, part, owner);
        setDirty();
        return result;
    }
    public void flush(MinecraftServer server) {
        com.arsenalgraft.persistence.SavedDataCommit.flush(server, "arsenalgraft_conquest", this);
    }

    public com.arsenalgraft.realm.RealmRecord createRealm(UUID order, com.arsenalgraft.realm.RealmRecord record,
                                                        Map<ResourceLocation, Long> costs, Runnable commit) {
        var existing = realmCreations.get(order);
        if (existing != null) {
            if (!existing.matches(record.owner(), record.source(), record.kind()))
                throw new IllegalArgumentException("造界请求与原订单不一致");
            return existing.record();
        }
        settleAll();
        ResourceAccount before = account(record.owner()), paid = before.copy();
        if (!paid.pay(costs)) return null;
        realmCreations.add(order, record, costs);
        accounts.put(record.owner(), paid); setDirty();
        try {
            commit.run();
        } catch (RuntimeException failure) {
            accounts.put(record.owner(), before); realmCreations.rollback(order); setDirty();
            throw failure;
        }
        return record;
    }

    public boolean researchRealmSource(UUID owner, ResourceLocation source, Map<ResourceLocation, Long> costs, Runnable commit) {
        if (realmCreations.imprints(owner).contains(source)) return true;
        if (!realmCreations.discovered().contains(source)) return false;
        ResourceAccount before = account(owner), paid = before.copy();
        if (!paid.pay(costs)) return false;
        realmCreations.learn(owner, source); accounts.put(owner, paid); setDirty();
        try { commit.run(); }
        catch (RuntimeException failure) {
            accounts.put(owner, before); realmCreations.forget(owner, source); setDirty(); throw failure;
        }
        return true;
    }

    public boolean orderRealmWork(com.arsenalgraft.realm.RealmWorkLedger.Work work, Runnable commit) {
        var existing = realmWorks.get(work.id());
        if (existing != null) {
            if (!existing.sameOrder(work)) throw new IllegalArgumentException("世界改造请求与原订单不一致");
            return true;
        }
        settleAll();
        ResourceAccount before = account(work.payer()), paid = before.copy();
        if (!paid.pay(work.costs())) return false;
        realmWorks.add(work); accounts.put(work.payer(), paid); setDirty();
        try { commit.run(); }
        catch (RuntimeException failure) {
            accounts.put(owner(work), before); realmWorks.rollback(work.id()); setDirty(); throw failure;
        }
        return true;
    }

    private static UUID owner(com.arsenalgraft.realm.RealmWorkLedger.Work work) { return work.payer(); }

    public Collection<CoreRecord> cores() { return Collections.unmodifiableCollection(cores.values()); }

    public CoreLayout collisionLayout(ResourceLocation dimension, BlockPos pos) {
        CoreLayout fallback = null;
        long key = pos.asLong();
        for (CoreRecord core : cores.values()) {
            if (core.status() == CoreRecord.Status.RETIRED || !core.dimension().equals(dimension) || core.placedCount() == 0) continue;
            if (core.placed.containsKey(key)) return core.layout();
            if (fallback == null && core.layout().bounds().contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5)) {
                fallback = core.layout();
            }
        }
        return fallback;
    }

    public CoreRecord core(UUID owner, ResourceLocation dimension) {
        return cores.values().stream().filter(core -> core.owner().equals(owner)
                && core.dimension().equals(dimension) && core.status() != CoreRecord.Status.RETIRED)
                .findFirst().orElse(null);
    }

    public void addCore(CoreRecord core) {
        if (core(core.owner(), core.dimension()) != null) throw new IllegalStateException("Owner already has a main core");
        cores.put(core.id(), core);
        setDirty();
    }

    public DimensionConquest dimension(ResourceLocation id) {
        return dimensions.computeIfAbsent(id, key -> new DimensionConquest(key, clock));
    }

    /** 只读查询已登记世界；不会为陌生维度 ID 自动建档。 */
    public DimensionConquest known(ResourceLocation id) { return dimensions.get(id); }

    public Collection<DimensionConquest> dimensions() {
        return Collections.unmodifiableCollection(dimensions.values());
    }

    /** 为指定维度登记母本定标：在定标前先结清旧时段产能，防止倒追补发。 */
    public boolean seedSample(ResourceLocation dimensionId, ResourceLocation resource) {
        if (dimensionId == null || resource == null) return false;
        DimensionConquest dim = dimension(dimensionId);
        boolean matches = dim.sources().stream().anyMatch(s -> s.resource().equals(resource) && s.requiresSample());
        if (!matches || dim.isSeeded(resource)) return false;
        settle(dim);
        dim.seedSample(resource);
        setDirty();
        return true;
    }

    /** 玩家在仓库存入实物或搬山投炉时，为所有产出该母本的原版维度及已建档世界同步定标。 */
    public boolean seedSampleAcrossDimensions(ResourceLocation activeDimension, ResourceLocation resource) {
        if (resource == null) return false;
        boolean newlySeeded = false;
        Set<ResourceLocation> candidates = new LinkedHashSet<>();
        if (activeDimension != null) candidates.add(activeDimension);
        candidates.addAll(CANONICAL_DIMENSIONS);
        candidates.addAll(dimensions.keySet());
        for (ResourceLocation dimId : candidates) {
            DimensionConquest existing = dimensions.get(dimId);
            var sources = existing != null ? existing.sources() : ConquestCatalog.sources(dimId);
            if (sources.stream().anyMatch(s -> s.resource().equals(resource) && s.requiresSample())) {
                if (seedSample(dimId, resource)) newlySeeded = true;
            }
        }
        return newlySeeded;
    }

    /** 汇总全存档各已建档维度中已完成定标的母本并集（供跨维工程就绪度检定使用）。 */
    public Set<ResourceLocation> allSeededSamples() {
        Set<ResourceLocation> all = new LinkedHashSet<>();
        for (DimensionConquest dim : dimensions.values()) {
            all.addAll(dim.seededSamples());
        }
        return Collections.unmodifiableSet(all);
    }

    public ResourceAccount account(UUID owner) {
        return accounts.computeIfAbsent(owner, ignored -> new ResourceAccount());
    }

    public Set<String> livingModes(UUID owner) { return Set.copyOf(livingModes.getOrDefault(owner, Set.of())); }

    public boolean livingMode(UUID owner, ResourceLocation dimension, String species) {
        return livingModes.getOrDefault(owner, Set.of()).contains(dimension + "|" + species);
    }

    public boolean setLivingMode(UUID owner, ResourceLocation dimension, String species, boolean live) {
        if (dimension(dimension).stage() < 6 || dimension(dimension).sources().stream()
                .noneMatch(source -> source.living() && source.species().equals(species))) return false;
        settleAll();
        var modes = livingModes.computeIfAbsent(owner, ignored -> new LinkedHashSet<>());
        if (live) modes.add(dimension + "|" + species);
        else modes.remove(dimension + "|" + species);
        setDirty();
        return true;
    }

    public void replaceAccount(UUID owner, ResourceAccount account) {
        accounts.put(owner, account);
        setDirty();
    }

    public void tick(Set<UUID> online) {
        if (online.isEmpty()) { openOfflineWindow(); return; }
        closeOfflineWindow();
        clock = Math.incrementExact(clock);
        for (DimensionConquest dimension : dimensions.values()) {
            if (clock % EXTRACT_WINDOW_TICKS == 0) dimension.expireChannelSites();
            Set<UUID> next = dimension.nextActive(clock, online);
            if (!next.equals(dimension.activeOwners)) {
                settle(dimension);
                dimension.activeOwners.clear();
                dimension.activeOwners.addAll(next);
                dimension.ownershipVersion++;
            }
            for (UUID owner : online) {
                if (dimension.heldUnits(owner) > 0) dimension.lastSeen.put(owner, clock);
            }
        }
        if (clock % 200 == 0) settleAll();
        setDirty();
    }

    public void settleAll() {
        dimensions.values().forEach(this::settle);
    }

    public void settle(DimensionConquest dimension) {
        long elapsed = clock - dimension.lastSettlement;
        if (elapsed <= 0) return;
        creditProduction(dimension, dimension.stage, elapsed);
        dimension.lastSettlement = clock;
        setDirty();
    }

    /** 抽取通道的只读状态快照，供界面与验收读取。 */
    public record Channel(ResourceLocation world, long used, long delivered, String refusal, String detail) {
        public boolean bound() { return world != null; }
        public long quotaRemaining() { return Math.max(0L, EXTRACT_WINDOW_QUOTA - used); }
    }

    /** 该玩家抽取通道当前绑定的世界；未绑定时为 {@code null}。 */
    public ResourceLocation channel(UUID owner) { return extractionChannels.channel(owner); }

    /** 抽取通道的只读状态；从未抽取过时返回空状态。 */
    public Channel channelState(UUID owner) {
        return extractionChannels.channelState(owner);
    }

    /** 切换抽取通道到指定世界：改绑前先结清旧世界未结算分段，同世界重复绑定幂等。 */
    public boolean bindChannel(UUID owner, ResourceLocation world) {
        return extractionChannels.bindChannel(owner, world);
    }

    /** 通过抽取通道主动提取材料：受单次上限与窗口额度约束，超限整单拒绝并记录理由。 */
    public long pull(ResourceLocation world, UUID owner, ResourceLocation resource, long amount) {
        return extractionChannels.pull(world, owner, resource, amount);
    }

    /** 无人在线窗口：时钟暂停、不补算墙钟，只记录窗口序号与累计暂停刻数。 */
    private void openOfflineWindow() {
        if (offlineSince < 0L) { offlineSince = clock; offlineWindows++; setDirty(); }
        offlineTicks++;
    }

    /** 结清当前停机窗口：仅结算停机前未落账的模拟分段，重复调用幂等。 */
    public long closeOfflineWindow() {
        if (offlineSince < 0L || offlineClosed >= offlineWindows) return 0L;
        offlineClosed = offlineWindows;
        offlineSince = -1L;
        long delivered = 0L;
        for (DimensionConquest dimension : dimensions.values()) {
            long before = deliveredTotal(dimension);
            settle(dimension);
            delivered = Math.addExact(delivered, deliveredTotal(dimension) - before);
        }
        setDirty();
        return delivered;
    }

    private static long deliveredTotal(DimensionConquest dimension) {
        return dimension.reserve().pools().values().stream().mapToLong(WorldReserve.Pool::delivered).sum();
    }

    public long offlineTicks() { return offlineTicks; }
    public long offlineWindows() { return offlineWindows; }
    public boolean offlineOpen() { return offlineSince >= 0L; }

    private void creditProduction(DimensionConquest dimension, int stage, long ticks) {
        accounts.putAll(ConquestProduction.creditProduction(this, dimension, stage, ticks));
    }

    /** 明确参与的产能争夺：交战双方与截止时钟在开启时冻结。 */
    public static final class Contention {
        private final ResourceLocation dimension;
        private final UUID a;
        private final UUID b;
        private long until;
        private final Set<UUID> settled = new LinkedHashSet<>();

        Contention(ResourceLocation dimension, UUID a, UUID b, long until) {
            this.dimension = dimension;
            this.a = a;
            this.b = b;
            this.until = until;
        }

        public ResourceLocation dimension() { return dimension; }
        public UUID a() { return a; }
        public UUID b() { return b; }
        public long until() { return until; }
        public Set<UUID> settled() { return Collections.unmodifiableSet(settled); }
        public boolean covers(UUID one, UUID other) {
            return (a.equals(one) && b.equals(other)) || (a.equals(other) && b.equals(one));
        }
    }

    private final Map<String, Contention> contentions = new LinkedHashMap<>();

    /** 与该玩家有关的全部争夺（不论发起方还是被挑战方）。 */
    public List<Contention> contentions(UUID player) {
        List<Contention> rows = new ArrayList<>();
        if (player == null) return rows;
        for (Contention contention : contentions.values()) {
            if (contention.a().equals(player) || contention.b().equals(player)) rows.add(contention);
        }
        return rows;
    }

    private static String contentionKey(ResourceLocation dimension, UUID a, UUID b) {
        String first = a.toString(); String second = b.toString();
        if (first.compareTo(second) > 0) { String swap = first; first = second; second = swap; }
        return dimension + "|" + first + "|" + second;
    }

    /**
     * 开启明确参与的产能争夺：双方须同为该世界产权人且不同队。
     *
     * <p>每名失败者每场至多转移一份产权，且只影响未来产能，不动既有库存与改造。</p>
     */
    public Contention openContention(ResourceLocation dimension, UUID a, UUID b, long ticks,
                                     boolean sameTeam) {
        if (a == null || b == null || a.equals(b) || ticks <= 0) return null;
        // 同队不能开争夺：队伍身份是“同一侧”的权威判定，误伤不能变成夺权。
        if (sameTeam) return null;
        DimensionConquest world = dimension(dimension);
        if (world.heldUnits(a) == 0 || world.heldUnits(b) == 0) return null;
        Contention contention = new Contention(dimension, a, b, clock + ticks);
        contentions.put(contentionKey(dimension, a, b), contention);
        setDirty();
        return contention;
    }

    public Contention contention(ResourceLocation dimension, UUID a, UUID b) {
        return contentions.get(contentionKey(dimension, a, b));
    }

    /** 结算一次敌对击杀：仅在未过期且未结算过时转移一份产权，绝不触发全量转移。 */
    public boolean settleContention(ResourceLocation dimension, UUID loser, UUID winner) {
        Contention contention = contention(dimension, loser, winner);
        if (contention == null || clock > contention.until) return false;
        if (contention.settled.contains(loser)) return false;
        if (!transferOne(dimension, loser, winner)) return false;
        contention.settled.add(loser);
        setDirty();
        return true;
    }

    /** 只转移失败者名下的第一份产权。 */
    public boolean transferOne(ResourceLocation id, UUID from, UUID to) {
        DimensionConquest world = dimension(id);
        UUID origin = null;
        for (Map.Entry<UUID, UUID> entry : world.units().entrySet()) {
            if (entry.getValue().equals(from)) { origin = entry.getKey(); break; }
        }
        return origin != null && transfer(id, origin, from, to);
    }

    /**
     * 一次性替代献祭：用幻化成果替代对原维度的永久献祭。
     *
     * <p>只消费成果并签发不可变凭据，不写原维度缺失；共有幻化世界须全体共有人授权，同订单幂等。</p>
     */
    public ManifestationLedger.Receipt substituteSacrifice(UUID order, UUID resultId, String part,
                                                           UUID beneficiary, UUID instance,
                                                           Set<UUID> authorized) {
        if (order == null || resultId == null || part == null || authorized == null) return null;
        ManifestationLedger.Result result = manifestations.result(resultId);
        if (result == null) return null;
        DimensionConquest realm = dimension(result.realm());
        if (!authorized.containsAll(Set.copyOf(realm.units().values()))) return null;
        ManifestationLedger.Receipt receipt = manifestations.consume(order, resultId, part,
                beneficiary, instance, clock);
        if (receipt != null) setDirty();
        return receipt;
    }

    /** 主动提取：从剩余储量提前取出一批材料并按地点唯一结算，与扫荡和首胜共用同一储量池。 */
    public long extract(ResourceLocation id, UUID owner, ResourceLocation resource, String site, long amount) {
        if (amount <= 0 || site == null || site.isBlank()) return 0L;
        DimensionConquest dimension = dimension(id);
        ConquestCatalog.Source match = null;
        for (ConquestCatalog.Source source : dimension.sources()) {
            if (source.resource().equals(resource)) { match = source; break; }
        }
        if (match == null || dimension.condensed()) return 0L;
        String key = site + ":" + match.category().name();
        if (dimension.extractedSites().contains(key)) return 0L;
        settle(dimension);
        dimension.registerReserves();
        WorldReserve.Pool pool = dimension.reserve().ensure(match.category());
        if (pool.remaining() <= 0) return 0L;
        long granted = pool.take(amount);
        if (granted <= 0) return 0L;
        ResourceAccount account = account(owner).copy();
        account.credit(resource, granted);
        accounts.put(owner, account);
        dimension.markExtracted(key);
        setDirty();
        return granted;
    }

    /** 单次首胜账本产出折算刻数，受通用配置倍率调节。 */
    public static long firstVictoryPayoutTicks(int stage) {
        double mult = com.arsenalgraft.config.ArsenalConfig.conquestPayoutMultiplier();
        return Math.max(1L, Math.round(20L * 1200L * mult));
    }

    /** 首胜由战斗结算调用；重放与新核心永远不重复发放同档首胜奖励。 */
    public boolean victory(ResourceLocation id, int stage, Collection<UUID> participants) {
        DimensionConquest dimension = dimension(id);
        if (stage < 1 || stage > 6 || stage > dimension.stage + 1 || participants.isEmpty()) return false;
        settle(dimension);
        if (stage == 1) {
            for (UUID participant : participants) {
                if (dimension.units.putIfAbsent(participant, participant) == null) {
                    dimension.ownershipVersion++;
                    if (id.equals(OpeningJourney.OVERWORLD)) {
                        journeys.put(participant, journey(participant).victory());
                    }
                }
                dimension.lastSeen.put(participant, clock);
                if (dimension.heldUnits(participant) > 0) dimension.activeOwners.add(participant);
            }
        }
        if (stage == 2 && id.equals(OpeningJourney.OVERWORLD)) {
            for (UUID participant : participants) {
                var previous = journey(participant);
                var after = previous.s2Victory(dimension.qualified(participant));
                if (after != previous) journeys.put(participant, after);
            }
        }
        int flag = 1 << (stage - 1);
        if ((dimension.firstClears & flag) == 0) {
            creditProduction(dimension, stage, firstVictoryPayoutTicks(stage));
            dimension.firstClears |= flag;
        }
        dimension.stage = Math.max(dimension.stage, stage);
        setDirty();
        return true;
    }

    public boolean transfer(ResourceLocation id, UUID origin, UUID from, UUID to) {
        DimensionConquest dimension = dimension(id);
        if (from.equals(to) || !from.equals(dimension.units.get(origin))) return false;
        settle(dimension);
        dimension.units.put(origin, to);
        dimension.lastSeen.put(to, clock);
        dimension.activeOwners.add(to);
        if (dimension.heldUnits(from) == 0) dimension.activeOwners.remove(from);
        dimension.ownershipVersion++;
        setDirty();
        return true;
    }

    public int transferAll(ResourceLocation id, UUID from, UUID to) {
        DimensionConquest dimension = dimension(id);
        var origins = dimension.units.entrySet().stream().filter(entry -> entry.getValue().equals(from))
                .map(Map.Entry::getKey).toList();
        int count = 0;
        for (UUID origin : origins) if (transfer(id, origin, from, to)) count++;
        return count;
    }

    /** 调用者已完成材料与受益实例校验；登记该次维度缺失记录。 */
    public boolean recordLoss(ResourceLocation id, String loss, CompoundTag record) {
        DimensionConquest dimension = dimension(id);
        if (dimension.losses.containsKey(loss)) return false;
        settle(dimension);
        dimension.losses.put(loss, record.copy());
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", 2);
        ListTag openings = new ListTag();
        journeys.forEach((owner, journey) -> {
            CompoundTag entry = journey.save();
            entry.putUUID("Owner", owner);
            openings.add(entry);
        });
        tag.put(OpeningJourney.KEY, openings);
        tag.put("RealmCreations", realmCreations.save());
        tag.put("RealmWorks", realmWorks.save());
        tag.put("Manifestations", manifestations.save());
        ListTag contests = new ListTag();
        contentions.values().forEach(contention -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Dimension", contention.dimension.toString());
            entry.putUUID("A", contention.a); entry.putUUID("B", contention.b);
            entry.putLong("Until", contention.until);
            ListTag done = new ListTag();
            contention.settled.forEach(loser -> done.add(net.minecraft.nbt.StringTag.valueOf(loser.toString())));
            entry.put("Settled", done);
            contests.add(entry);
        });
        tag.put("Contentions", contests);
        tag.putLong("Clock", clock);
        ListTag dimensionsTag = new ListTag();
        dimensions.values().forEach(dimension -> dimensionsTag.add(dimension.save()));
        tag.put("Dimensions", dimensionsTag);
        ListTag accountsTag = new ListTag();
        accounts.forEach((owner, account) -> {
            CompoundTag entry = account.save();
            entry.putUUID("Owner", owner);
            accountsTag.add(entry);
        });
        tag.put("Accounts", accountsTag);
        ListTag coresTag = new ListTag();
        cores.values().forEach(core -> coresTag.add(core.save(true)));
        tag.put("Cores", coresTag);
        ListTag modeTags = new ListTag();
        livingModes.forEach((owner, modes) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            ListTag values = new ListTag();
            modes.forEach(value -> values.add(net.minecraft.nbt.StringTag.valueOf(value)));
            entry.put("Modes", values);
            modeTags.add(entry);
        });
        tag.put("LivingModes", modeTags);
        ListTag bodies = new ListTag();
        offlineBodies.forEach((owner, body) -> { CompoundTag entry = body.copy(); entry.putUUID("Owner", owner); bodies.add(entry); });
        tag.put("OfflineBodies", bodies);
        ListTag returned = new ListTag();
        returnedInstances.forEach((owner, instances) -> instances.forEach((id, instance) -> {
            CompoundTag entry = new CompoundTag(); entry.putUUID("Owner", owner); entry.put("Instance", instance.copy()); returned.add(entry);
        }));
        tag.put("ReturnedInstances", returned);
        ListTag retired = new ListTag();
        retiredHosts.forEach(host -> retired.add(net.minecraft.nbt.StringTag.valueOf(host.toString())));
        tag.put("RetiredHosts", retired);
        ListTag transferTags = new ListTag();
        transfers.forEach(order -> transferTags.add(net.minecraft.nbt.StringTag.valueOf(order.toString())));
        tag.put("Transfers", transferTags);
        extractionChannels.save(tag);
        tag.putLong("OfflineTicks", offlineTicks);
        tag.putLong("OfflineWindows", offlineWindows);
        tag.putLong("OfflineClosed", offlineClosed);
        tag.putLong("OfflineSince", offlineSince);
        tag.putBoolean("FieldOutpostPlaced", fieldOutpostPlaced);
        tag.putBoolean("FieldOutpostSkipped", fieldOutpostSkipped);
        tag.putBoolean("FieldOutpostTableRepaired", fieldOutpostTableRepaired);
        if (fieldOutpostPos != null) tag.putLong("FieldOutpostPos", fieldOutpostPos.asLong());
        ListTag outpostDiscoveries = new ListTag();
        fieldOutpostDiscoveries.forEach(id -> outpostDiscoveries.add(net.minecraft.nbt.StringTag.valueOf(id.toString())));
        tag.put("FieldOutpostDiscoveries", outpostDiscoveries);
        ListTag counterClaims = new ListTag();
        conquestCounterPodClaims.forEach(key -> counterClaims.add(net.minecraft.nbt.StringTag.valueOf(key)));
        tag.put("ConquestCounterPodClaims", counterClaims);
        ListTag sovereignClaims = new ListTag();
        sovereignRewardClaims.forEach(key -> sovereignClaims.add(net.minecraft.nbt.StringTag.valueOf(key)));
        tag.put("SovereignRewardClaims", sovereignClaims);
        ListTag decreeTags = new ListTag();
        sovereignDecrees.forEach((dim, decree) -> decreeTags.add(decree.save(dim)));
        tag.put("SovereignDecrees", decreeTags);
        return tag;
    }

    public static ConquestSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        ConquestSavedData data = new ConquestSavedData();
        data.realmCreations = com.arsenalgraft.realm.RealmCreationLedger.load(tag.getCompound("RealmCreations"));
        data.realmWorks = com.arsenalgraft.realm.RealmWorkLedger.load(tag.getCompound("RealmWorks"));
        if (tag.contains("Manifestations")) data.manifestations = ManifestationLedger.load(tag.getCompound("Manifestations"));
        ListTag contests = tag.getList("Contentions", Tag.TAG_COMPOUND);
        for (int i = 0; i < contests.size(); i++) {
            CompoundTag entry = contests.getCompound(i);
            Contention contention = new Contention(ResourceLocation.parse(entry.getString("Dimension")),
                    entry.getUUID("A"), entry.getUUID("B"), entry.getLong("Until"));
            ListTag done = entry.getList("Settled", Tag.TAG_STRING);
            for (int j = 0; j < done.size(); j++) contention.settled.add(UUID.fromString(done.getString(j)));
            data.contentions.put(contentionKey(contention.dimension, contention.a, contention.b), contention);
        }
        data.clock = tag.getLong("Clock");
        ListTag dimensions = tag.getList("Dimensions", Tag.TAG_COMPOUND);
        for (int i = 0; i < dimensions.size(); i++) {
            DimensionConquest dimension = DimensionConquest.load(dimensions.getCompound(i));
            dimension.restoreChannelSites(data.clock / EXTRACT_WINDOW_TICKS);
            data.dimensions.put(dimension.dimension(), dimension);
        }
        for (Tag value : tag.getList(OpeningJourney.KEY, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            if (entry.hasUUID("Owner")) data.journeys.put(entry.getUUID("Owner"), OpeningJourney.load(entry));
        }
        if (!tag.contains(OpeningJourney.KEY)) {
            DimensionConquest home = data.dimensions.get(OpeningJourney.OVERWORLD);
            if (home != null && home.stage() == 1) {
                home.units().keySet().forEach(owner -> data.journeys.put(owner, OpeningJourney.EMPTY.victory()));
            }
        }
        ListTag accounts = tag.getList("Accounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < accounts.size(); i++) {
            CompoundTag entry = accounts.getCompound(i);
            data.accounts.put(entry.getUUID("Owner"), ResourceAccount.load(entry));
        }
        ListTag cores = tag.getList("Cores", Tag.TAG_COMPOUND);
        for (int i = 0; i < cores.size(); i++) {
            CoreRecord core = CoreRecord.load(cores.getCompound(i));
            data.cores.put(core.id(), core);
        }
        for (Tag value : tag.getList("LivingModes", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            Set<String> modes = new LinkedHashSet<>();
            entry.getList("Modes", Tag.TAG_STRING).forEach(mode -> modes.add(mode.getAsString()));
            data.livingModes.put(entry.getUUID("Owner"), modes);
        }
        for (Tag value : tag.getList("OfflineBodies", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            data.offlineBodies.put(entry.getUUID("Owner"), entry.copy());
        }
        for (Tag value : tag.getList("ReturnedInstances", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value, instance = entry.getCompound("Instance");
            data.returnedInstances.computeIfAbsent(entry.getUUID("Owner"), ignored -> new LinkedHashMap<>())
                    .put(instance.getUUID("SlotId"), instance.copy());
        }
        tag.getList("RetiredHosts", Tag.TAG_STRING).forEach(value -> data.retiredHosts.add(UUID.fromString(value.getAsString())));
        tag.getList("Transfers", Tag.TAG_STRING).forEach(value -> data.transfers.add(UUID.fromString(value.getAsString())));
        data.extractionChannels.load(tag);
        data.offlineTicks = tag.getLong("OfflineTicks");
        data.offlineWindows = tag.getLong("OfflineWindows");
        data.offlineClosed = tag.getLong("OfflineClosed");
        data.offlineSince = tag.contains("OfflineSince") ? tag.getLong("OfflineSince") : -1L;
        data.fieldOutpostPlaced = tag.getBoolean("FieldOutpostPlaced");
        data.fieldOutpostSkipped = tag.getBoolean("FieldOutpostSkipped");
        data.fieldOutpostTableRepaired = tag.getBoolean("FieldOutpostTableRepaired");
        if (tag.contains("FieldOutpostPos")) data.fieldOutpostPos = BlockPos.of(tag.getLong("FieldOutpostPos"));
        tag.getList("FieldOutpostDiscoveries", Tag.TAG_STRING)
                .forEach(value -> data.fieldOutpostDiscoveries.add(UUID.fromString(value.getAsString())));
        tag.getList("ConquestCounterPodClaims", Tag.TAG_STRING)
                .forEach(value -> data.conquestCounterPodClaims.add(value.getAsString()));
        tag.getList("SovereignRewardClaims", Tag.TAG_STRING)
                .forEach(value -> data.sovereignRewardClaims.add(value.getAsString()));
        for (Tag value : tag.getList("SovereignDecrees", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value;
            ResourceLocation dim = ResourceLocation.tryParse(row.getString("Dimension"));
            if (dim != null) {
                var decree = com.arsenalgraft.realm.SovereignDecree.Decree.load(row);
                if (!decree.isDefault()) data.sovereignDecrees.put(dim, decree);
            }
        }
        return data;
    }
}
