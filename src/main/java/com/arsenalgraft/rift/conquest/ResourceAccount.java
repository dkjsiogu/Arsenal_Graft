package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.math.BigInteger;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 个人裂隙库存。整数可消费，分产余数永久归原账户。 */
public final class ResourceAccount {
    private final Map<ResourceLocation, Balance> balances = new LinkedHashMap<>();

    public long count(ResourceLocation item) {
        return balances.getOrDefault(item, Balance.ZERO).whole();
    }

    public Map<ResourceLocation, Balance> balances() {
        return Collections.unmodifiableMap(balances);
    }

    public ResourceAccount copy() {
        ResourceAccount copy = new ResourceAccount();
        copy.balances.putAll(balances);
        return copy;
    }

    /** 加算成功前不改写余额；溢出由调用者保留原结算时段。 */
    public void credit(ResourceLocation item, long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative credit");
        Balance old = balances.getOrDefault(item, Balance.ZERO);
        balances.put(item, new Balance(Math.addExact(old.whole(), amount), old.numerator(), old.denominator()));
    }

    public void creditFraction(ResourceLocation item, BigInteger numerator, BigInteger denominator) {
        balances.put(item, balances.getOrDefault(item, Balance.ZERO).add(numerator, denominator));
    }

    /** 直接写入余额：储量封顶后按授权量落账，同时保留分数尾量。 */
    public void setBalance(ResourceLocation item, Balance balance) {
        balances.put(item, balance);
    }

    /** 储量不足时回退未获授权交付的整份；分产余数保留，不制造也不销毁资源。 */
    public void debitWhole(ResourceLocation item, long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative debit");
        if (amount == 0) return;
        Balance old = balances.getOrDefault(item, Balance.ZERO);
        long next = old.whole() - amount;
        if (next < 0) throw new IllegalStateException("Debit exceeds credited balance");
        balances.put(item, new Balance(next, old.numerator(), old.denominator()));
    }

    public boolean canPay(Map<ResourceLocation, Long> costs) {
        return costs.entrySet().stream().allMatch(entry -> entry.getValue() >= 0
                && count(entry.getKey()) >= entry.getValue());
    }

    /** 整单检查后一次扣费，失败无任何变化。 */
    public boolean pay(Map<ResourceLocation, Long> costs) {
        if (!canPay(costs)) return false;
        costs.forEach((item, cost) -> {
            Balance old = balances.getOrDefault(item, Balance.ZERO);
            balances.put(item, new Balance(old.whole() - cost, old.numerator(), old.denominator()));
        });
        return true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        balances.forEach((id, balance) -> {
            if (balance.whole() == 0 && balance.numerator().signum() == 0) return;
            CompoundTag entry = new CompoundTag();
            entry.putString("Item", id.toString());
            entry.putLong("Count", balance.whole());
            entry.putString("Remainder", balance.numerator().toString());
            entry.putString("Divisor", balance.denominator().toString());
            entries.add(entry);
        });
        tag.put("Balances", entries);
        return tag;
    }

    public static ResourceAccount load(CompoundTag tag) {
        ResourceAccount account = new ResourceAccount();
        ListTag entries = tag.getList("Balances", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            account.balances.put(ResourceLocation.parse(entry.getString("Item")), new Balance(
                    entry.getLong("Count"), new BigInteger(entry.getString("Remainder")),
                    new BigInteger(entry.getString("Divisor"))));
        }
        return account;
    }

    public record Balance(long whole, BigInteger numerator, BigInteger denominator) {
        public static final Balance ZERO = new Balance(0, BigInteger.ZERO, BigInteger.ONE);

        public Balance {
            if (whole < 0 || numerator.signum() < 0 || denominator.signum() <= 0
                    || numerator.compareTo(denominator) >= 0) {
                throw new IllegalArgumentException("Invalid resource balance");
            }
        }

        public Balance add(BigInteger amount, BigInteger divisor) {
            if (amount.signum() < 0 || divisor.signum() <= 0) {
                throw new IllegalArgumentException("Invalid fractional credit");
            }
            BigInteger sum = numerator.multiply(divisor).add(amount.multiply(denominator));
            BigInteger common = denominator.multiply(divisor);
            BigInteger[] split = sum.divideAndRemainder(common);
            long next = Math.addExact(whole, split[0].longValueExact());
            BigInteger gcd = split[1].gcd(common);
            return new Balance(next, split[1].divide(gcd), common.divide(gcd));
        }
    }
}
