package com.arsenalgraft.rift.conquest;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 全存档的征服账本。只按有玩家在线的模拟 tick 计时，不强制加载核心区块。 */
public final class ConquestSavedData extends SavedData {
    /** 主动抽取的显式上限：一次请求最多交付这么多份，超过整单拒绝、不发一部分。 */
    public static final long EXTRACT_LIMIT = 1024L;
    /** 抽取通道的额度窗口长度（模拟刻）与窗口内可交付总量。 */
    public static final long EXTRACT_WINDOW_TICKS = 1200L;
    public static final long EXTRACT_WINDOW_QUOTA = 4096L;
    private com.arsenalgraft.realm.RealmCreationLedger realmCreations = new com.arsenalgraft.realm.RealmCreationLedger();
    private com.arsenalgraft.realm.RealmWorkLedger realmWorks = new com.arsenalgraft.realm.RealmWorkLedger();
    private ManifestationLedger manifestations = new ManifestationLedger();
    private long clock;
    /** 抽取通道：每名玩家同时只服务一个世界；切换前先结清旧世界尚未结算的时间分段。 */
    private final Map<UUID, ResourceLocation> channels = new LinkedHashMap<>();
    private final Map<UUID, Pull> pulls = new LinkedHashMap<>();
    /** 无人在线的窗口：累计暂停刻数、窗口序号与已结清到第几个窗口。 */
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
    final Set<UUID> retiredHosts = new java.util.LinkedHashSet<>();
    private final Set<UUID> transfers = new java.util.LinkedHashSet<>();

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

    /** 已返还后报废的宿主（只读）：用来区分「宿主死亡返还」与「凝结仪式返还」。 */
    public Set<UUID> retiredHosts() { return java.util.Collections.unmodifiableSet(retiredHosts); }

    /**
     * 凝结一个幻化世界：先结清产能、关闭产出，再登记唯一成果。
     *
     * <p>同一世界重复调用返回同一份成果；不写原维度缺失，也不改动其阶段与产权。</p>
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
            accounts.put(work.payer(), before); realmWorks.rollback(work.id()); setDirty(); throw failure;
        }
        return true;
    }

    public Collection<CoreRecord> cores() { return Collections.unmodifiableCollection(cores.values()); }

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

    /** 只读查询：登记过的世界；不会为陌生 ID 建档。 */
    public DimensionConquest known(ResourceLocation id) { return dimensions.get(id); }

    public Collection<DimensionConquest> dimensions() {
        return Collections.unmodifiableCollection(dimensions.values());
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
        var modes = livingModes.computeIfAbsent(owner, ignored -> new java.util.LinkedHashSet<>());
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

    /** 抽取通道的额度与最近一次结果；窗口序号 = 模拟时钟 ÷ 窗口长度。 */
    private static final class Pull {
        private long window;
        private long used;
        private long delivered;
        private String refusal = "";
        private String detail = "";

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Window", window); tag.putLong("Used", used); tag.putLong("Delivered", delivered);
            tag.putString("Refusal", refusal); tag.putString("Detail", detail);
            return tag;
        }

        static Pull load(CompoundTag tag) {
            Pull pull = new Pull();
            pull.window = tag.getLong("Window"); pull.used = tag.getLong("Used");
            pull.delivered = tag.getLong("Delivered");
            pull.refusal = tag.getString("Refusal"); pull.detail = tag.getString("Detail");
            return pull;
        }
    }

    /** 抽取通道的只读状态，供界面与实机验收读取。 */
    public record Channel(ResourceLocation world, long used, long delivered, String refusal, String detail) {
        public boolean bound() { return world != null; }
        public long quotaRemaining() { return Math.max(0L, EXTRACT_WINDOW_QUOTA - used); }
    }

    /** 该玩家抽取通道当前绑定的世界；未绑定时为 {@code null}。 */
    public ResourceLocation channel(UUID owner) { return channels.get(owner); }

    /** 抽取通道的只读状态；从未抽取过时返回一个空状态。 */
    public Channel channelState(UUID owner) {
        ResourceLocation world = channels.get(owner);
        Pull pull = pulls.get(owner);
        if (pull == null || pull.window != clock / EXTRACT_WINDOW_TICKS) {
            return new Channel(world, 0L, pull == null ? 0L : pull.delivered,
                    pull == null ? "" : pull.refusal, pull == null ? "" : pull.detail);
        }
        return new Channel(world, pull.used, pull.delivered, pull.refusal, pull.detail);
    }

