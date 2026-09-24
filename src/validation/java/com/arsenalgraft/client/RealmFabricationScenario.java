package com.arsenalgraft.client;

import com.arsenalgraft.realm.*;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 自然地面上的正式造界流程；仅资格和待付材料为夹具，不注入目标世界或传送结果。 */
final class RealmFabricationScenario {
    static final String PREFIX = "realmFabricationShot";
    static final BlockPos GOLD = new BlockPos(3, 80, -3);
    static volatile UUID homeId, earthId, netherId, homeOrder, frame;
    static volatile ResourceKey<Level> from, to;
    static volatile Vec3 origin, destination, nativeGate;
    static volatile Direction normal, destinationNormal;
    static volatile net.minecraft.world.level.block.Block destinationFloor;
    static volatile boolean gateReady;
    private static Map<ResourceLocation, Long> price, before;
    private static CompoundTag savedMoney;
    private static final Map<BlockPos, BlockState> natural = new LinkedHashMap<>();
    private static final Map<UUID, Long> seeds = new LinkedHashMap<>();
    private static RealmArrival nativeReturn;
    private static long recallAt;
    private static volatile BlockPos churnAt;
    private static volatile int churnBefore = -1;
    private static boolean naturalChosen;
    private static long naturalSampleAt;


    private RealmFabricationScenario() {}

