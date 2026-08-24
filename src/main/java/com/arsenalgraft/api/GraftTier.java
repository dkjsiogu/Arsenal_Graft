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
}
