package com.arsenalgraft.client;

import com.arsenalgraft.realm.*;
import com.arsenalgraft.rift.conquest.ConquestDimensions;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 原样家园续接的末地生态闭环；只注入待付材料、观察站位和交互工具。 */
final class RealmEndScenario {
    static final String PREFIX = "realmEndShot";
    static volatile UUID homeId, endId, secondId, netherId;
    static volatile ResourceKey<Level> homeKey, endKey, netherKey, gateFrom, gateTo;
    static volatile Vec3 gateOrigin, gateDestination;
    static volatile Direction gateNormal;
    static volatile Block gateFloor;
    static volatile BlockPos podium, gateway, outerGateway, outerGround, crystalBase, netherPortal;
    static volatile int crystalIndex;
    private static final ResourceLocation STRIKE = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "validation_dragon_strike");
    private static final Vec3 HOME = new Vec3(0.5, 80, 4.5);
    private static final Map<UUID, Long> seeds = new LinkedHashMap<>();
    private static final Map<BlockPos, BlockState> nativeTerrain = new LinkedHashMap<>();
    private static final Map<ResourceLocation, CompoundTag> nativeConquests = new LinkedHashMap<>();
    private static final Set<UUID> crystals = new LinkedHashSet<>();
    private static Map<ResourceLocation, Long> price, before;
    private static CompoundTag nativeDragon, secondDragonState, finalMoney;
    private static List<Integer> firstGateways;
    private static UUID firstDragon, nextDragon, pig;
    private static int pearlsBefore;
    private static int strikeAt;
    private static int pigAt;
    private static int gateMissingAt = -1;
    private static boolean recoveryChecked;

    private RealmEndScenario() {}

    static String step(ServerPlayer player, int phase) {
        return switch (phase) {
            case 0 -> setup(player);
            case 3 -> researched(player);
            case 5, 30 -> created(player, phase == 30);
            case 8, 33, 41, 68 -> gate(player);
            case 11 -> entered(player);
            case 12 -> firstDragon(player);
            case 14, 61 -> saveDragon(player, phase == 61);
            case 16 -> restored(player, false, true);
            case 17 -> prepareStrike(player);
            case 19 -> attacked(player);
            case 20 -> { observe(player, new Vec3(-10.5, podium.getY() + 10, -12.5), false); yield null; }
            case 22 -> victory(player);
            case 24 -> prepareExit(player);
            case 26 -> returnedWithPig(player);
            case 27 -> { home(player); yield fund(player, ConquestDimensions.get(Level.END.location()).seedCost()); }
            case 36 -> secondDragon(player);
            case 39, 66 -> returnedHome(player);
            case 44 -> revisit(player);
            case 47 -> outerIslands(player);
            case 49 -> { aimGateway(player, outerGateway); yield null; }
            case 51 -> islandReturn(player);
            case 52 -> crystal(player);
            case 54 -> placedCrystal(player);
            case 55 -> saveRespawn(player);
            case 57 -> restoredRespawn(player);
            case 59 -> respawned(player);
            case 63 -> restored(player, true, false);
            case 71 -> RealmEndNetherScenario.frame(player);
            case 73 -> RealmEndNetherScenario.lit(player);
            case 76 -> finished(player);
            case 78 -> RealmEndRecoveryScenario.verifyMissing(player, crystals);
            default -> throw new IllegalArgumentException("未定义的服务端阶段 " + phase);
        };
    }

    private static String setup(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server); var worlds = RealmSavedData.get(player.server);
        homeId = data.realmCreations().home(player.getUUID()); homeKey = worlds.get(homeId).key();
        require("original_fixture", player.level().dimension().equals(homeKey) && worlds.worlds().size() == 3,
                "原样续接已造家园、主世界与下界幻化的存档");
        require("portal_dependency", !Boolean.getBoolean("arsenalgraft.realmRequirePortal") || RealmPortalBridge.available(),
                "明确要求透视时必须有真实 Immersive Portals 依赖");
        worlds.worlds().forEach(record -> seeds.put(record.id(), record.seed()));
        var nether = worlds.worlds().stream().filter(record -> record.kind() == RealmRecord.Kind.MANIFESTATION
                && record.source().equals(Level.NETHER.location())).findFirst().orElseThrow();
        netherId = nether.id(); netherKey = nether.key();
        player.server.getLevel(Level.END).save(null, true, false);
        nativeDragon = encode(player.server.getWorldData().endDragonFightData());
        for (var key : List.of(Level.OVERWORLD, Level.NETHER, Level.END))
            nativeConquests.put(key.location(), stableConquest(player, key.location()));
        BlockPos anchor = worlds.nativeReturn(player.getUUID()).feet();
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-4, -2, -4), anchor.offset(4, 4, 4)))
            nativeTerrain.put(pos.immutable(), player.server.overworld().getBlockState(pos));
        require("end_imprint_absent", !data.realmCreations().imprints(player.getUUID()).contains(Level.END.location()),
                "尚未研究末地，不能直接制造其幻化");
        data.realmCreations().remember(Level.END.location()); data.setDirty();
        home(player);
        require("fixture_scope", true, "发现记录、待付材料、工具、观察飞行、屠龙攻击属性、出口猪及下界框架为显式夹具；"
                + "研究、付款、穿门、攻击、投珠、放水晶、点火、原版返回及关闭重开均走真实交互，不代表自然通关");
        return fund(player, RealmFabrication.RESEARCH_COST);
    }

    private static String researched(ServerPlayer player) {
        if (!ConquestSavedData.get(player.server).realmCreations().imprints(player.getUUID()).contains(Level.END.location())) return "WAIT";
        payment(player, "research"); return fund(player, ConquestDimensions.get(Level.END.location()).seedCost());
    }

    private static String fund(ServerPlayer player, Map<ResourceLocation, Long> costs) {
        var data = ConquestSavedData.get(player.server);
        costs.forEach((item, count) -> data.account(player.getUUID()).credit(item, count));
        price = Map.copyOf(costs); before = new LinkedHashMap<>();
        price.keySet().forEach(item -> before.put(item, data.account(player.getUUID()).count(item)));
        data.setDirty(); ConquestRuntime.sync(player); return null;
    }

    private static void payment(ServerPlayer player, String name) {
        var account = ConquestSavedData.get(player.server).account(player.getUUID());
        price.forEach((item, count) -> require(name + "_paid_" + item,
                before.get(item) - account.count(item) == count, "正式账户准确支付 " + count + " 份 " + item));
    }

    private static String created(ServerPlayer player, boolean second) {
        var worlds = RealmSavedData.get(player.server);
        var record = worlds.worlds().stream().filter(world -> world.source().equals(Level.END.location())
                && world.owner().equals(player.getUUID()) && !seeds.containsKey(world.id())).findFirst().orElse(null);
        if (record == null) return "WAIT";
        payment(player, second ? "second_end" : "first_end");
        require("paid_dormant_" + second, player.server.getLevel(record.key()) == null, "准确付款后仅登记独立世界，尚未开门不加载");
        require("source_profile_" + second, record.conquestProfile().equals(ConquestDimensions.get(Level.END.location()).save()),
                "完整末地来源及目录冻结到幻化描述");
        require("independent_seed_" + second, !seeds.containsValue(record.seed()) && record.seed() != player.server.getLevel(Level.END).getSeed(),
                "新世界采用新的独立种子");
        seeds.put(record.id(), record.seed());
        if (second) secondId = record.id(); else { endId = record.id(); endKey = record.key(); }
        finalMoney = ConquestSavedData.get(player.server).account(player.getUUID()).save(); return null;
    }

    private static String gate(ServerPlayer player) {
        var state = RealmRuntime.get(player.server).gates().snapshot(player.getUUID());
        if (state.isEmpty()) {
            if (gateMissingAt < 0) gateMissingAt = player.server.getTickCount();
            if (player.server.getTickCount() - gateMissingAt > 40) throw new IllegalStateException("界门请求已关闭，详见服务端准备日志");
            return "WAIT";
        }
        gateMissingAt = -1;
        if (!state.getBoolean("Ready")) return "WAIT";
        gateFrom = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("From")));
        gateTo = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("To")));
        gateOrigin = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Feet")));
        gateDestination = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Destination")));
        gateNormal = Direction.byName(state.getString("Normal"));
        gateFloor = player.server.getLevel(gateTo).getBlockState(BlockPos.containing(gateDestination).below()).getBlock();
        require("ready_" + gateTo.location(), state.getInt("Progress") == 100 && gateFrom.equals(homeKey),
                "家园正式界门完成预热并面向实际目标世界"); return null;
    }

    private static String entered(ServerPlayer player) {
        if (!player.level().dimension().equals(endKey) || !player.onGround()) return "WAIT";
        var record = RealmSavedData.get(player.server).get(endId); var level = player.serverLevel();
        require("end_identity", level instanceof RealmServerLevel && level.getDragonFight() != null
                && level.getSeed() == record.seed() && level.getChunkSource().getGenerator() != player.server.getLevel(Level.END).getChunkSource().getGenerator(),
                "步行穿门抵达独立末地，生成器、种子和龙战均属于实际世界");
        require("end_landing", level.getSharedSpawnPos().getX() == ServerLevel.END_SPAWN_POINT.getX()
                && level.getSharedSpawnPos().getZ() == 0 && level.getSharedSpawnPos().getY() >= ServerLevel.END_SPAWN_POINT.getY()
                && level.getSharedSpawnAngle() == Direction.WEST.toYRot(), "东侧入口高于近处崖面，面朝主岛且避开中央龙战出口");
        observe(player, new Vec3(0.5, 90, 45.5), false); return null;
    }

    private static String firstDragon(ServerPlayer player) {
        var fight = player.serverLevel().getDragonFight(); var dragon = dragon(player);
        if (dragon == null) return "WAIT";
        var state = fight.saveData(); firstDragon = dragon.getUUID();
        firstGateways = List.copyOf(state.gateways().orElseThrow()); podium = state.exitPortalLocation().orElseThrow();
        require("first_natural_dragon", !state.dragonKilled() && !state.previouslyKilled() && !state.needsStateScanning()
                && firstGateways.size() == 20 && player.serverLevel().getDragons().size() == 1,
                "原版龙战自然生成首条龙，没有注入龙实体或提前杀龙状态");
        nativeUnchanged(player, "first_dragon"); return null;
    }

    private static String saveDragon(ServerPlayer player, boolean reborn) {
        UUID expected = reborn ? nextDragon : firstDragon;
        var saved = savedFight(RealmSavedData.get(player.server).get(endId));
        require("capture_before_world_save_" + reborn, saved.dragonUUID().orElseThrow().equals(expected) && !saved.dragonKilled(),
                "主账本先保存时也能直接捕获正在运行的龙 UUID");
        player.server.saveEverything(false, true, true); nativeUnchanged(player, "saved_" + reborn); return null;
    }

    private static String restored(ServerPlayer player, boolean reborn, boolean attack) {
        if (!player.level().dimension().equals(endKey) || dragon(player) == null) return "WAIT";
        UUID expected = reborn ? nextDragon : firstDragon;
        require("dragon_restart_" + reborn, expected.equals(dragon(player).getUUID())
                && player.serverLevel().getDragons().size() == 1 && !player.serverLevel().getDragonFight().saveData().dragonKilled(),
                "真实停服重开保留同一条龙，不重建或复制龙战");
        require("money_restart_" + reborn, finalMoney.equals(ConquestSavedData.get(player.server).account(player.getUUID()).save()),
                "重开没有重复收取造界费用");
        nativeUnchanged(player, "restart_" + reborn);
        if (attack) {
            var dragon = dragon(player); dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            dragon.setDeltaMovement(Vec3.ZERO);
            player.getAttribute(Attributes.ATTACK_DAMAGE).addTransientModifier(new AttributeModifier(STRIKE, 2048,
                    AttributeModifier.Operation.ADD_VALUE));
            player.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD)); inventory(player);
        } else observe(player, new Vec3(0.5, 90, 45.5), false);
        return null;
    }

    private static String prepareStrike(ServerPlayer player) {
        var dragon = dragon(player);
        if (dragon == null || dragon.tickCount < 20) return "WAIT";
        observe(player, dragon.head.getBoundingBox().getCenter().add(2, -1.62, 0), false);
        strikeAt = player.server.getTickCount();
        return null;
    }

    private static String attacked(ServerPlayer player) {
        var dragon = dragon(player);
        if (dragon != null && dragon.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.DYING && !dragon.isDeadOrDying()) {
            if (player.server.getTickCount() - strikeAt < 60) return "WAIT";
            throw new IllegalStateException("实际攻击尚未伤龙：health=" + dragon.getHealth() + ", attack="
                    + player.getAttributeValue(Attributes.ATTACK_DAMAGE) + ", player=" + player.getEyePosition()
                    + ", head=" + dragon.head.getBoundingBox() + ", phase=" + dragon.getPhaseManager().getCurrentPhase().getPhase());
        }
        require("client_attack_killed", dragon != null && (dragon.isDeadOrDying()
                || dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING),
                "客户端普通攻击经真实玩家伤害进入原版死亡动画");
        player.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(STRIKE); return null;
    }

    private static String victory(ServerPlayer player) {
        var level = player.serverLevel(); var state = level.getDragonFight().saveData();
        if (!state.dragonKilled()) return "WAIT";
        var remaining = state.gateways().orElseThrow();
        require("first_victory", state.previouslyKilled() && remaining.size() == 19, "首条龙死亡后只消耗一个外岛折跃门编号");
        int used = firstGateways.stream().filter(id -> !remaining.contains(id)).findFirst().orElseThrow();
        gateway = new BlockPos((int) Math.floor(96 * Math.cos(2 * (-Math.PI + Math.PI / 20 * used))), 75,
                (int) Math.floor(96 * Math.sin(2 * (-Math.PI + Math.PI / 20 * used))));
        require("vanilla_victory_blocks", level.getBlockState(podium.west()).is(Blocks.END_PORTAL)
                && level.getBlockState(podium.above(4)).is(Blocks.DRAGON_EGG) && level.getBlockState(gateway).is(Blocks.END_GATEWAY),
                "真实生成中央出口、龙蛋和对应外岛折跃门");
        nativeUnchanged(player, "victory"); return null;
    }

    private static String prepareExit(ServerPlayer player) {
        var level = player.serverLevel();
        if (pig == null) {
            var animal = EntityType.PIG.create(level);
            animal.setPersistenceRequired(); animal.moveTo(Vec3.atBottomCenterOf(podium.east().above())); pig = animal.getUUID();
            pigAt = player.server.getTickCount();
            require("exit_entity_fixture", level.addFreshEntity(animal), "在真实中央出口上方安排正常活动的猪，由实际下落触发门户");
        }
        var home = player.server.getLevel(homeKey);
        if (home == null || home.getEntity(pig) == null) {
            if (player.server.getTickCount() - pigAt > 160) throw new IllegalStateException("出口实体未返回："
                    + level.getEntity(pig) + ", pending=" + RealmRuntime.get(player.server).returns().pending(pig));
            return "WAIT";
        }
        player.setGameMode(GameType.SURVIVAL); player.setInvulnerable(true);
        player.getAbilities().flying = false; player.getAbilities().mayfly = false; player.onUpdateAbilities();
        Vec3 at = Vec3.atBottomCenterOf(podium.west(3).above());
        player.teleportTo(level, at.x, at.y, at.z, -90, 0); player.setDeltaMovement(Vec3.ZERO); return null;
    }

    private static String returnedWithPig(ServerPlayer player) {
        if (!player.level().dimension().equals(homeKey) || player.serverLevel().getEntity(pig) == null) return "WAIT";
        require("native_exit_returns_home", !RealmRuntime.get(player.server).returns().pending(player.getUUID())
                && player.position().distanceToSqr(HOME) < 100, "玩家正常进入中央出口，返回实际家园来源锚点");
        require("native_exit_entity_identity", player.server.getLevel(endKey).getEntity(pig) == null
                && player.serverLevel().getEntity(pig).getType() == EntityType.PIG,
                "普通实体经过原版出口后保留 UUID，未留副本或误入原生末地");
        nativeUnchanged(player, "native_exit"); return null;
    }

    private static String secondDragon(ServerPlayer player) {
        var worlds = RealmSavedData.get(player.server); var second = worlds.get(secondId);
        if (!player.level().dimension().equals(second.key()) || dragon(player) == null) return "WAIT";
        var state = player.serverLevel().getDragonFight().saveData();
        if (!RealmRuntime.get(player.server).sleep(worlds.get(endId).dimension())) return "WAIT";
        require("second_dragon_independent", !state.dragonKilled() && !state.previouslyKilled()
                && state.gateways().orElseThrow().size() == 20 && !dragon(player).getUUID().equals(firstDragon),
                "第二个独立种子末地保留首杀、新龙 UUID 与完整折跃门配额");
        require("first_end_sleeps", player.server.getLevel(endKey) == null && savedFight(worlds.get(endId)).dragonKilled(),
                "首个末地保存已杀龙状态并关闭存储");
        secondDragonState = encode(state); observe(player, new Vec3(0.5, 90, 45.5), false); return null;
    }

    private static String returnedHome(ServerPlayer player) {
        if (!player.level().dimension().equals(homeKey)) return "WAIT";
        require("channel_returns_home", !RealmRuntime.get(player.server).returns().pending(player.getUUID()),
                "正式持续撤返已返回家园并释放请求"); home(player); return null;
    }

    private static String revisit(ServerPlayer player) {
        if (!player.level().dimension().equals(endKey)) return "WAIT";
        var state = player.serverLevel().getDragonFight().saveData();
        require("killed_end_revisited", state.dragonKilled() && state.previouslyKilled() && state.gateways().orElseThrow().size() == 19,
                "通过正式界门重访保留首杀及折跃门进度");
        player.getInventory().setItem(1, new ItemStack(Items.ENDER_PEARL, 16)); inventory(player);
        aimGateway(player, gateway); return null;
    }

    private static void aimGateway(ServerPlayer player, BlockPos target) {
        pearlsBefore = player.getInventory().countItem(Items.ENDER_PEARL);
        observe(player, Vec3.atCenterOf(target).add(3, -1.62, 0), true);
    }

    private static String outerIslands(ServerPlayer player) {
        if (player.position().horizontalDistanceSqr() < 512 * 512) return "WAIT";
        require("outer_same_world", player.level().dimension().equals(endKey)
                && player.getInventory().countItem(Items.ENDER_PEARL) == pearlsBefore - 1,
                "消耗一颗真实末影珍珠，经原版折跃门抵达同一私人末地外岛");
        var portal = (TheEndGatewayBlockEntity) player.serverLevel().getBlockEntity(gateway);
        outerGateway = NbtUtils.readBlockPos(portal.saveCustomOnly(player.registryAccess()), "exit_portal").orElseThrow();
        require("outer_return_gateway", player.serverLevel().getBlockState(outerGateway).is(Blocks.END_GATEWAY),
                "原版在实际外岛生成可返回的折跃门");
        outerGround = player.serverLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                outerGateway.east(4)).below();
        require("outer_island_ground", player.level().getBlockState(outerGround).is(Blocks.END_STONE),
                "外岛折跃门旁存在实际生成的末地石地面，取景等待该区段完成绘制");
        observe(player, Vec3.atCenterOf(outerGateway).add(14, 14, 14), true); return null;
    }

    private static String islandReturn(ServerPlayer player) {
        if (player.position().horizontalDistanceSqr() > 160 * 160) return "WAIT";
        require("outer_return_same_world", player.level().dimension().equals(endKey)
                && player.getInventory().countItem(Items.ENDER_PEARL) == pearlsBefore - 1,
                "再消耗一颗珍珠由外岛原版门返回同一主岛");
        player.getInventory().setItem(2, new ItemStack(Items.END_CRYSTAL, 4)); inventory(player); return null;
    }

    private static String crystal(ServerPlayer player) {
        Direction direction = List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST).get(crystalIndex);
        crystalBase = podium.relative(direction, 3);
        require("crystal_base_" + crystalIndex, player.level().getBlockState(crystalBase).is(Blocks.BEDROCK),
                "使用原版中央出口的实际基岩，不补放测试底座");
        observe(player, Vec3.atBottomCenterOf(crystalBase.above()).add(Vec3.atLowerCornerOf(direction.getNormal()).scale(2.7)), true);
        return null;
    }

    private static String placedCrystal(ServerPlayer player) {
        if (player.getInventory().countItem(Items.END_CRYSTAL) != 3 - crystalIndex) return "WAIT";
        var placed = player.serverLevel().getEntitiesOfClass(EndCrystal.class, new AABB(crystalBase.above()).inflate(0.2));
        require("crystal_payment_" + crystalIndex, placed.size() == 1 && crystals.add(placed.getFirst().getUUID()),
                "真实右键消耗一颗物品并生成一个新水晶实体"); crystalIndex++; return null;
    }

    private static String saveRespawn(ServerPlayer player) {
        if (!recoveryChecked) {
            RealmEndRecoveryScenario.breakDuringRestore(player, crystals);
            recoveryChecked = true; return "VERIFY_MISSING";
        }
        require("respawn_started", player.serverLevel().getDragonFight().saveData().isRespawning()
                && player.getInventory().countItem(Items.END_CRYSTAL) == 0, "四颗付出物品触发原版复活流程");
        require("respawn_captured", savedFight(RealmSavedData.get(player.server).get(endId)).isRespawning(),
                "正在复活的状态进入私人世界数据，不依赖原版恒为 false 的字段");
        observe(player, Vec3.atCenterOf(podium).add(20, 17, 20), false);
        player.server.saveEverything(false, true, true); nativeUnchanged(player, "respawn_save"); return null;
    }

    private static String restoredRespawn(ServerPlayer player) {
        if (!player.level().dimension().equals(endKey) || crystals.stream().anyMatch(id -> player.serverLevel().getEntity(id) == null)) return "WAIT";
        require("respawn_restart", player.serverLevel().getDragonFight().saveData().isRespawning()
                && crystals.size() == 4 && player.getInventory().countItem(Items.END_CRYSTAL) == 0,
                "实际关闭重开恢复复活流程与原四个水晶 UUID，没有退款或复制水晶；state="
                        + player.serverLevel().getDragonFight().saveData());
        observe(player, Vec3.atCenterOf(podium).add(20, 17, 20), false); return null;
    }

    private static String respawned(ServerPlayer player) {
        var dragon = dragon(player); var state = player.serverLevel().getDragonFight().saveData();
        if (dragon == null || state.isRespawning() || state.dragonKilled()) return "WAIT";
        nextDragon = dragon.getUUID();
        require("one_reborn_dragon", !firstDragon.equals(nextDragon) && player.serverLevel().getDragons().size() == 1
                && crystals.stream().noneMatch(id -> player.serverLevel().getEntity(id) != null),
                "原版复活完成后四水晶消失，只出现一个新 UUID 的龙");
        require("reborn_progress", state.previouslyKilled() && state.gateways().orElseThrow().size() == 19,
                "复活不重置首杀、不补充已消耗折跃门");
        nativeUnchanged(player, "reborn"); return null;
    }

    private static String finished(ServerPlayer player) {
        if (!player.level().dimension().equals(homeKey)) return "WAIT";
        var worlds = RealmSavedData.get(player.server); var runtime = RealmRuntime.get(player.server);
        for (var record : worlds.worlds()) if (!record.id().equals(homeId) && !runtime.sleep(record.dimension())) return "WAIT";
        require("native_nether_return", !runtime.returns().pending(player.getUUID()) && runtime.gates().count() == 0 && runtime.activeCount() == 1,
                "步行进入点燃的原版下界框架后返回家园，离开世界保存卸载，门与撤返请求释放");
        require("second_dragon_preserved", secondDragonState.equals(encode(savedFight(worlds.get(secondId)))),
                "第一世界杀龙、复活和重开未改变第二个末地的龙战");
        require("all_identities_preserved", worlds.worlds().size() == 5
                && seeds.entrySet().stream().allMatch(entry -> worlds.get(entry.getKey()).seed() == entry.getValue()),
                "五个世界保持各自身份和种子，没有隐式增建维度");
        require("original_home_building", player.level().getBlockState(RealmFabricationScenario.GOLD).is(Blocks.GOLD_BLOCK),
                "全部末地操作后原家园建筑仍在");
        require("final_payment", finalMoney.equals(ConquestSavedData.get(player.server).account(player.getUUID()).save())
                && ConquestSavedData.get(player.server).realmCreations().pending().isEmpty(), "无重复扣费或未完成造界订单");
        player.server.saveEverything(false, true, true); nativeUnchanged(player, "finished");
        player.setInvulnerable(false); return null;
    }

    private static void home(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL); player.setInvulnerable(false);
        player.getAbilities().flying = false; player.getAbilities().mayfly = false; player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), HOME.x, HOME.y, HOME.z, 180, 0); player.setDeltaMovement(Vec3.ZERO);
    }

    private static void observe(ServerPlayer player, Vec3 at, boolean survival) {
        player.setGameMode(survival ? GameType.SURVIVAL : GameType.CREATIVE); player.setInvulnerable(true);
        player.getAbilities().mayfly = true; player.getAbilities().flying = true; player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, player.getYRot(), 0);
        player.setDeltaMovement(Vec3.ZERO); player.fallDistance = 0;
    }

    private static void inventory(ServerPlayer player) { player.getInventory().setChanged(); player.containerMenu.broadcastChanges(); }
    private static EnderDragon dragon(ServerPlayer player) {
        var fight = player.serverLevel().getDragonFight();
        return fight != null && fight.getDragonUUID() != null && player.serverLevel().getEntity(fight.getDragonUUID()) instanceof EnderDragon dragon ? dragon : null;
    }
    private static EndDragonFight.Data savedFight(RealmRecord record) {
        return EndDragonFight.Data.CODEC.parse(NbtOps.INSTANCE, record.save().getCompound("WorldData").getCompound("DragonFight")).getOrThrow();
    }
    private static CompoundTag encode(EndDragonFight.Data state) { return (CompoundTag) EndDragonFight.Data.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow(); }
    private static CompoundTag stableConquest(ServerPlayer player, ResourceLocation dimension) {
        var state = ConquestSavedData.get(player.server).dimension(dimension).save();
        state.remove("LastSettlement"); state.remove("Presence"); return state;
    }
    private static void nativeUnchanged(ServerPlayer player, String phase) {
        require("native_dragon_" + phase, nativeDragon.equals(encode(player.server.getWorldData().endDragonFightData()))
                && nativeDragon.equals(encode(player.server.getLevel(Level.END).getDragonFight().saveData())),
                "原生末地的运行龙战与主存档龙战均未被私人末地改写");
        require("native_conquest_" + phase, nativeConquests.entrySet().stream().allMatch(entry -> entry.getValue().equals(stableConquest(player, entry.getKey()))),
                "原生三维度阶段、产权和永久缺失均保持原状");
        require("native_terrain_" + phase, nativeTerrain.entrySet().stream().allMatch(entry -> player.server.overworld().getBlockState(entry.getKey()).equals(entry.getValue())),
                "原世界回程点附近采样地形保持原状");
    }
    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }
}