    /** 从门这一侧挖掉界域入口旁一块已勘测的地表：按真实玩家身份触发方块破坏事件，再挖掉它。 */
    static String churn(ServerPlayer player) {
        var level = player.server.getLevel(to);
        if (level == null) return "门后的界域没有加载，无法验证新鲜度";
        var runtime = RealmRuntime.get(player.server);
        BlockPos base = BlockPos.containing(destination);
        BlockPos pos = runtime.surveyedNear(to, base.getX() + 4, base.getZ(), 12);
        if (pos == null) return "门后那片还没有已勘测的格，无法验证新鲜度";
        churnBefore = runtime.surveyCell(to, pos.getX(), pos.getZ());
        BlockState state = level.getBlockState(pos);
        if (net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, pos, state, player)).isCanceled())
            return "沙盘新鲜度夹具：破坏事件被保护规则拒绝";
        if (!level.destroyBlock(pos, false)) return "沙盘新鲜度夹具：目标格没有挖掉 " + pos;
        churnAt = pos;
        return null;
    }

    /** 客户端缓存里对应格现在的值（新鲜度断言的判据就是它）。 */
    static int churnCellOnClient() {
        if (churnAt == null) return churnBefore;
        var snapshot = SandboxClientCache.get(to.location());
        return snapshot == null ? churnBefore : snapshot.grid().cellAt(churnAt.getX(), churnAt.getZ());
    }

    static int churnBeforeValue() { return churnBefore; }

    static String setup(ServerPlayer player) {
        var level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, player.server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.setDayTime(6000);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent(); player.getInventory().setItem(0, new ItemStack(Items.GOLD_BLOCK, 8));
        if (!naturalChosen && !chooseNaturalSite(player, level)) return "WAIT";
        if (!naturalSampleReady(player, level)) return "WAIT";
        for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-10, -2, -12), player.blockPosition().offset(10, 7, 6)))
            natural.put(pos.immutable(), level.getBlockState(pos));
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges(); ConquestRuntime.sync(player);
        require("fixture_scope", true, "后续 S1 资格和付款材料为显式夹具；所有造界、门、研究、放置和撤返由正式客户端操作完成");
        return null;
    }

    private static boolean chooseNaturalSite(ServerPlayer player, ServerLevel level) {
        BlockPos start = player.blockPosition();
        for (int ring = 0; ring <= 24; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
            BlockPos column = start.offset(x * 4, 0, z * 4);
            if (!level.hasChunkAt(column)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            var place = new RealmGatePlacement(feet.north(5), Direction.SOUTH);
            if (!place.clear(level) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !level.noCollision(player.getDimensions(player.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(feet)))) continue;
            player.teleportTo(level, feet.getX() + 0.5, y, feet.getZ() + 0.5, 180, 0);
            nativeGate = place.center();
            naturalChosen = true;
            naturalSampleAt = 0;
            require("natural_gate_site", true, "仅在已加载的自然地形寻找小块平地，没有预清理或铺设原世界地面");
            return true;
        }
        require("natural_gate_site", false, "仅在已加载的自然地形寻找小块平地，没有预清理或铺设原世界地面");
        return false;
    }

    private static boolean naturalSampleReady(ServerPlayer player, ServerLevel level) {
        BlockPos min = player.blockPosition().offset(-10, -2, -12), max = player.blockPosition().offset(10, 7, 6);
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++)
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        if (naturalSampleAt == 0) naturalSampleAt = player.server.getTickCount() + 20;
        return player.server.getTickCount() >= naturalSampleAt;
    }

    static String qualify(ServerPlayer player) {
        require("locked_rejected", RealmSavedData.get(player.server).worlds().isEmpty(), "无 S1 资格的造界请求没有创建世界或扣费");
        var data = ConquestSavedData.get(player.server);
        data.victory(Level.OVERWORLD.location(), 1, List.of(player.getUUID()));
        data.transfer(Level.OVERWORLD.location(), player.getUUID(), player.getUUID(), new UUID(0, 9933));
        Map<ResourceLocation, Long> clear = new LinkedHashMap<>();
        data.account(player.getUUID()).balances().forEach((id, balance) -> clear.put(id, balance.whole()));
        data.account(player.getUUID()).pay(clear);
        require("qualification_without_shares", data.dimension(Level.OVERWORLD.location()).heldUnits(player.getUUID()) == 0
                && RealmFabrication.unlocked(data, player.getUUID()), "失去原世界份额仍保留自己的造界出路");
        ConquestRuntime.sync(player);
        com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "造界目录缓存回归");
        return null;
    }

    static String homeFunds(ServerPlayer player) {
        require("unfunded_rejected", RealmSavedData.get(player.server).worlds().isEmpty(), "资格已取得但材料不足时不创建世界");
        return fund(player, RealmFabrication.HOME_COST);
    }
    static String fund(ServerPlayer player, Map<ResourceLocation, Long> costs) {
        var data = ConquestSavedData.get(player.server);
        costs.forEach((id, count) -> data.account(player.getUUID()).credit(id, count));
        price = Map.copyOf(costs); before = money(player);
        data.setDirty(); ConquestRuntime.sync(player);
        return null;
    }
    private static Map<ResourceLocation, Long> money(ServerPlayer player) {
        Map<ResourceLocation, Long> values = new LinkedHashMap<>();
        ConquestSavedData.get(player.server).account(player.getUUID()).balances().forEach((id, balance) -> values.put(id, balance.whole()));
        return values;
    }
    private static void payment(ServerPlayer player, String name) {
        var after = money(player);
        for (var entry : price.entrySet()) require(name + "_paid_" + entry.getKey(),
                before.getOrDefault(entry.getKey(), 0L) - after.getOrDefault(entry.getKey(), 0L) == entry.getValue(),
                "正式账户准确支付 " + entry.getValue() + " 份 " + entry.getKey());
    }

    static String created(ServerPlayer player, RealmRecord.Kind kind, ResourceLocation source) {
        var worlds = RealmSavedData.get(player.server);
        var record = worlds.worlds().stream().filter(world -> world.owner().equals(player.getUUID())
                && world.kind() == kind && world.source().equals(source)).findFirst().orElse(null);
        if (record == null) return "WAIT";
        payment(player, kind + "_" + source);
        require("descriptor_before_loading_" + source, player.server.getLevel(record.key()) == null,
                "付款只登记持久身份，尚未开门时不加载目标世界");
        require("frozen_profile_" + source, record.conquestProfile().equals(ConquestDimensions.get(source).save()),
                "本次世界保存其完整来源目录与战斗配置");
        seeds.put(record.id(), record.seed());
        if (kind == RealmRecord.Kind.HOME) {
            homeId = record.id();
            var orders = ConquestSavedData.get(player.server).realmCreations().save().getList("Orders", Tag.TAG_COMPOUND);
            homeOrder = orders.getCompound(0).getUUID("Order"); savedMoney = ConquestSavedData.get(player.server).account(player.getUUID()).save();
        } else if (source.equals(Level.OVERWORLD.location())) earthId = record.id(); else netherId = record.id();
        return null;
    }
    static String repeatedHome(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        require("home_idempotent", RealmSavedData.get(player.server).worlds().size() == 1
                && data.realmCreations().home(player.getUUID()).equals(homeId) && data.realmCreations().pending().isEmpty()
                && savedMoney.equals(data.account(player.getUUID()).save()), "重发相同订单不创建第二个家园，也不重复扣费");
        return null;
    }

    static String gate(ServerPlayer player) {
        CompoundTag state = RealmRuntime.get(player.server).gates().snapshot(player.getUUID());
        if (state.isEmpty()) return "WAIT";
        from = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("From")));
        to = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("To")));
        origin = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Feet")));
        normal = Direction.byName(state.getString("Normal")); frame = state.getUUID("Frame");
        gateReady = state.getBoolean("Ready");
        if (!gateReady) return "WAIT";
        destination = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Destination")));
        destinationNormal = Direction.byName(state.getString("DestinationNormal"));
        destinationFloor = player.server.getLevel(to).getBlockState(BlockPos.containing(destination).below()).getBlock();
        require("gate_ready_" + to.location(), player.server.getLevel(to) != null && state.getInt("Progress") == 100,
                "真实目标世界及入口准备完成后门才就绪");
        return null;
    }
    static String entered(ServerPlayer player, boolean forward) {
        var expected = forward ? to : from;
        if (!player.level().dimension().equals(expected) || !player.onGround()) return "WAIT";
        require("walked_" + expected.location(), player.onGround() && player.getY() > player.level().getMinBuildHeight(),
                "玩家使用普通移动输入穿门后落在真实地面，未调用测试传送");
        if (forward && !expected.equals(RealmSavedData.get(player.server).get(homeId).key())) {
            var conquest = ConquestSavedData.get(player.server).dimension(expected.location());
            var world = RealmSavedData.get(player.server).get(expected.location());
            require("independent_conquest_" + world.source(), conquest.stage() == 0 && conquest.units().isEmpty()
                    && conquest.source().equals(world.source()) && !world.source().equals(conquest.dimension()),
                    "幻化使用同源规则，但实际世界的阶段和产权不复制原维度");
            if (world.source().equals(Level.NETHER.location())) require("nether_rules", player.level().dimensionType().hasCeiling(),
                    "下界幻化保留下界维度类型和低顶规则");
        }
        return null;
    }
    static String goldPlaced(ServerPlayer player) {
        if (!player.serverLevel().getBlockState(GOLD).is(Blocks.GOLD_BLOCK)) return "WAIT";
        require("actual_home_build", player.getInventory().countItem(Items.GOLD_BLOCK) == 7,
                "真实客户端放置家园建筑，背包确实消耗一个金块");
        return null;
    }

    static String prepareResearch(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        data.realmCreations().remember(Level.NETHER.location()); data.setDirty();
        require("research_history", !data.realmCreations().imprints(player.getUUID()).contains(Level.NETHER.location()),
                "全服历史发现为夹具，玩家尚未得到下界印记");
        return fund(player, RealmFabrication.RESEARCH_COST);
    }
    static String researched(ServerPlayer player) {
        if (!ConquestSavedData.get(player.server).realmCreations().imprints(player.getUUID()).contains(Level.NETHER.location())) return "WAIT";
        payment(player, "research"); return null;
    }
    static String sleeping(ServerPlayer player, boolean all) {
        var worlds = RealmSavedData.get(player.server); var runtime = RealmRuntime.get(player.server);
        for (UUID id : List.of(earthId, netherId)) if (!runtime.sleep(worlds.get(id).dimension())) return "WAIT";
        if (all && !runtime.sleep(worlds.get(homeId).dimension())) return "WAIT";
        require("sleep_" + all, runtime.activeCount() == (all ? 0 : 1), "离开并关闭门后，空世界保存卸载，家园只在有人时保持活动");
        return null;
    }
    static String beforeRecall(ServerPlayer player) {
        nativeReturn = RealmSavedData.get(player.server).nativeReturn(player.getUUID());
        recallAt = player.server.getTickCount();
        require("native_anchor", nativeReturn != null && nativeReturn.dimension().equals(Level.OVERWORLD.location()),
                "多次家园与幻化往返仍保存最初的原生世界回程");
        return null;
    }
    static String recalled(ServerPlayer player) {
        if (!player.level().dimension().equals(Level.OVERWORLD)) return "WAIT";
        require("safe_recall", player.blockPosition().distSqr(nativeReturn.feet()) < 12 * 12 && player.server.getTickCount() - recallAt >= 100
                && !RealmRuntime.get(player.server).returns().pending(player.getUUID()), "持续撤返抵达已保存的原生锚点，没有陷入家园与幻化的循环");
        List<String> drift = new java.util.ArrayList<>();
        int driftCount = 0;
        for (var entry : natural.entrySet()) {
            BlockState now = player.server.overworld().getBlockState(entry.getKey());
            if (now.equals(entry.getValue())) continue;
            driftCount++;
            if (drift.size() < 4) drift.add(entry.getKey().toShortString() + " " + entry.getValue() + "→" + now);
        }
        require("native_terrain_unchanged", driftCount == 0, "原世界选址区域的全部采样方块与开门前一致（共采样 "
                + natural.size() + " 格，实测 " + driftCount + " 处不同：" + String.join("；", drift) + "）");
        var data = ConquestSavedData.get(player.server);
        require("native_conquest_unchanged", data.dimension(Level.OVERWORLD.location()).stage() == 1
                && data.dimension(Level.NETHER.location()).stage() == 0 && data.dimension(Level.OVERWORLD.location()).losses().isEmpty()
                && data.dimension(Level.NETHER.location()).losses().isEmpty(), "幻化、研究和往返没有改动原维度阶段或永久缺失");
        savedMoney = data.account(player.getUUID()).save(); data.flush(player.server);
        return null;
    }
    static String reopened(ServerPlayer player) {
        var worlds = RealmSavedData.get(player.server); var data = ConquestSavedData.get(player.server);
        require("reopen_dormant", worlds.worlds().size() == 3 && RealmRuntime.get(player.server).activeCount() == 0,
                "真实关闭重开后仅恢复三个世界描述，不主动加载无人世界");
        require("reopen_money", data.account(player.getUUID()).save().equals(savedMoney) && data.realmCreations().pending().isEmpty(),
                "造界费用与完成订单保持，没有再次付款或未完成物化");
        for (var entry : seeds.entrySet()) require("reopen_seed_" + entry.getKey(), worlds.get(entry.getKey()).seed() == entry.getValue(),
                "重开保留最初世界身份和种子");
        require("reopen_imprints", data.realmCreations().imprints(player.getUUID()).containsAll(List.of(Level.OVERWORLD.location(), Level.NETHER.location()))
                && nativeReturn.equals(worlds.nativeReturn(player.getUUID())), "勘探印记、研究结果和原生返回点均已保存");
        return null;
    }
    static String restoredHome(ServerPlayer player) {
        if (!player.level().dimension().equals(RealmSavedData.get(player.server).get(homeId).key())) return "WAIT";
        require("home_build_restored", player.serverLevel().getBlockState(GOLD).is(Blocks.GOLD_BLOCK)
                && player.getInventory().countItem(Items.GOLD_BLOCK) == 7, "重访保留真实放置的金块及随身余量，没有重建或重置家园");
        return null;
    }
    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }
}
