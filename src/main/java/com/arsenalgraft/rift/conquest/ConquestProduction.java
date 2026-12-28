package com.arsenalgraft.rift.conquest;

import net.minecraft.resources.ResourceLocation;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 维度产能的分数累积与储量池等比例分配计算。
 *
 * <p>先在账户副本上完成全部大整数分数累加并汇总各储量池总需求与期初余额，
 * 再统一按期初余额等比例分配并按序补发取整余量后扣池落账——避免靠前资源克扣靠后资源，也保证算术溢出不污染原账户。</p>
 */
final class ConquestProduction {
    private ConquestProduction() {
    }

    private static final class Credit {
        final UUID owner;
        final ResourceLocation resource;
        final ConquestCatalog.Category category;
        final ResourceAccount.Balance before;
        ResourceAccount.Balance running;
        long wanted;
        long grant;

        Credit(UUID owner, ResourceLocation resource, ConquestCatalog.Category category,
               ResourceAccount.Balance before) {
            this.owner = owner;
            this.resource = resource;
            this.category = category;
            this.before = before;
            this.running = before;
        }
    }

    static Map<UUID, ResourceAccount> creditProduction(ConquestSavedData data, DimensionConquest dimension,
                                                      int stage, long ticks) {
        int total = dimension.activeUnits();
        if (stage == 0 || total == 0 || ticks == 0) return Map.of();
        if (dimension.condensed()) return Map.of();
        Map<UUID, ResourceAccount> working = new LinkedHashMap<>();
        for (UUID owner : dimension.activeOwners) {
            if (dimension.heldUnits(owner) > 0) working.put(owner, data.account(owner).copy());
        }
        if (working.isEmpty()) return Map.of();
        dimension.registerReserves();

        Map<String, Credit> credits = new LinkedHashMap<>();
        for (Map.Entry<UUID, ResourceAccount> entry : working.entrySet()) {
            UUID owner = entry.getKey();
            ResourceAccount account = entry.getValue();
            int held = dimension.heldUnits(owner);
            for (ConquestCatalog.Source source : dimension.sources()) {
                if (dimension.exhausted(source)) continue;
                if (!source.species().isEmpty()
                        && source.living() != data.livingMode(owner, dimension.dimension(), source.species())) continue;
                long rate = source.rateEighths(stage, dimension.losses(), dimension.seededSamples());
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
        Map<String, Long> initial = new LinkedHashMap<>();
        for (Credit credit : credits.values()) {
            String category = credit.category.name();
            credit.wanted = credit.running.whole() - credit.before.whole();
            demand.merge(category, credit.wanted, Math::addExact);
            initial.computeIfAbsent(category, key -> dimension.reserve().ensure(credit.category).remaining());
        }
        Map<String, Long> unallocated = new LinkedHashMap<>(initial);
        for (Credit credit : credits.values()) {
            String category = credit.category.name();
            long need = demand.get(category);
            long available = initial.get(category);
            credit.grant = need <= available ? credit.wanted
                    : BigInteger.valueOf(credit.wanted).multiply(BigInteger.valueOf(available))
                            .divide(BigInteger.valueOf(need)).longValueExact();
            unallocated.put(category, unallocated.get(category) - credit.grant);
        }
        for (Credit credit : credits.values()) {
            String category = credit.category.name();
            long left = unallocated.get(category);
            if (credit.grant < credit.wanted && left > 0) {
                credit.grant++;
                unallocated.put(category, left - 1);
            }
            long taken = dimension.reserve().pool(credit.category).take(credit.grant);
            working.get(credit.owner).setBalance(credit.resource, new ResourceAccount.Balance(
                    credit.before.whole() + taken, credit.running.numerator(), credit.running.denominator()));
        }
        return working;
    }
}
