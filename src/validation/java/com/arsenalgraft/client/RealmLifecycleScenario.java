package com.arsenalgraft.client;

import com.arsenalgraft.realm.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.arsenalgraft.client.RealmLifecycleAutoShot.require;

/** 场景只在隔离世界布置可辨识物，保存与恢复走正式世界生命周期。 */
final class RealmLifecycleScenario {
    static volatile ResourceKey<Level> homeKey;
    static volatile Vec3 fromOrigin = new Vec3(8, 112.5, 8.5), homeOrigin = new Vec3(0, 82.5, 0.5);
    static final BlockPos PORTAL_MARKER = new BlockPos(0, 82, -7);
    private static UUID homeId, earthId, secondId, animalId;
    private static CompletableFuture<RealmServerLevel> homeReady, earthReady, secondReady;
    private static List<Entity> gates = List.of();
    private static final BlockPos CHEST = new BlockPos(-4, 80, -3), BED = new BlockPos(4, 80, 4);
    /** 等待「世界唤醒落定 / 存档内容回来」的轮询计数：超了就把读数摆出来红掉，而不是干等到阶段超时。 */
    private static int waitPolls;

    private RealmLifecycleScenario() {}

    static String step(ServerPlayer player, int phase) {
        var server = player.server;
        var runtime = RealmRuntime.get(server);
        var ledger = RealmSavedData.get(server);
        switch (phase) {
            case 0 -> {
                RealmRecord home = runtime.create(player.getUUID(), Level.OVERWORLD.location(), RealmRecord.Kind.HOME);
                RealmRecord earth = runtime.create(player.getUUID(), Level.OVERWORLD.location(), RealmRecord.Kind.MANIFESTATION);
                RealmRecord second = runtime.create(player.getUUID(), Level.OVERWORLD.location(), RealmRecord.Kind.MANIFESTATION);
                homeId = home.id(); earthId = earth.id(); secondId = second.id(); homeKey = home.key();
                require("descriptors_only", runtime.activeCount() == 0 && server.getLevel(home.key()) == null,
                        "保存三个世界描述不创建任何 ServerLevel");
                homeReady = runtime.prepare(home); earthReady = runtime.prepare(earth); secondReady = runtime.prepare(second);
            }
            case 1 -> {
                if (!homeReady.isDone() || !earthReady.isDone() || !secondReady.isDone()) return "WAIT";
                ServerLevel home = homeReady.join(), earth = earthReady.join(), second = secondReady.join();
                require("independent_seed", home.getSeed() != earth.getSeed() && earth.getSeed() != second.getSeed()
                        && earth.getSeed() == ledger.get(earthId).seed(), "每个世界使用已保存的独立种子");
                require("independent_generator", earth.getChunkSource().getGenerator() != second.getChunkSource().getGenerator()
                        && earth.getChunkSource().getGenerator() != server.overworld().getChunkSource().getGenerator()
                        && noise(earth) != noise(second), "同源世界的生成器对象及实际地形密度不同");
                home.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                home.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                earth.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                earth.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                home.setDayTime(6000); earth.setDayTime(18000); earth.setWeatherParameters(0, 12000, true, true);
                require("independent_time_weather", home.getDayTime() == 6000 && earth.getDayTime() == 18000
                        && !home.getLevelData().isRaining() && earth.getLevelData().isRaining()
                        && !server.overworld().getLevelData().isRaining(),
                        "世界数据独立：家园时间=" + home.getDayTime() + "，幻化时间=" + earth.getDayTime()
                                + "，降雨=" + home.getLevelData().isRaining() + "/" + earth.getLevelData().isRaining()
                                + "/" + server.overworld().getLevelData().isRaining());
                home.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
                ((ChestBlockEntity) home.getBlockEntity(CHEST)).setItem(0, new ItemStack(Items.DIAMOND, 13));
                var pig = EntityType.PIG.create(home);
                pig.setPos(5.5, 80, -4.5); pig.setNoAi(true); pig.setPersistenceRequired();
                pig.setCustomName(Component.literal("界种保存样本")); home.addFreshEntity(pig); animalId = pig.getUUID();
                home.setBlockAndUpdate(BED, Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
                        .setValue(BedBlock.PART, BedPart.FOOT));
                home.setBlockAndUpdate(BED.east(), Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
                        .setValue(BedBlock.PART, BedPart.HEAD));
                home.save(null, true, false);
                ledger.flush(server);
            }
            case 2 -> {
                ServerLevel from = server.overworld(), home = homeReady.join();
                if (!earthReady.join().isRaining()) return "WAIT";
                require("weather_transition", !home.isRaining() && !from.isRaining(),
                        "等待原版降雨渐变后，只有幻化世界实际下雨");
                for (int x = -4; x <= 20; x++) for (int z = -4; z <= 20; z++) {
                    from.setBlockAndUpdate(new BlockPos(x, 109, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
                    for (int y = 110; y <= 117; y++) from.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                RealmLanding.frame(from, new BlockPos(8, 110, 8));
                RealmLanding.frame(home, new BlockPos(0, 80, 0));
                for (int x = -1; x <= 1; x++) for (int y = -2; y <= 2; y++)
                    home.setBlockAndUpdate(PORTAL_MARKER.offset(x, y, 0),
                            (x == 0 && y == 0 ? Blocks.SEA_LANTERN : Math.abs(y) == 2
                                    ? Blocks.GOLD_BLOCK : Blocks.LAPIS_BLOCK).defaultBlockState());
                player.teleportTo(from, 8, 110, 15, 180, 0);
            }
            case 3 -> { }
            case 4 -> {
                if (!player.level().dimension().equals(homeKey)) {
                    player.teleportTo(homeReady.join(), 0, 80, -4, 0, 0);
                    return "WAIT";
                }
                require("entered_world", player.getY() >= 79 && player.getY() <= 82, "真实玩家跨维度后站在家园地面");
                require("occupied_stays_active", !runtime.sleep(homeKey.location()), "有玩家的世界拒绝休眠");
            }
            case 5 -> { }
            case 6 -> {
                if (!player.level().dimension().equals(Level.OVERWORLD)) {
                    player.teleportTo(server.overworld(), 8, 110, 15, 180, 0);
                    return "WAIT";
                }
                require("returned_world", player.getY() > 109, "玩家沿反向门返回原入口");
            }
            case 7 -> {
                if (!gates.isEmpty()) { gates.forEach(Entity::discard); gates = List.of(); }
                if (!runtime.sleep(homeKey.location())) return "WAIT";
                runtime.sleep(ledger.get(earthId).dimension()); runtime.sleep(ledger.get(secondId).dimension());
                require("sleep_closed", server.getLevel(homeKey) == null && runtime.activeCount() == 0
                        && openFiles(homeId) == 0, "三个世界均保存关闭，家园区块和实体文件没有遗留打开句柄");
            }
            case 8 -> { return "RESTART"; }
            case 9 -> {
                require("restart_dormant", runtime.activeCount() == 0 && server.getLevel(homeKey) == null
                        && ledger.worlds().size() == 3, "服务器重启只加载描述，历史世界没有自动常驻");
                homeReady = runtime.prepare(ledger.get(homeId)); earthReady = runtime.prepare(ledger.get(earthId));
            }
            case 10 -> {
                if (!homeReady.isDone() || !earthReady.isDone()) {
                    ServerLevel awake = server.getLevel(homeKey);
                    if (waitPolls++ < 40) return "WAIT";
                    require("realm_prepare_settled", false, "重启后唤醒两个世界超时：家园 " + homeReady.isDone()
                            + "、幻化 " + earthReady.isDone() + "、活动世界 " + runtime.activeCount() + "、家园世界 "
                            + (awake == null ? "没醒" : "已醒（已加载区块 " + awake.getChunkSource().getLoadedChunksCount()
                                    + " 个、出生点 " + awake.getSharedSpawnPos() + "、猪那一格所在区块(0,-1)已加载 "
                                    + (awake.getChunkSource().getChunkNow(0, -1) != null) + "）"));
                }
                ServerLevel home = homeReady.join(), earth = earthReady.join();
                for (int[] chunk : new int[][]{{0, -1}, {-1, -1}, {0, 0}}) home.getChunk(chunk[0], chunk[1]);
                if (home.getEntity(animalId) == null) {
                    if (waitPolls++ < 40) return "WAIT";
                    require("persistent_entity_restored", false,
                            "重启后家园世界里那份保存样本（命名猪）没回到已加载实体里：出生点 "
                                    + home.getSharedSpawnPos() + "、已加载区块 "
                                    + home.getChunkSource().getLoadedChunksCount() + " 个、猪那一格所在的区块(0,-1)已加载 "
                                    + (home.getChunkSource().getChunkNow(0, -1) != null) + "、箱子区块(-1,-1)已加载 "
                                    + (home.getChunkSource().getChunkNow(-1, -1) != null) + "、床区块(0,0)已加载 "
                                    + (home.getChunkSource().getChunkNow(0, 0) != null) + "、箱子 "
                                    + home.getBlockState(CHEST).getBlock() + "、床 " + home.getBlockState(BED).getBlock()
                                    + "、活动世界 " + runtime.activeCount());
                }
                waitPolls = 0;
                assertContents(home);
                require("world_state_restored", home.getDayTime() == 6000 && earth.getDayTime() == 18000 && earth.isRaining()
                        && server.getLevel(ledger.get(secondId).key()) == null, "时间天气已恢复，未访问的第三世界继续休眠");
            }
            case 11 -> {
                player.setRespawnPosition(homeKey, BED, 0, false, false);
                if (!runtime.sleep(homeKey.location())) return "WAIT";
                player.setGameMode(GameType.SURVIVAL);
                player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
                require("real_death", !player.isAlive(), "在原世界实际死亡，床位世界当前休眠");
            }
            case 12 -> {
                if (!player.isAlive() || !player.level().dimension().equals(homeKey)) return "WAIT";
                require("bed_restored", player.getRespawnDimension().equals(homeKey)
                        && player.blockPosition().distSqr(BED) < 16 && !player.isRespawnForced(),
                        "原版床位校验前先唤醒世界，死亡后抵达实际床旁");
            }
            case 13 -> { return "RESTART"; }
            case 14 -> {
                require("login_restored", player.level().dimension().equals(homeKey) && runtime.activeCount() == 1
                        && server.getLevel(ledger.get(earthId).key()) == null && server.getLevel(ledger.get(secondId).key()) == null,
                        "世界内重登自动恢复原位置，其余历史世界仍然休眠");
                if (player.serverLevel().getEntity(animalId) == null) {
                    if (waitPolls++ < 300) return "WAIT";
                    require("login_entity_restored", false,
                            "重登后家园世界里那份保存样本（命名猪）没回到已加载实体里：玩家所在 "
                                    + player.serverLevel().dimension().location() + "、猪那一格所在的区块(0,-1)已加载 "
                                    + (player.serverLevel().getChunkSource().getChunkNow(0, -1) != null) + "、活动世界 "
                                    + runtime.activeCount());
                }
                waitPolls = 0;
                assertContents(player.serverLevel());
            }
            default -> throw new IllegalArgumentException("未知维度场景阶段 " + phase);
        }
        return null;
    }

    private static void assertContents(ServerLevel level) {
        require("persistent_contents", level.getBlockEntity(CHEST) instanceof ChestBlockEntity chest
                && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 13
                && level.getEntity(animalId) != null && level.getBlockState(BED).is(Blocks.WHITE_BED),
                "13 颗钻石、同 UUID 的实体、床和建筑完整保留");
    }

    private static long noise(ServerLevel level) {
        long value = 1;
        for (int i = 0; i < 8; i++) value = 31 * value + Double.doubleToLongBits(level.getChunkSource().randomState()
                .router().finalDensity().compute(new DensityFunction.SinglePointContext(i * 7, 48 + i * 4, -i * 11)));
        return value;
    }

    private static long openFiles(UUID id) {
        try (var files = Files.list(Path.of("/proc/self/fd"))) {
            return files.filter(file -> {
                try { return Files.readSymbolicLink(file).toString().contains(id.toString()); }
                catch (IOException gone) { return false; }
            }).count();
        } catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }
}
