package com.arsenalgraft.api;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyStage;
import net.minecraft.world.item.Item;

import javax.annotation.Nonnull;

/**
 * 移植芯片品级——横向推进的阀门。
 *
 * <p>在此之前 130 个改造的唯一安装门槛是"凑够芯片数 + 材料 + 槽位"，
 * {@code stage}（early/mid/late/endgame）只被器官行为当契约标签用，
 * 对进度完全不承重：开局凑够材料就能装终局改造。</p>
 *
 * <p>品级制把纵向主环接到了横向推进上。原本的主环
 * （{@code 合成 graft → 装改造 → 镇守仪式 → echo_shard → graft_resonant}）
 * 终点是"更多同样的芯片"（配方产出 graft×6），属于产量升级；现在
 * {@code graft_resonant} 是<b>品级</b>升级，是打开 late 内容的钥匙。
 * 于是"打完仪式"这件事第一次真正改变了你能装什么。</p>
 *
 * <p>阶梯刻意只有三级而不是四级：early 与 mid 共用基础芯片。前期就分级会让
 * 玩家在还没理解系统时先撞三道墙，而 mid 段（61 个改造，占全部的 47%）
 * 正是构筑体验最丰富的地方，不该被门槛切碎。</p>
 */
public enum GraftTier {

    /** 基础移植芯片:铜铁红石可造,覆盖 early 与 mid。 */
    BASIC("graft"),
    /** 共鸣移植芯片:需要镇守仪式产出的 echo_shard,覆盖 late。 */
    RESONANT("graft_resonant"),
    /** 公理移植芯片:终局材料,覆盖 endgame。 */
    AXIOM("graft_axiom");

    private final String itemName;

    GraftTier(String itemName) {
        this.itemName = itemName;
    }

    public String itemName() {
        return itemName;
    }

    /** 玩家可见的翻译键。 */
    public String translationKey() {
        return "item.arsenalgraft." + itemName;
    }

    /** 安装某阶段的改造所需的芯片品级。 */
    @Nonnull
    public static GraftTier requiredFor(@Nonnull BodyStage stage) {
        return switch (stage) {
            case EARLY, MID -> BASIC;
            case LATE -> RESONANT;
            case ENDGAME -> AXIOM;
        };
    }

    /** 可持续升级的动力、兵器和基因器官随目标等级推进芯片品级。 */
    public static GraftTier requiredFor(net.minecraft.resources.ResourceLocation template, BodyStage stage, int level) {
        if (template.getNamespace().equals(ArsenalGraft.MODID) && switch (template.getPath()) {
            case "aether_phase_engine", "focused_beam_cannon", "shoulder_missile_pod",
                    "high_density_musculature", "inertial_control", "cellular_reconstruction",
                    "cataclysm_conduit", "gravitic_lattice", "arcane_incarnation" -> true;
            default -> false;
        }) {
            return level <= 2 ? BASIC : level == 3 ? RESONANT : AXIOM;
        }
        return requiredFor(stage);
    }

    public static GraftTier requiredFor(ModificationTemplate template, int level) {
        return requiredFor(template.getId(), template.getBodyProfile().stage(), level);
    }

    /** 该品级对应的物品。 */
    @Nonnull
    public Item item() {
        return switch (this) {
            case BASIC -> ArsenalGraft.GRAFT.get();
            case RESONANT -> ArsenalGraft.GRAFT_RESONANT.get();
            case AXIOM -> ArsenalGraft.GRAFT_AXIOM.get();
        };
    }

    /**
     * 高品级能否顶替低品级。
     *
     * <p>返回 true——公理芯片能装任何东西。反过来不行。若不允许顶替,玩家会被迫
     * 同时囤三种芯片，且升级到高品级后反而装不了低阶改造，这是纯粹的负担。</p>
     */
    public boolean satisfies(@Nonnull GraftTier required) {
        return this.ordinal() >= required.ordinal();
    }

    /**
     * 数出一批物品栏里能满足该门槛的芯片总数(高品级顶替低品级)。
     *
     * <p>放在这里而不是各调用点各写一遍:玩家安装、宿主安装、升级、工坊界面显示
     * 一共四条路径都要这个语义,写四遍必然漂移——而漂移的表现是"界面说能装、
     * 服务端说不行",或者更糟的"界面禁用按钮、其实装得起"。</p>
     */
    public static int countUsable(@Nonnull java.util.List<net.minecraft.world.item.ItemStack> items,
                                  @Nonnull GraftTier required) {
        int total = 0;
        for (net.minecraft.world.item.ItemStack stack : items) {
            for (GraftTier tier : values()) {
                if (tier.satisfies(required) && stack.is(tier.item())) {
                    total += stack.getCount();
                    break;
                }
            }
        }
        return total;
    }

    /**
     * 从一批物品栏里扣芯片,<b>从低品级往高品级扣</b>。
     *
     * <p>顺序不是随意的:反过来会把稀有的公理芯片先花在低阶改造上,
     * 玩家事后才发现装不了终局内容。</p>
     */
    public static void consumeUsable(@Nonnull java.util.List<net.minecraft.world.item.ItemStack> items,
                                     @Nonnull GraftTier required, int amount) {
        int remaining = amount;
        for (GraftTier tier : values()) {
            if (remaining <= 0) {
                return;
            }
            if (!tier.satisfies(required)) {
                continue;
            }
            for (net.minecraft.world.item.ItemStack stack : items) {
                if (remaining <= 0) {
                    break;
                }
                if (stack.is(tier.item())) {
                    int take = Math.min(stack.getCount(), remaining);
                    stack.shrink(take);
                    remaining -= take;
                }
            }
        }
    }
}
