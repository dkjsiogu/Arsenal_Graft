package com.arsenalgraft.rift.conquest;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 三维度本土生态抵抗谱系：按维度与 S1–S6 阶段递进选派本土生灵、怪物、地貌凝结物与终局世界脊梁，
 * 并与【世界献祭（losses）】实时联动——已被献祭的物种或法则将永久从该世界的抵抗序列中缺席。
 */
public final class DimensionalEcology {

    public enum Kind {
        OVERWORLD,
        NETHER,
        END,
        CUSTOM
    }

    public enum BlockerFlavor {
        ROOT_TUMOR("conquest.arsenalgraft.blocker.root_tumor", 0x4cd97b, 0x9ef0b8),
        GEODE_CLUSTER("conquest.arsenalgraft.blocker.geode_cluster", 0xb57cff, 0xe0c3ff),
        SCULK_SHRIEKER_NODE("conquest.arsenalgraft.blocker.sculk_node", 0x19c4c9, 0x7df9ff),
        MAGMA_VENT("conquest.arsenalgraft.blocker.magma_vent", 0xff5522, 0xffaa44),
        SOUL_TOTEM("conquest.arsenalgraft.blocker.soul_totem", 0x47d1e8, 0x9beeff),
        OBSIDIAN_VOID_CRYSTAL("conquest.arsenalgraft.blocker.void_crystal", 0xd966ff, 0xff99ee);

        private final String nameKey;
        private final int beamColor;
        private final int pillarColor;

        BlockerFlavor(String nameKey, int beamColor, int pillarColor) {
            this.nameKey = nameKey;
            this.beamColor = beamColor;
            this.pillarColor = pillarColor;
        }

        public String nameKey() { return nameKey; }
        public int beamColor() { return beamColor; }
        public int pillarColor() { return pillarColor; }
    }

    private DimensionalEcology() {}

    public static Kind kindOf(ResourceLocation dimensionSource) {
        if (dimensionSource == null) return Kind.OVERWORLD;
        String path = dimensionSource.getPath();
        if (path.contains("the_nether") || path.equals("nether")) return Kind.NETHER;
        if (path.contains("the_end") || path.equals("end")) return Kind.END;
        if (path.contains("overworld")) return Kind.OVERWORLD;
        return Kind.CUSTOM;
    }

