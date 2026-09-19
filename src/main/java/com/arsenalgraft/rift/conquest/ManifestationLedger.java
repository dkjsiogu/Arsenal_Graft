package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 幻化成果账本：世界凝结 → 成果 → 一次性替代献祭消费。
 *
 * <p>阶段：{@code 可活动世界 → 已凝结成果（世界禁止进入与产出）→ 为订单保留 → 已消费}。</p>
 *
 * <p>断点恢复要求：同一世界只产生一份成果（重复凝结返回同一 ID）；同一订单只结算一次，
 * 重复请求返回同一凭据而不重复发放收益。凭据是不可变的，物品外观只展示身份，
 * 复制物品 NBT 不产生第二份权利。</p>
 */
public final class ManifestationLedger {
    /** 凭据记录的规则版本；规则改动后旧凭据仍按其版本解释。 */
    public static final int RULE_VERSION = 1;

    /** 一份已凝结的幻化成果。 */
    public static final class Result {
        private final UUID id;
        private final ResourceLocation realm;
        private final String part;
        private final UUID owner;
        private UUID consumedBy;

        Result(UUID id, ResourceLocation realm, String part, UUID owner) {
            this.id = id;
            this.realm = realm;
            this.part = part;
            this.owner = owner;
        }

        public UUID id() { return id; }
        public ResourceLocation realm() { return realm; }
        public String part() { return part; }
        public UUID owner() { return owner; }
        public boolean consumed() { return consumedBy != null; }
        public UUID consumedBy() { return consumedBy; }
    }

    /** 一次消费生成的不可变订单凭据。 */
    public static final class Receipt {
        private final UUID order;
        private final UUID result;
        private final ResourceLocation realm;
        private final String part;
        private final UUID beneficiary;
        private final UUID instance;
        private final long clock;
        private final int ruleVersion;

        Receipt(UUID order, Result source, UUID beneficiary, UUID instance, long clock) {
            this.order = order;
            this.result = source.id;
            this.realm = source.realm;
            this.part = source.part;
            this.beneficiary = beneficiary;
            this.instance = instance;
            this.clock = clock;
            this.ruleVersion = RULE_VERSION;
        }

        public UUID order() { return order; }
        public UUID result() { return result; }
        public ResourceLocation realm() { return realm; }
        public String part() { return part; }
        public UUID beneficiary() { return beneficiary; }
        public UUID instance() { return instance; }
        public long clock() { return clock; }
        public int ruleVersion() { return ruleVersion; }
    }

    private final Map<UUID, Result> results = new LinkedHashMap<>();
    private final Map<ResourceLocation, UUID> byRealm = new LinkedHashMap<>();
    private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();

    public Collection<Result> results() { return Collections.unmodifiableCollection(results.values()); }
    public Collection<Receipt> receipts() { return Collections.unmodifiableCollection(receipts.values()); }
    public Result result(UUID id) { return results.get(id); }
    public Receipt receipt(UUID order) { return receipts.get(order); }

    /** 该世界是否已凝结（凝结后不得进入，也不再产出）。 */
    public boolean condensed(ResourceLocation realm) { return byRealm.containsKey(realm); }

    public Result resultFor(ResourceLocation realm) {
        UUID id = byRealm.get(realm);
        return id == null ? null : results.get(id);
    }

    /** 凝结一份成果；同一世界重复凝结返回同一份，不产生第二份权利。 */
    public Result condense(ResourceLocation realm, String part, UUID owner) {
        Result existing = resultFor(realm);
        if (existing != null) return existing;
        Result created = new Result(UUID.randomUUID(), realm, part, owner);
        results.put(created.id, created);
        byRealm.put(realm, created.id);
        return created;
    }

    /**
     * 消费一份成果并生成不可变凭据。
     *
     * <p>同一订单重复调用（含断点恢复后的重试）返回同一凭据，不再重复消费；
     * 成果已消耗、目标部分不匹配或成果不存在时返回 {@code null}。</p>
     */
    public Receipt consume(UUID order, UUID resultId, String part, UUID beneficiary, UUID instance, long clock) {
        Receipt existing = receipts.get(order);
        if (existing != null) return existing;
        Result source = results.get(resultId);
        if (source == null || source.consumed() || !source.part.equals(part)) return null;
        Receipt receipt = new Receipt(order, source, beneficiary, instance, clock);
        source.consumedBy = order;
        receipts.put(order, receipt);
        return receipt;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        results.forEach((id, result) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", result.id);
            entry.putString("Realm", result.realm.toString());
            entry.putString("Part", result.part);
            entry.putUUID("Owner", result.owner);
            if (result.consumedBy != null) entry.putUUID("ConsumedBy", result.consumedBy);
            list.add(entry);
        });
        tag.put("Results", list);
        ListTag orders = new ListTag();
        receipts.forEach((order, receipt) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Order", receipt.order);
            entry.putUUID("Result", receipt.result);
            entry.putUUID("Beneficiary", receipt.beneficiary);
            entry.putUUID("Instance", receipt.instance);
            entry.putLong("Clock", receipt.clock);
            entry.putInt("RuleVersion", receipt.ruleVersion);
            orders.add(entry);
        });
        tag.put("Receipts", orders);
        return tag;
    }

    public static ManifestationLedger load(CompoundTag tag) {
        ManifestationLedger ledger = new ManifestationLedger();
        ListTag list = tag.getList("Results", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Result result = new Result(entry.getUUID("Id"),
                    ResourceLocation.parse(entry.getString("Realm")),
                    entry.getString("Part"), entry.getUUID("Owner"));
            if (entry.contains("ConsumedBy")) result.consumedBy = entry.getUUID("ConsumedBy");
            ledger.results.put(result.id, result);
            ledger.byRealm.put(result.realm, result.id);
        }
        ListTag orders = tag.getList("Receipts", Tag.TAG_COMPOUND);
        for (int i = 0; i < orders.size(); i++) {
            CompoundTag entry = orders.getCompound(i);
            UUID order = entry.getUUID("Order");
            Result source = ledger.results.get(entry.getUUID("Result"));
            if (source == null) continue;
            Receipt receipt = new Receipt(order, source, entry.getUUID("Beneficiary"),
                    entry.getUUID("Instance"), entry.getLong("Clock"));
            ledger.receipts.put(order, receipt);
        }
        return ledger;
    }
}
