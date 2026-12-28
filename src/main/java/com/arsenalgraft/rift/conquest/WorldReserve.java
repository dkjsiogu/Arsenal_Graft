package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.math.BigInteger;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一个来源世界的有限可抽取储量，按共享原料池（{@link ConquestCatalog.Category}）分组。
 *
 * <p>恒等式：{@code 初始 = 剩余 + 已交付 + 永久失效}。扫荡（持续产能）、首胜与主动提取
 * 都从同一余额扣除；加工形态、流体桶与活体掉落共享同一个池，不能各领一份同源储量。</p>
 *
 * <p>储量只在世界登记时确定一次；晋级、搬核、重新登录、切换加工模式都不重置。</p>
 */
public final class WorldReserve {
    /** 按该维度全体 S6 产线满负荷运行 384 分钟估算，保留原单产线最低储量。 */
    public static final long MINUTES_AT_FIRST_RATE = 384L;

    /** 单个池的有限储量。 */
    public static final class Pool {
        private long initial;
        private long delivered;
        private long voided;

        public long initial() { return initial; }
        public long delivered() { return delivered; }
        public long voided() { return voided; }
        public long remaining() { return Math.max(0L, initial - delivered - voided); }
        public boolean exhausted() { return remaining() == 0L; }

        /** 恒等式左侧：剩余 + 已交付 + 永久失效，必须等于初始。 */
        public long conserved() { return Math.addExact(Math.addExact(remaining(), delivered), voided); }

        /** 登记或明确追加储量。恒等式两侧同时抬升，不改变已交付量。 */
        public void grant(long amount) {
            if (amount > 0) initial = Math.addExact(initial, amount);
        }

        /** 从剩余里取出至多 amount 并记入已交付；返回实际取出量。 */
        public long take(long amount) {
            if (amount <= 0) return 0L;
            long actual = Math.min(amount, remaining());
            delivered = Math.addExact(delivered, actual);
            return actual;
        }

        /** 永久失效：不交付但离开可抽取余额，恒等式仍然成立。 */
        public long voidAmount(long amount) {
            if (amount <= 0) return 0L;
            long actual = Math.min(amount, remaining());
            voided = Math.addExact(voided, actual);
            return actual;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Initial", initial);
            tag.putLong("Delivered", delivered);
            tag.putLong("Voided", voided);
            return tag;
        }

        static Pool load(CompoundTag tag) {
            Pool pool = new Pool();
            pool.initial = tag.getLong("Initial");
            pool.delivered = tag.getLong("Delivered");
            pool.voided = tag.getLong("Voided");
            if (pool.initial < 0 || pool.delivered < 0 || pool.voided < 0) {
                throw new IllegalArgumentException("Invalid world reserve");
            }
            return pool;
        }
    }

    private final Map<String, Pool> pools = new LinkedHashMap<>();
    private boolean sizedBySources;

    public Pool pool(ConquestCatalog.Category category) {
        return pools.computeIfAbsent(category.name(), key -> new Pool());
    }

    public Map<String, Pool> pools() { return Collections.unmodifiableMap(pools); }

    boolean exhausted(ConquestCatalog.Category category) {
        Pool pool = pools.get(category.name());
        return pool != null && pool.initial() > 0 && pool.exhausted();
    }

    /** 读档时合并已保存的池；同名池整体替换，不叠加初始储量。 */
    public void merge(WorldReserve other) {
        pools.putAll(other.pools);
        sizedBySources = other.sizedBySources;
    }

    /** 旧存档只补足初始容量差额，保留交付、失效、额外授权和产权记录。 */
    void sizeForSources(List<ConquestCatalog.Source> sources) {
        if (sizedBySources || sources.isEmpty()) return;
        var totals = new EnumMap<ConquestCatalog.Category, ResourceAccount.Balance>(ConquestCatalog.Category.class);
        for (var source : sources) {
            var category = source.category();
            var amount = BigInteger.valueOf(source.effectiveSourceRateEighths(6))
                    .multiply(BigInteger.valueOf(MINUTES_AT_FIRST_RATE))
                    .multiply(BigInteger.valueOf(source.numerator()));
            var divisor = BigInteger.valueOf(8L * category.timeDivisor() * source.denominator());
            var total = totals.getOrDefault(category, ResourceAccount.Balance.ZERO);
            totals.put(category, total.add(amount, divisor));
        }
        totals.forEach((category, total) -> {
            long required = total.numerator().signum() == 0 ? total.whole() : Math.incrementExact(total.whole());
            long capacity = Math.max(initialFor(category), required);
            Pool pool = pool(category);
            pool.grant(capacity - pool.initial());
        });
        sizedBySources = true;
    }

    /** 单个资源池没有来源目录时使用原有最低储量。 */
    public void register(ConquestCatalog.Category category) {
        Pool pool = pool(category);
        if (pool.initial() == 0L) pool.grant(initialFor(category));
    }

    /** 确保该池已登记并返回它。 */
    public Pool ensure(ConquestCatalog.Category category) {
        Pool pool = pool(category);
        if (pool.initial() == 0L) register(category);
        return pool;
    }

    public static long initialFor(ConquestCatalog.Category category) {
        long eighths = category.effectiveRateEighths(6);
        return Math.multiplyExact(eighths, MINUTES_AT_FIRST_RATE / 8L);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        pools.forEach((id, pool) -> {
            CompoundTag entry = pool.save();
            entry.putString("Pool", id);
            entries.add(entry);
        });
        tag.put("Pools", entries);
        tag.putBoolean("SizedBySources", sizedBySources);
        return tag;
    }

    public static WorldReserve load(CompoundTag tag) {
        WorldReserve reserve = new WorldReserve();
        reserve.sizedBySources = tag.getBoolean("SizedBySources");
        ListTag entries = tag.getList("Pools", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            reserve.pools.put(entry.getString("Pool"), Pool.load(entry));
        }
        return reserve;
    }
}