    /**
     * 按维度与 S1–S6 地层深度返回该阶段出战的本土生灵与怪物梯队。
     * 主世界在 S1–S2 调动原野/森林生灵与村落铁傀儡同地表怪物并肩护世，S3–S4 切入矿脉洞穴与深暗之域，S5–S6 万灵联军总反扑。
     */
    public static List<EntityType<?>> stageRoster(Kind kind, int rawStage, Set<String> losses,
                                                  boolean raining, List<EntityType<?>> fallbackPool) {
        int stage = Math.clamp(rawStage, 1, 6);
        Set<String> safeLosses = losses == null ? Set.of() : losses;
        List<EntityType<?>> candidates = new ArrayList<>();

        switch (kind) {
            case OVERWORLD -> {
                switch (stage) {
                    case 1 -> {
                        // S1 撬开地表：林野应激生灵 + 基础地表怪物
                        candidates.add(EntityType.WOLF);
                        candidates.add(EntityType.BEE);
                        candidates.add(EntityType.GOAT);
                        if (!safeLosses.contains("bovine_life")) candidates.add(EntityType.COW);
                        candidates.add(EntityType.ZOMBIE);
                        candidates.add(EntityType.SKELETON);
                        candidates.add(EntityType.SPIDER);
                    }
                    case 2 -> {
                        // S2 夺取生息：万物生灵暴走 + 守村铁傀儡 + 灾厄巡逻队
                        candidates.add(EntityType.WOLF);
                        candidates.add(EntityType.BEE);
                        candidates.add(EntityType.POLAR_BEAR);
                        candidates.add(EntityType.PANDA);
                        candidates.add(EntityType.GOAT);
                        if (!safeLosses.contains("bovine_life")) {
                            candidates.add(EntityType.COW);
                            candidates.add(EntityType.MOOSHROOM);
                        }
                        candidates.add(EntityType.IRON_GOLEM);
                        candidates.add(EntityType.PILLAGER);
                        candidates.add(EntityType.BOGGED);
                        candidates.add(EntityType.HUSK);
                    }
                    case 3 -> {
                        // S3 剖开矿脉：矿井毒蛛、岩层史莱姆、破岩蠹虫、试炼旋风人与女巫
                        candidates.add(EntityType.CAVE_SPIDER);
                        candidates.add(EntityType.SLIME);
                        candidates.add(EntityType.SILVERFISH);
                        candidates.add(EntityType.BREEZE);
                        candidates.add(EntityType.WITCH);
                        candidates.add(EntityType.VINDICATOR);
                        candidates.add(EntityType.STRAY);
                    }
                    case 4 -> {
                        // S4 侵入深层：深海守卫者激光、试炼旋风人、幻翼与深暗前哨
                        candidates.add(EntityType.GUARDIAN);
                        candidates.add(EntityType.BREEZE);
                        candidates.add(EntityType.VINDICATOR);
                        candidates.add(EntityType.WITCH);
                        candidates.add(EntityType.PHANTOM);
                        candidates.add(EntityType.CAVE_SPIDER);
                    }
                    case 5 -> {
                        // S5 压倒世界：铁傀儡、劫掠兽、唤魔者与自然巨兽同台死战
                        candidates.add(EntityType.IRON_GOLEM);
                        candidates.add(EntityType.RAVAGER);
                        candidates.add(EntityType.EVOKER);
                        candidates.add(EntityType.VINDICATOR);
                        candidates.add(EntityType.BREEZE);
                        candidates.add(EntityType.POLAR_BEAR);
                    }
                    default -> {
                        // S6 维度所有：主世界全部精锐倾巢而出
                        candidates.add(EntityType.IRON_GOLEM);
                        candidates.add(EntityType.RAVAGER);
                        candidates.add(EntityType.EVOKER);
                        candidates.add(EntityType.BREEZE);
                        candidates.add(EntityType.GUARDIAN);
                        candidates.add(EntityType.VINDICATOR);
                    }
                }
            }
            case NETHER -> {
                switch (stage) {
                    case 1 -> {
                        // S1 菌林与熔岩滩涂原生生物
                        candidates.add(EntityType.STRIDER);
                        candidates.add(EntityType.MAGMA_CUBE);
                        candidates.add(EntityType.ZOMBIFIED_PIGLIN);
                    }
                    case 2 -> {
                        // S2 狩猎荒原疣猪兽群与猪灵战帮
                        candidates.add(EntityType.HOGLIN);
                        candidates.add(EntityType.PIGLIN);
                        candidates.add(EntityType.ZOMBIFIED_PIGLIN);
                        candidates.add(EntityType.MAGMA_CUBE);
                    }
                    case 3 -> {
                        // S3 堡垒重斧蛮兵与烈焰火雨
                        candidates.add(EntityType.PIGLIN_BRUTE);
                        if (!safeLosses.contains("blaze_life")) candidates.add(EntityType.BLAZE);
                        candidates.add(EntityType.HOGLIN);
                        candidates.add(EntityType.GHAST);
                    }
                    case 4 -> {
                        // S4 灵魂峡谷凋灵死士与狂暴僵尸疣猪兽
                        candidates.add(EntityType.WITHER_SKELETON);
                        if (!safeLosses.contains("blaze_life")) candidates.add(EntityType.BLAZE);
                        candidates.add(EntityType.PIGLIN_BRUTE);
                        candidates.add(EntityType.ZOGLIN);
                        candidates.add(EntityType.GHAST);
                    }
                    default -> {
                        // S5-S6 下界焦土全军团总动员
                        candidates.add(EntityType.WITHER_SKELETON);
                        candidates.add(EntityType.PIGLIN_BRUTE);
                        candidates.add(EntityType.ZOGLIN);
                        if (!safeLosses.contains("blaze_life")) candidates.add(EntityType.BLAZE);
                        candidates.add(EntityType.GHAST);
                    }
                }
            }
            case END -> {
                switch (stage) {
                    case 1, 2 -> {
                        candidates.add(EntityType.ENDERMITE);
                        if (!raining) candidates.add(EntityType.ENDERMAN);
                    }
                    case 3, 4 -> {
                        if (!raining) candidates.add(EntityType.ENDERMAN);
                        if (!safeLosses.contains("shulker_life")) candidates.add(EntityType.SHULKER);
                        candidates.add(EntityType.ENDERMITE);
                        candidates.add(EntityType.PHANTOM);
                    }
                    default -> {
                        if (!raining) candidates.add(EntityType.ENDERMAN);
                        if (!safeLosses.contains("shulker_life")) candidates.add(EntityType.SHULKER);
                        candidates.add(EntityType.PHANTOM);
                        candidates.add(EntityType.VEX);
                        candidates.add(EntityType.ENDERMITE);
                    }
                }
            }
            case CUSTOM -> {
                if (fallbackPool != null) candidates.addAll(fallbackPool);
            }
        }

        if (candidates.isEmpty() && fallbackPool != null) {
            for (EntityType<?> type : fallbackPool) {
                if (!raining || type != EntityType.ENDERMAN) candidates.add(type);
            }
        }
        // 去重并保留阶段梯队顺序
        return List.copyOf(new LinkedHashSet<>(candidates));
    }

