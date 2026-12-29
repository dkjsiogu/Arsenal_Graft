package com.arsenalgraft.progression;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 主世界前两档的个人记录。试制、首胜回投和 S2 突破互不消耗，换装和重放也不重置。 */
public record OpeningJourney(int discoveries, String prototype, boolean won, String reinvested,
                             boolean s2Won, String s2Reward, String support, int samples) {
    public static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    public static final OpeningJourney EMPTY = new OpeningJourney(0, "", false, "", false, "", "", 0);
    public static final int REQUIRED = 2;
    public static final int SAMPLE_GOAL = 2;
    public static final String KEY = "OpeningJourney";

    public enum Discovery {
        ORE(1), DIVE(2), LAND(4), HARVEST(8), COMBAT(16);
        private final int bit;

        Discovery(int bit) { this.bit = bit; }
        public String key() { return "opening.arsenalgraft.discovery." + name().toLowerCase(Locale.ROOT); }
    }

    public enum Offer { PROTOTYPE, REINVEST, SUPPORT, S2 }

    public record Cost(List<TemplateRequirement> materials, int chips) {
        public Cost { materials = List.copyOf(materials); }
    }

    public static final Cost REINVEST_COST = stock(16);
    public static final Cost SUPPORT_COST = stock(8);
    // 个人胜利就是凭据。即使首批产能已经分给其他人，参战者也能拿到自己的突破。
    public static final Cost S2_COST = new Cost(List.of(), 0);

    private static Cost stock(int ingots) {
        return new Cost(List.of(new TemplateRequirement(ResourceLocation.withDefaultNamespace("iron_ingot"), ingots),
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("copper_ingot"), ingots),
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("coal"), ingots / 2)), 0);
    }

    public static Cost cost(Offer offer, List<TemplateRequirement> normal) {
        if (offer == Offer.REINVEST) return REINVEST_COST;
        if (offer == Offer.SUPPORT) return SUPPORT_COST;
        if (offer == Offer.S2) return S2_COST;
        return new Cost(normal.stream().map(TemplateRequirement::itemId).distinct()
                .map(id -> new TemplateRequirement(id, 1)).toList(), 1);
    }

    public static boolean eligible(ResourceLocation template, BodyStage stage) {
        return (stage == BodyStage.EARLY || stage == BodyStage.MID)
                && GraftTier.requiredFor(template, stage, 1) == GraftTier.BASIC;
    }

    public static boolean canPrototype(ResourceLocation template, BodyStage stage) {
        return stage == BodyStage.MID && eligible(template, stage);
    }

    /** 目录、服务端新装与回投升级使用同一许可范围，常规工坊另按实际配方结算。 */
    public static boolean accepts(Offer offer, ResourceLocation id, ModificationBodyProfile body) {
        return switch (offer) {
            case PROTOTYPE, S2 -> canPrototype(id, body.stage());
            case REINVEST -> eligible(id, body.stage());
            case SUPPORT -> eligible(id, body.stage()) && body.role() != BodyOrganRole.ACTUATOR;
        };
    }

    /** 服务器按现有定标账本填充，世界共享样本，领取次数按人保存。 */
    public OpeningJourney withSamples(int distinct) {
        int count = Math.clamp(distinct, 0, SAMPLE_GOAL);
        return count == samples ? this : new OpeningJourney(discoveries, prototype, won, reinvested,
                s2Won, s2Reward, support, count);
    }

    public boolean seen(Discovery discovery) { return (discoveries & discovery.bit) != 0; }
    public int count() { return Integer.bitCount(discoveries); }
    public boolean graduated() { return !reinvested.isEmpty(); }
    public boolean s2Graduated() { return !s2Reward.isEmpty(); }
    public boolean researching() { return count() < REQUIRED && prototype.isEmpty(); }

    public boolean available(Offer offer) {
        return switch (offer) {
            case PROTOTYPE -> count() >= REQUIRED && prototype.isEmpty();
            case REINVEST -> won && !graduated();
            case SUPPORT -> won && samples >= SAMPLE_GOAL && support.isEmpty();
            case S2 -> s2Won && !s2Graduated();
        };
    }

    /** 建议可以跳步。已经展开核心的玩家不用折返找武器，回投必须有独立的成功订单。 */
    public int objective(boolean chip, boolean implanted, boolean seed, boolean built, boolean legacy) {
        if (s2Graduated()) return -1;
        if (s2Won) return 8;
        if (graduated()) return 7;
        if (legacy) return -1;
        if (won) return 6;
        if (built) return 5;
        if (!implanted && !chip && !seed && discoveries == 0) return 0;
        if (!implanted && discoveries == 0) return 1;
        if (seed) return 4;
        if (researching()) return 2;
        return 3;
    }

    public OpeningJourney discover(Discovery discovery) {
        if (!researching() || seen(discovery)) return this;
        return new OpeningJourney(discoveries | discovery.bit, prototype, won, reinvested, s2Won, s2Reward, support, samples);
    }

    public OpeningJourney victory() {
        return won ? this : new OpeningJourney(discoveries, prototype, true, reinvested, s2Won, s2Reward, support, samples);
    }

    public OpeningJourney redeem(Offer offer, ResourceLocation template) {
        if (!available(offer)) return this;
        String id = Objects.requireNonNull(template).toString();
        return switch (offer) {
            case PROTOTYPE -> new OpeningJourney(discoveries, id, won, reinvested, s2Won, s2Reward, support, samples);
            case REINVEST -> new OpeningJourney(discoveries, prototype, true, id, s2Won, s2Reward, support, samples);
            case SUPPORT -> new OpeningJourney(discoveries, prototype, won, reinvested, s2Won, s2Reward, id, samples);
            case S2 -> new OpeningJourney(discoveries, prototype, won, reinvested, s2Won, id, support, samples);
        };
    }

    public OpeningJourney s2Victory() {
        return s2Victory(won);
    }

    /** 老存档的 S1 资格由镇守账本证明。补记本次 S2 时不能补发已经过期的 S1 订单。 */
    public OpeningJourney s2Victory(boolean qualified) {
        if (!qualified) return this;
        return s2Won ? this : new OpeningJourney(discoveries, prototype, won, reinvested, true, s2Reward, support, samples);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putInt("Discoveries", discoveries);
        tag.putString("Prototype", prototype);
        tag.putBoolean("Won", won);
        tag.putString("Reinvested", reinvested);
        tag.putBoolean("S2Won", s2Won);
        tag.putString("S2Reward", s2Reward);
        tag.putString("Support", support);
        tag.putInt("Samples", samples);
        return tag;
    }

    public static OpeningJourney load(CompoundTag tag) {
        int known = 0;
        for (Discovery discovery : Discovery.values()) known |= discovery.bit;
        return new OpeningJourney(tag.getInt("Discoveries") & known, tag.getString("Prototype"),
                tag.getBoolean("Won"), tag.getString("Reinvested"),
                tag.getBoolean("S2Won"), tag.getString("S2Reward"),
                tag.getString("Support"), Math.clamp(tag.getInt("Samples"), 0, SAMPLE_GOAL));
    }
}
