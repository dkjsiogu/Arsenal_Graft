package com.arsenalgraft.client;

import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 施工场景的服务端夹具与断言；不预清理自然体积，也不缩短确认或施工时间。 */
final class ConquestInvasionScenario {
    static volatile UUID coreId;
    static volatile CoreLayout view;
    static volatile Vec3 focus;
    static volatile Map<BlockPos, BlockState> expected = Map.of();
    static volatile Map<Long, Long> sectionFingerprints = Map.of();
    static volatile Set<Long> emptySections = Set.of();
    static volatile boolean expectDeath;
    private static final Map<BlockPos, BlockState> natural = new HashMap<>();
    private static BlockPos chest, outside, below, above, water, growthChest, growthOutside;
    private static UUID cow, looseItem;
    private static int savedClearance;
    private static ServerPlayer victim;
    private static AABB beforeGrowthBounds;
    private static final boolean NETHER = "nether".equals(System.getProperty("arsenalgraft.conquestInvasionDimension", "overworld"));
    private static BlockPos entry;

    private ConquestInvasionScenario() {}

    static String step(ServerPlayer player, int phase) {
        var data = ConquestSavedData.get(player.server);
        CoreRecord core = data.cores().stream().filter(value -> value.id().equals(coreId)).findFirst().orElse(null);
        switch (phase) {
            case 0 -> prepare(player);
            case 1, 2, 3 -> {
                check(phase == 1 ? "unarmed_rejected" : phase == 2 ? "short_hold_rejected" : "changed_preview_rejected",
                        core.status() == CoreRecord.Status.PREVIEW && !core.destructionApproved()
                                && natural.entrySet().stream().allMatch(e -> player.serverLevel().getBlockState(e.getKey()).equals(e.getValue())),
                        "未完成当前选址的持续确认，地形与箱子保持原样");
                if (phase == 3) check("rotation_changed", core.requested().rotation() == 1, "确认途中正式旋转包已改变预览");
            }
            case 4 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() != CoreRecord.Status.WARNING) return "WAIT";
                check("warning_before_destruction", core.destructionApproved() && core.cleared() == 0
                        && apples(player, chest) == 7 && core.warningUntil() > data.clock()
                        && natural.entrySet().stream().allMatch(e -> player.serverLevel().getBlockState(e.getKey()).equals(e.getValue())),
                        "正式界面确认后进入真实撤离倒计时，尚未破坏自然地形或容器");
            }
            case 5 -> {
                view = core.requested(); focus = Vec3.atCenterOf(view.center()).add(0, view.height() * .4, 0);
                var at = view.center();
                if (NETHER) player.teleportTo(player.serverLevel(), entry.getX() + .5, entry.getY(), entry.getZ() + .5, 90, 10);
                else player.teleportTo(player.serverLevel(), at.getX() + view.width() / 2.0 + 10,
                            at.getY() + view.height() * .6, at.getZ() + 6, 90, 10);
                player.getAbilities().flying = true; player.onUpdateAbilities();
                ConquestRuntime.sync(player);
            }
            case 6 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() != CoreRecord.Status.CLEARING
                        || core.cleared() < new CoreClearance(core.requested()).chunkVolume() + 256) return "WAIT";
                savedClearance = core.cleared();
                check("partial_clearance_saved", savedClearance > 0, "真实关闭前保存清场游标 " + savedClearance);
                return "RESTART";
            }
            case 7 -> check("clearance_reopened", core.destructionApproved() && core.cleared() >= savedClearance,
                    "真实关闭并重开后恢复已授权布局与清场游标，当前 " + core.cleared());
            case 8 -> {
                if (!core.ready()) return waitOrProblem(core);
                verifyVolume(player, core);
                check("contents_consumed", player.serverLevel().getBlockEntity(chest) == null
                        && player.serverLevel().getEntity(cow) == null && player.serverLevel().getEntity(looseItem) == null
                        && player.serverLevel().getEntitiesOfClass(ItemEntity.class, core.layout().bounds()).isEmpty(),
                        "箱子、七个苹果、物品实体与不受普通伤害的生物都被侵占，没有清场掉落");
                check("half_open_bounds", player.serverLevel().getBlockState(outside).is(Blocks.DIAMOND_BLOCK)
                        && player.serverLevel().getBlockState(below).is(Blocks.GOLD_BLOCK)
                        && player.serverLevel().getBlockState(above).is(Blocks.EMERALD_BLOCK),
                        "本次边界外一格、底面下一格与顶面边界的标记方块均保留");
                check("liquid_boundary", player.serverLevel().getBlockState(water).is(NETHER ? Blocks.LAVA : Blocks.WATER)
                        && player.serverLevel().getFluidState(water.east()).isEmpty(), "外部真实流体源保留，清场后不回灌核心内部");
                ConquestSurfaceProbe.capture(player, core.layout());
                capture(player, core);
            }
            case 9 -> {
                var old = core.layout();
                beforeGrowthBounds = old.bounds();
                growthChest = old.center().offset(30, 4, 12);
                growthOutside = old.center().offset(40, 4, 12);
                chest(player, growthChest);
                player.serverLevel().setBlock(growthOutside, Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
                CoreBuilder.restart(core);
                core.preview(new CoreLayout(old.center(), old.route(), 3, old.lowCeiling(), old.rotation()), core.seed());
                check("growth_in_approved_site", core.destructionApproved(), "S3 成长复用同一终局空间授权");
                core.begin(); data.setDirty(); ConquestRuntime.sync(player);
            }
            case 10 -> {
                if (core.status() != CoreRecord.Status.WARNING) return waitOrProblem(core);
                check("growth_warning", apples(player, growthChest) == 7 && core.warningUntil() > data.clock(),
                        "成长先预告，扩张带内新建筑暂时保留");
            }
            case 11 -> {
                if (core.status() != CoreRecord.Status.CLEARING || core.cleared() < 8192) return waitOrProblem(core);
                var bounds = core.requested().bounds();
                BlockPos target = new BlockPos((int) bounds.maxX - 4, (int) bounds.minY + 4, (int) bounds.maxZ - 4);
                if (NETHER) target = naturalDeathPosition(player, core, target);
                expectDeath = true; victim = player;
                player.getInventory().clearContent();
                player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
                player.setGameMode(GameType.SURVIVAL); player.setNoGravity(true);
                player.teleportTo(player.serverLevel(), target.getX() + .5, target.getY(), target.getZ() + .5, 0, 0);
            }
            case 12 -> {
                if (!victim.isDeadOrDying() || !player.isAlive()) return "WAIT";
                check("invasion_player_death", victim.getLastDamageSource() != null
                        && victim.getLastDamageSource().is(DamageTypes.GENERIC_KILL),
                        "真实玩家留在扩张带内由核心毁灭伤害死亡，并通过正常重生返回");
                player.setNoGravity(false); player.setGameMode(GameType.CREATIVE);
                if (NETHER) player.teleportTo(player.server.getLevel(Level.NETHER), entry.getX() + .5,
                        entry.getY(), entry.getZ() + .5, 0, 0);
            }
            case 13 -> {
                if (!core.ready()) return waitOrProblem(core);
                verifyVolume(player, core);
                check("growth_consumes_building", core.builtStage() == 3 && core.layout().width() == 80
                        && player.serverLevel().getBlockEntity(growthChest) == null
                        && player.serverLevel().getBlockState(growthOutside).is(Blocks.DIAMOND_BLOCK)
                        && player.serverLevel().getEntitiesOfClass(ItemEntity.class, core.layout().bounds()).isEmpty(),
                        "80 格核心完成扩张，箱子与死亡掉落消失，边界外标记保留");
                capture(player, core); expectDeath = false;
            }
            case 14 -> ConquestRuntime.dismantle(player);
            case 15 -> {
                if (core.status() != CoreRecord.Status.RETIRED) return "WAIT";
                check("ruin_persists_after_dismantling", core.placedCount() == 0
                        && natural.keySet().stream().allMatch(pos -> pos.equals(core.seed()) || player.serverLevel().getBlockState(pos).isAir())
                        && player.serverLevel().getBlockState(growthOutside).is(Blocks.DIAMOND_BLOCK),
                        "拆除只移走登记构件，不回填被毁自然地形，范围外建筑继续保留");
                Map<BlockPos, BlockState> cleared = new HashMap<>();
                for (BlockPos pos : expected.keySet()) {
                    if (!player.serverLevel().getBlockState(pos).isAir())
                        throw new IllegalStateException("拆除后登记构件位置仍有残留：" + pos);
                    cleared.put(pos, player.serverLevel().getBlockState(pos));
                }
                expected = Map.copyOf(cleared);
                captureSections(player);
                ConquestRuntime.sync(player);
            }
            default -> { return "未知侵占断言 " + phase; }
        }
        return null;
    }

    private static void prepare(ServerPlayer player) {
        ConquestSystemsScenarios.verifyUnloadScheduling(player);
        var level = player.server.getLevel(NETHER ? Level.NETHER : Level.OVERWORLD);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getChunk(264 >> 4, 8 >> 4);
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 264, 8);
        BlockPos seed = new BlockPos(264, surface - 6, 8);
        entry = new BlockPos(264, surface + 2, 8);
        if (NETHER) {
            entry = null;
            for (BlockPos at : BlockPos.withinManhattan(new BlockPos(264, 64, 8), 16, 28, 16)) {
                if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
                        && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) {
                    entry = at.immutable(); break;
                }
            }
            if (entry == null) throw new IllegalStateException("下界样本附近没有自然双格站位");
            seed = entry.below(3); surface = entry.getY();
        }
        player.teleportTo(level, entry.getX() + .5, entry.getY(), entry.getZ() + .5, 0, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities();
        check("seed_placed", level.setBlock(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState(), 2),
                "在已生成自然区块放置种核，地表 Y=" + surface + "，种核 " + seed.toShortString());
        ConquestRuntime.selectSeed(player, seed); ConquestRuntime.preview(player, RiftRitualRoute.MECHANICAL);
        var core = ConquestRuntime.core(player); coreId = core.id(); view = core.requested();
        var scan = new CoreClearance(view);
        for (int i = 0; i < scan.volume(); i++) {
            BlockPos pos = scan.position(i);
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.STONE) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                    || state.is(Blocks.NETHERRACK) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)
                    || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.BEDROCK)) natural.put(pos, state);
        }
        check("dimension_layout", level.dimension().equals(NETHER ? Level.NETHER : Level.OVERWORLD)
                && view.lowCeiling() == NETHER, "使用自然 " + level.dimension().location() + "，低顶 " + view.lowCeiling());
        check("natural_terrain_fixture", natural.size() > 500, "未预清理的实际地形含 " + natural.size() + " 个天然实心方块");
        chest = view.center().offset(-20, 3, -20); chest(player, chest); natural.remove(chest);
        outside = view.center().offset(-25, 3, -20);
        below = view.center().offset(-20, -1, -20);
        above = view.center().offset(-20, view.height(), -20);
        level.setBlock(outside, Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
        level.setBlock(below, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        level.setBlock(above, Blocks.EMERALD_BLOCK.defaultBlockState(), 2);
        water = view.center().offset(-25, 12, 4);
        level.setBlock(water, (NETHER ? Blocks.LAVA : Blocks.WATER).defaultBlockState(), 3);
        var animal = EntityType.COW.create(level);
        animal.setPos(view.center().getX() + 18.5, view.center().getY() + 3, view.center().getZ() + 18.5);
        animal.setNoAi(true); animal.setNoGravity(true); animal.setInvulnerable(true);
        level.addFreshEntity(animal); cow = animal.getUUID();
        var item = new ItemEntity(level, animal.getX(), animal.getY() + 1, animal.getZ(), new ItemStack(Items.APPLE, 3));
        item.setNoGravity(true); item.setInvulnerable(true); item.setUnlimitedLifetime(); item.setPickUpDelay(32767);
        level.addFreshEntity(item); looseItem = item.getUUID();
        expected = Map.copyOf(natural);
        ConquestRuntime.sync(player);
    }

    private static void verifyVolume(ServerPlayer player, CoreRecord core) {
        var blueprint = CoreBlueprint.create(core.layout());
        var scan = new CoreClearance(core.layout());
        Map<BlockPos, BlockState> client = new HashMap<>();
        for (int index = 0; index < scan.volume(); index++) {
            BlockPos pos = scan.position(index);
            if (pos.equals(core.seed())) continue;
            var part = blueprint.blocks().get(pos);
            BlockState wanted = part == null ? Blocks.AIR.defaultBlockState() : ArsenalBlocks.corePart(core.layout().route(), part).defaultBlockState();
            BlockState actual = player.serverLevel().getBlockState(pos);
            if (part == null ? !actual.isAir() : !actual.equals(wanted))
                throw new IllegalStateException("侵占体积残留或构件不符：" + pos + " = " + actual);
            if (part != null || natural.containsKey(pos) || index % 127 == 0) client.put(pos, actual);
        }
        expected = Map.copyOf(client);
        captureSections(player);
        check("server_volume_s" + core.builtStage(), core.cleared() == scan.volume(),
                "完整扫描 " + scan.volume() + " 个位置，只保留本次构件与种核，清场游标到达末尾");
    }

    /** 让死亡来自侵占，避免把下界玩家先放入岩层导致窒息。 */
    private static BlockPos naturalDeathPosition(ServerPlayer player, CoreRecord core, BlockPos target) {
        var bounds = core.requested().bounds();
        for (BlockPos pos : BlockPos.withinManhattan(target, 14, 28, 14)) {
            Vec3 feet = Vec3.atBottomCenterOf(pos);
            if (!bounds.contains(feet) || !bounds.contains(feet.add(0, 2, 0)) || beforeGrowthBounds.contains(feet)) continue;
            if (player.serverLevel().getBlockState(pos).isAir() && player.serverLevel().getBlockState(pos.above()).isAir())
                return pos.immutable();
        }
        throw new IllegalStateException("下界扩张带内没有可用于侵占死亡验证的天然双格空间");
    }

    private static void capture(ServerPlayer player, CoreRecord core) {
        view = core.layout(); focus = Vec3.atCenterOf(view.center()).add(0, view.height() * .35, 0);
        double distance = view.width() * (NETHER ? .43 : .8);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(player.serverLevel(), view.center().getX() + distance, view.center().getY() + view.height() + (NETHER ? -4 : 20),
                view.center().getZ() + distance, 135, 25);
        ConquestRuntime.sync(player);
    }

    private static void captureSections(ServerPlayer player) {
        Map<Long, Long> fingerprints = new HashMap<>();
        Set<Long> empty = new java.util.HashSet<>();
        expected.keySet().stream().map(SectionPos::asLong).distinct().forEach(key -> {
            BlockPos origin = SectionPos.of(key).origin();
            fingerprints.put(key, ConquestMeshProbe.fingerprint(player.serverLevel(), origin));
            var chunk = player.serverLevel().getChunkAt(origin);
            if (chunk.getSection(chunk.getSectionIndex(origin.getY())).hasOnlyAir()) empty.add(key);
        });
        sectionFingerprints = Map.copyOf(fingerprints);
        emptySections = Set.copyOf(empty);
    }

    private static void chest(ServerPlayer player, BlockPos pos) {
        player.serverLevel().setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
        ((ChestBlockEntity) player.serverLevel().getBlockEntity(pos)).setItem(0, new ItemStack(Items.APPLE, 7));
    }

    private static int apples(ServerPlayer player, BlockPos pos) {
        return player.serverLevel().getBlockEntity(pos) instanceof ChestBlockEntity box ? box.getItem(0).getCount() : -1;
    }

    private static String waitOrProblem(CoreRecord core) { return core.status() == CoreRecord.Status.BLOCKED ? core.problem() : "WAIT"; }
    private static void check(String name, boolean value, String detail) { ConquestInvasionAutoShot.check(name, value, detail); }
}