    /** 30% / 60% / 85% 锁死抽吸通道的维度本土凝结物形态与光束配色。 */
    public static BlockerFlavor blockerFlavor(Kind kind, int rawStage, Set<String> losses) {
        int stage = Math.clamp(rawStage, 1, 6);
        Set<String> safeLosses = losses == null ? Set.of() : losses;
        return switch (kind) {
            case OVERWORLD -> {
                if (stage <= 2) yield BlockerFlavor.ROOT_TUMOR;
                if (stage >= 4 && !safeLosses.contains("sculk_memory")) yield BlockerFlavor.SCULK_SHRIEKER_NODE;
                yield BlockerFlavor.GEODE_CLUSTER;
            }
            case NETHER -> (stage >= 4 && !safeLosses.contains("soul_sand"))
                    ? BlockerFlavor.SOUL_TOTEM
                    : BlockerFlavor.MAGMA_VENT;
            case END -> BlockerFlavor.OBSIDIAN_VOID_CRYSTAL;
            case CUSTOM -> BlockerFlavor.GEODE_CLUSTER;
        };
    }

    /** 85% 临界排异时代表该维度最高意志出战的本土统御体。 */
    public static EntityType<?> chooseSovereignType(Kind kind, int rawStage, Set<String> losses,
                                                    boolean raining, List<EntityType<?>> fallbackPool) {
        int stage = Math.clamp(rawStage, 1, 6);
        Set<String> safeLosses = losses == null ? Set.of() : losses;
        return switch (kind) {
            case OVERWORLD -> {
                if (stage <= 2) yield EntityType.IRON_GOLEM;
                if (stage <= 4) yield EntityType.RAVAGER;
                // S5-S6 主世界终局：深暗监守者亲自出山护世；若幽匿记忆已被玩家献祭，则主世界痛失监守者，由远古铁巨像顶上！
                yield safeLosses.contains("sculk_memory") ? EntityType.IRON_GOLEM : EntityType.WARDEN;
            }
            case NETHER -> {
                if (stage <= 2) yield EntityType.HOGLIN;
                if (stage <= 4) yield EntityType.PIGLIN_BRUTE;
                yield (!safeLosses.contains("blaze_life") && stage == 5)
                        ? EntityType.BLAZE : EntityType.WITHER_SKELETON;
            }
            case END -> (!raining) ? EntityType.ENDERMAN : EntityType.PHANTOM;
            case CUSTOM -> (fallbackPool != null && !fallbackPool.isEmpty())
                    ? fallbackPool.getFirst() : EntityType.IRON_GOLEM;
        };
    }

    /** 判断该实体是否需要挂载【本土生灵护世冲锋 AI】（原版温顺动物/中立生物/铁傀儡主动冲撞入侵者与巨构）。 */
    public static boolean needsWorldDefenderAi(EntityType<?> type) {
        return type == EntityType.WOLF
                || type == EntityType.BEE
                || type == EntityType.GOAT
                || type == EntityType.COW
                || type == EntityType.MOOSHROOM
                || type == EntityType.POLAR_BEAR
                || type == EntityType.PANDA
                || type == EntityType.IRON_GOLEM
                || type == EntityType.STRIDER
                || type == EntityType.PIGLIN
                || type == EntityType.ZOMBIFIED_PIGLIN
                || type == EntityType.ENDERMAN;
    }

    /** 保留生物真实原版物种名称，冠以维度与阶段本土前缀（如「[万物护世] 狼」「[深暗觉醒] 监守者」）。 */
    public static Component nativeDefenderTitle(Kind kind, int stage, Mob mob, boolean elite, boolean sovereign) {
        Component species = mob.getType().getDescription();
        if (sovereign) {
            String key = switch (kind) {
                case OVERWORLD -> "conquest.arsenalgraft.title.sovereign.overworld";
                case NETHER -> "conquest.arsenalgraft.title.sovereign.nether";
                case END -> "conquest.arsenalgraft.title.sovereign.end";
                case CUSTOM -> "conquest.arsenalgraft.title.sovereign.custom";
            };
            return Component.translatable(key, stage, species);
        }
        String prefixKey = switch (kind) {
            case OVERWORLD -> stage <= 2
                    ? "conquest.arsenalgraft.title.overworld.biosphere"
                    : stage <= 4
                    ? "conquest.arsenalgraft.title.overworld.depths"
                    : "conquest.arsenalgraft.title.overworld.coalition";
            case NETHER -> stage <= 2
                    ? "conquest.arsenalgraft.title.nether.wilds"
                    : "conquest.arsenalgraft.title.nether.legion";
            case END -> "conquest.arsenalgraft.title.end.void";
            case CUSTOM -> elite ? "conquest.arsenalgraft.unit.elite" : "conquest.arsenalgraft.unit.wave";
        };
        if (kind == Kind.CUSTOM) {
            return Component.translatable(prefixKey, stage);
        }
        return Component.translatable(prefixKey, species);
    }
}