    /**
     * 切换抽取通道到指定世界：一个通道同时只服务一个世界，改绑前先结清旧世界尚未结算的时间分段。
     *
     * <p>幂等：重复绑定同一世界不再结算一次，也不重置本窗额度。只有在该世界持有产权单位、
     * 且该世界尚未凝结时才能改绑。</p>
     *
     * @return 是否绑定成功。
     */
    public boolean bindChannel(UUID owner, ResourceLocation world) {
        if (owner == null || world == null) return false;
        DimensionConquest target = known(world);
        if (target == null || target.condensed() || target.heldUnits(owner) <= 0) return false;
        ResourceLocation previous = channels.get(owner);
        if (world.equals(previous)) { setDirty(); return true; }
        DimensionConquest old = previous == null ? null : known(previous);
        if (old != null) settle(old);
        settle(target);
        channels.put(owner, world);
        setDirty();
        return true;
    }

    /**
     * 抽取通道的一次主动抽取：按显式上限与窗口额度交付，超限整单拒绝并留下可读理由。
     *
     * <p>与扫荡、首胜共用同一余额；同一窗口内额度用满后要等模拟时钟走完本窗才恢复，
     * 切换世界不重置额度，读档也不刷新。</p>
     *
     * @return 实际交付量；超上限、超额度、未绑定、来源不匹配或储量耗尽时为 0。
     */
    public long pull(ResourceLocation world, UUID owner, ResourceLocation resource, long amount) {
        if (owner == null || world == null || resource == null) return 0L;
        Pull state = pulls.computeIfAbsent(owner, ignored -> new Pull());
        state.refusal = ""; state.detail = "";
        if (amount <= 0L || amount > EXTRACT_LIMIT) return refuse(state, "over_limit", "单次上限 " + EXTRACT_LIMIT + " 份");
        if (!world.equals(channels.get(owner))) return refuse(state, "unbound", "抽取通道未绑定这个世界");
        DimensionConquest dimension = known(world);
        if (dimension == null) return refuse(state, "unbound", "这个世界没有登记储量");
        if (dimension.condensed()) return refuse(state, "condensed", "世界已凝结，不再产出");
        ConquestCatalog.Source match = null;
        for (ConquestCatalog.Source source : dimension.sources()) {
            if (source.resource().equals(resource)) { match = source; break; }
        }
        if (match == null) return refuse(state, "unknown", "该世界不产出这份材料");
        settle(dimension);
        long window = clock / EXTRACT_WINDOW_TICKS;
        if (state.window != window) { state.window = window; state.used = 0L; }
        if (state.used + amount > EXTRACT_WINDOW_QUOTA)
            return refuse(state, "quota", "本窗额度 " + EXTRACT_WINDOW_QUOTA + " 份已用 " + state.used + " 份");
        long granted = extract(world, owner, resource, "channel:" + world + ":" + owner + ":" + window + ":" + state.used, amount);
        if (granted <= 0L) {
            return refuse(state, dimension.reserve().ensure(match.category()).remaining() <= 0L ? "empty" : "site",
                    dimension.reserve().ensure(match.category()).remaining() <= 0L ? "这个世界该池已抽空" : "本次请求已被结算");
        }
        state.used = Math.addExact(state.used, granted);
        state.delivered = granted;
        setDirty();
        return granted;
    }

    private long refuse(Pull state, String reason, String detail) {
        state.refusal = reason; state.detail = detail;
        setDirty();
        return 0L;
    }

    /** 无人在线的窗口口径：时钟不推进、不补算墙钟；窗口起止与暂停刻数记入账本。 */
    private void openOfflineWindow() {
        if (offlineSince < 0L) { offlineSince = clock; offlineWindows++; setDirty(); }
        offlineTicks++;
    }

    /**
     * 结清当前停机窗口：把停机前尚未结算的模拟分段结算一次，窗口本身不补算。
     *
     * <p>同一窗口重复调用不再发奖（幂等）；返回本次新交付的总份数。</p>
     */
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

    /** 一次结算中单个（账户，资源）的累计交付需求。 */
    private static final class Credit {
        final UUID owner;
        final ResourceLocation resource;
        final ConquestCatalog.Category category;
        final ResourceAccount.Balance before;
        ResourceAccount.Balance running;
        long wanted;

