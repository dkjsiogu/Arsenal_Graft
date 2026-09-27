package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashMap;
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
    /**
     * 每个池的初始储量 = 该池最高档（S6）有效速率（八分之一份/分钟）× 本常数 ÷ 8，
     * 即最高档满份额满产权下恰好 {@code 本常数} 分钟取空。取值依据见仓库的《有限储量调优》记录：
     * 九次终局献祭各需完整 S6 产能 128 分钟，共 1152 分钟，384 = 1152 ÷ 3，让一份世界的储量
     * 正好承担终局账单的三分之一，开拓新世界仍是资源出路，同时低档世界（S4 约 17 天、S3 约 137 天）
     * 不会在拿到造界能力前被误抽空。按最高档取尺寸是为了不软锁：按首档取尺寸会让高阶世界在几秒内耗尽。
     */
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

    public Pool pool(ConquestCatalog.Category category) {
        return pools.computeIfAbsent(category.name(), key -> new Pool());
    }

    public Map<String, Pool> pools() { return Collections.unmodifiableMap(pools); }

    /** 读档时合并已保存的池；同名池整体替换，不叠加初始储量。 */
    public void merge(WorldReserve other) {
        pools.putAll(other.pools);
    }

    /** 登记世界时按池的最高档速率确定初始储量；幂等，重复调用不叠加。 */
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
        return tag;
    }

    public static WorldReserve load(CompoundTag tag) {
        WorldReserve reserve = new WorldReserve();
        ListTag entries = tag.getList("Pools", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            reserve.pools.put(entry.getString("Pool"), Pool.load(entry));
        }
        return reserve;
    }
}