        Credit(UUID owner, ResourceLocation resource, ConquestCatalog.Category category,
               ResourceAccount.Balance before) {
            this.owner = owner;
            this.resource = resource;
            this.category = category;
            this.before = before;
            this.running = before;
        }
    }

    /**
     * 先完成全部宽整数运算，再提交账户；溢出不丢失原时段。
     *
     * <p>储量是共享原料池：先累计本次结算对每个池的总需求，再按剩余储量<b>等比例</b>分配。
     * 顺序分配会让目录靠前的资源饿死靠后的资源（例如 beef 吃干 ORGANIC 后 leather 一无所获）；
     * 同一资源由多个来源共同产出时也必须在同一累计项上求和。</p>
     */
    private void creditProduction(DimensionConquest dimension, int stage, long ticks) {
        int total = dimension.activeUnits();
        if (stage == 0 || total == 0 || ticks == 0) return;
        if (dimension.condensed()) return;
        Map<UUID, ResourceAccount> working = new LinkedHashMap<>();
        for (UUID owner : dimension.activeOwners) {
            if (dimension.heldUnits(owner) > 0) working.put(owner, account(owner).copy());
        }
        if (working.isEmpty()) return;

        // 第一遍：纯计算，不写账户；按（账户，资源）累计。
        Map<String, Credit> credits = new LinkedHashMap<>();
        for (Map.Entry<UUID, ResourceAccount> entry : working.entrySet()) {
            UUID owner = entry.getKey();
            ResourceAccount account = entry.getValue();
            int held = dimension.heldUnits(owner);
            for (ConquestCatalog.Source source : dimension.sources()) {
                if (!source.species().isEmpty() && source.living() != livingMode(owner, dimension.dimension(), source.species())) continue;
                long rate = source.rateEighths(stage, dimension.losses());
                if (rate == 0) continue;
                BigInteger numerator = BigInteger.valueOf(rate).multiply(BigInteger.valueOf(ticks))
                        .multiply(BigInteger.valueOf(held)).multiply(BigInteger.valueOf(source.numerator()));
                BigInteger denominator = BigInteger.valueOf(9600L).multiply(BigInteger.valueOf(total))
                        .multiply(BigInteger.valueOf(source.denominator()))
                        .multiply(BigInteger.valueOf(source.category().timeDivisor()));
                String key = owner + "|" + source.resource();
                Credit credit = credits.get(key);
                if (credit == null) {
                    credit = new Credit(owner, source.resource(), source.category(),
                            account.balances().getOrDefault(source.resource(), ResourceAccount.Balance.ZERO));
                    credits.put(key, credit);
                }
                credit.running = credit.running.add(numerator, denominator);
            }
        }
        Map<String, Long> demand = new LinkedHashMap<>();
        for (Credit credit : credits.values()) {
            credit.wanted = credit.running.whole() - credit.before.whole();
            if (credit.wanted > 0) demand.merge(credit.category.name(), credit.wanted, Math::addExact);
        }

        // 第二遍：按池剩余等比例授权，再落账；分数尾量照旧推进。
        for (Credit credit : credits.values()) {
            WorldReserve.Pool pool = dimension.reserve().ensure(credit.category);
            long need = demand.getOrDefault(credit.category.name(), 0L);
            long remaining = pool.remaining();
            long grant = credit.wanted <= 0 ? 0L
                    : need <= remaining ? credit.wanted
                    : BigInteger.valueOf(credit.wanted).multiply(BigInteger.valueOf(remaining))
                            .divide(BigInteger.valueOf(need)).longValueExact();
            long taken = pool.take(grant);
            working.get(credit.owner).setBalance(credit.resource, new ResourceAccount.Balance(
                    credit.before.whole() + taken, credit.running.numerator(), credit.running.denominator()));
        }
        accounts.putAll(working);
    }

    /** 明确参与的产能争夺：交战双方与押注份额在进入时冻结。 */
    public static final class Contention {
        private final ResourceLocation dimension;
        private final UUID a;
        private final UUID b;
        private long until;
        private final Set<UUID> settled = new java.util.LinkedHashSet<>();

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

    /** 与该玩家有关的争夺（无论他是发起方还是被挑战方）。 */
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
     * 开启一场明确参与的产能争夺：双方必须都是该世界的产权人。
     *
     * <p>第一版每名失败者每场至多转移一份，且只转移未来产能，不动库存与改造。</p>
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

    /**
     * 结算一次敌对击杀：必须存在未过期的争夺，且该失败者本场尚未结算过。
     *
     * <p>只转移一份产权（绝不调用无范围的 {@code transferAll}）。</p>
     */
    public boolean settleContention(ResourceLocation dimension, UUID loser, UUID winner) {
        Contention contention = contention(dimension, loser, winner);
        if (contention == null || clock > contention.until) return false;
        if (contention.settled.contains(loser)) return false;
        if (!transferOne(dimension, loser, winner)) return false;
        contention.settled.add(loser);
        setDirty();
        return true;
    }

    /** 只转移一份产权：取失败者持有的第一份。 */
    public boolean transferOne(ResourceLocation id, UUID from, UUID to) {
        DimensionConquest world = dimension(id);
        UUID origin = null;
        for (Map.Entry<UUID, UUID> entry : world.units().entrySet()) {
            if (entry.getValue().equals(from)) { origin = entry.getKey(); break; }
        }
        return origin != null && transfer(id, origin, from, to);
    }

    /**
     * 一次性替代献祭：用一份幻化成果替代对原维度的永久献祭。
     *
     * <p>只消费成果并生成不可变凭据；<b>不写原维度的缺失记录</b>，其阶段、产权与缺失集合不变。
     * 共同拥有的幻化世界必须取得全体共有人的明确同意（{@code authorized} 需覆盖全部产权人）。
     * 同一订单重复调用返回同一凭据，不重复消费。</p>
     *
     * @return 订单凭据；成果不存在、尚未凝结、已被消费、目标部分不匹配或共有人未全部同意时为 {@code null}。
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

    /**
     * 主动提取：从该世界剩余储量提前取出一批指定材料，按地点唯一结算。
     *
     * <p>与扫荡、首胜共用同一余额；同一地点重复调用不重复发奖，重载不刷新。</p>
     *
     * @return 实际交付量；地点已结算、来源不匹配或储量耗尽时为 0。
     */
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

    /** 首胜由战斗结算调用；重放与新核心永远不增发该档奖励。 */
    public boolean victory(ResourceLocation id, int stage, Collection<UUID> participants) {
        DimensionConquest dimension = dimension(id);
        if (stage < 1 || stage > 6 || stage > dimension.stage + 1 || participants.isEmpty()) return false;
        settle(dimension);
        if (stage == 1) {
            for (UUID participant : participants) {
                if (dimension.units.putIfAbsent(participant, participant) == null) dimension.ownershipVersion++;
                dimension.lastSeen.put(participant, clock);
                if (dimension.heldUnits(participant) > 0) dimension.activeOwners.add(participant);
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

    /** 调用者已校验材料和受益实例；记录冻结的目标集合与事务身份。 */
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
        ListTag channelTags = new ListTag();
        channels.forEach((owner, world) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner); entry.putString("World", world.toString());
            channelTags.add(entry);
        });
        tag.put("ExtractChannels", channelTags);
        ListTag pullTags = new ListTag();
        pulls.forEach((owner, pull) -> {
            CompoundTag entry = pull.save(); entry.putUUID("Owner", owner); pullTags.add(entry);
        });
        tag.put("ExtractPulls", pullTags);
        tag.putLong("OfflineTicks", offlineTicks);
        tag.putLong("OfflineWindows", offlineWindows);
        tag.putLong("OfflineClosed", offlineClosed);
        tag.putLong("OfflineSince", offlineSince);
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
            data.dimensions.put(dimension.dimension(), dimension);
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
            Set<String> modes = new java.util.LinkedHashSet<>();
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
        for (Tag value : tag.getList("ExtractChannels", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            data.channels.put(entry.getUUID("Owner"), ResourceLocation.parse(entry.getString("World")));
        }
        for (Tag value : tag.getList("ExtractPulls", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            data.pulls.put(entry.getUUID("Owner"), Pull.load(entry));
        }
        data.offlineTicks = tag.getLong("OfflineTicks");
        data.offlineWindows = tag.getLong("OfflineWindows");
        data.offlineClosed = tag.getLong("OfflineClosed");
        data.offlineSince = tag.contains("OfflineSince") ? tag.getLong("OfflineSince") : -1L;
        return data;
    }
}
