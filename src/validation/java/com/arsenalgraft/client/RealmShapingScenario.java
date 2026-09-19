package com.arsenalgraft.client;

import com.arsenalgraft.realm.*;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 从已验证的造界原样存档续接；材料和初始站位是夹具，塑形全走正式操作。 */
final class RealmShapingScenario {
    static final String PREFIX = "realmShapingShot";
    static final Vec3 START = new Vec3(1.5, 80, -3.5), DIG_START = new Vec3(2.5, 80, -9.5), OUTSIDE = new Vec3(1.5, 80, 2.5);
    static final BlockPos PLOT = new BlockPos(0, 77, -16), GOLD = new BlockPos(1, 79, -6), HOLE = new BlockPos(2, 79, -12), GRASS = new BlockPos(4, 80, -5);
    static volatile UUID homeId;
    static volatile boolean stoppedDuringWork;
    static volatile RealmWorkLedger.Work terrain;
    static volatile CompoundTag invoice;
    private static CompoundTag moneyBefore, finalMoney;
    private static long sequenceBefore;
    private static int goldBefore;
    private static final Map<BlockPos, BlockState> original = new LinkedHashMap<>(), nativeTerrain = new LinkedHashMap<>();
    private static final Map<UUID, Long> identities = new LinkedHashMap<>();

    private RealmShapingScenario() {}

    static String setup(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server); var worlds = RealmSavedData.get(player.server);
        homeId = data.realmCreations().home(player.getUUID());
        require("fixture_home", homeId != null && worlds.get(homeId).key().equals(player.level().dimension()) && worlds.worlds().size() == 3,
                "续接第 06 轮原样家园与两个幻化描述，没有在测试中重新创建世界");
        worlds.worlds().forEach(record -> identities.put(record.id(), record.seed()));
        require("original_building", player.level().getBlockState(RealmFabricationScenario.GOLD).is(Blocks.GOLD_BLOCK), "上一轮玩家亲手放置的家园金块仍在");
        require("source_imprint", data.realmCreations().imprints(player.getUUID()).contains(Level.OVERWORLD.location()), "真实造界轮次留下的来源印记可用于塑形");
        var account = data.account(player.getUUID()); Map<ResourceLocation, Long> balance = new LinkedHashMap<>();
        account.balances().forEach((item, value) -> balance.put(item, value.whole())); account.pay(balance); data.setDirty();
        player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
        player.getInventory().setItem(2, new ItemStack(Items.DIAMOND_SHOVEL));
        player.getInventory().setItem(3, new ItemStack(Items.GRASS_BLOCK));
        goldBefore = player.getInventory().countItem(Items.GOLD_BLOCK);
        player.teleportTo(player.serverLevel(), START.x, START.y, START.z, 180, 0);
        var nativeWorld = player.server.overworld();
        nativeWorld.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        nativeWorld.setWeatherParameters(Integer.MAX_VALUE, 0, false, false);
        var point = worlds.nativeReturn(player.getUUID()).feet();
        for (BlockPos pos : BlockPos.betweenClosed(point.offset(-5, -2, -5), point.offset(5, 4, 5))) nativeTerrain.put(pos.immutable(), nativeWorld.getBlockState(pos));
        require("fixture_scope", true, "工具、草方块、每笔待付材料和初始站位为显式夹具；挖掘、放置、报价、付款、跳跃、行走及两次退出重开均为真实客户端操作");
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges(); ConquestRuntime.sync(player);
        return null;
    }

    static String unfunded(ServerPlayer player) {
        require("unfunded_rejected", ConquestSavedData.get(player.server).realmWorks().pending().isEmpty()
                && RealmSavedData.get(player.server).get(homeId).editSequence() == 0, "缺料的正式施工请求没有生成订单或修改世界");
        return fund(player);
    }

    static String fund(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        for (Tag value : invoice.getList("Costs", Tag.TAG_COMPOUND)) {
            var cost = (CompoundTag) value; var item = ResourceLocation.parse(cost.getString("Item"));
            data.account(player.getUUID()).credit(item, Math.max(0, cost.getLong("Count") - data.account(player.getUUID()).count(item)));
        }
        moneyBefore = data.account(player.getUUID()).save(); sequenceBefore = RealmSavedData.get(player.server).get(homeId).editSequence();
        data.setDirty(); ConquestRuntime.sync(player); return null;
    }

    static String placed(ServerPlayer player) {
        if (!player.level().getBlockState(GOLD).is(Blocks.GOLD_BLOCK)) return "WAIT";
        require("gold_paid", player.getInventory().countItem(Items.GOLD_BLOCK) == goldBefore - 1, "报价之后用真实背包金块填入选区，确实消耗一件建筑材料");
        return null;
    }

    static String stale(ServerPlayer player) {
        require("changed_quote_rejected", ConquestSavedData.get(player.server).realmWorks().pending().isEmpty()
                && RealmSavedData.get(player.server).get(homeId).editSequence() == 0
                && moneyBefore.equals(ConquestSavedData.get(player.server).account(player.getUUID()).save()),
                "材料充足但地形已变化，旧报价被拒绝且未扣费");
        return null;
    }

    static String rememberPlan(ServerPlayer player) {
        moneyBefore = ConquestSavedData.get(player.server).account(player.getUUID()).save();
        sequenceBefore = RealmSavedData.get(player.server).get(homeId).editSequence();
        original.clear();
        for (BlockPos pos : BlockPos.betweenClosed(PLOT, PLOT.offset(15, 2, 15))) original.put(pos.immutable(), player.level().getBlockState(pos));
        require("actual_quote", original.values().stream().filter(BlockState::isAir).count() == invoice.getInt("Blocks"),
                "正式报价数量等于选区真实空气方块数量，不为已有建筑收费");
        return null;
    }

    static String partial(ServerPlayer player) {
        terrain = ConquestSavedData.get(player.server).realmWorks().pending(homeId);
        if (terrain == null) return "WAIT";
        long changed = original.entrySet().stream().filter(entry -> entry.getValue().isAir() && !player.level().getBlockState(entry.getKey()).isAir()).count();
        if (changed == 0) return "WAIT";
        require("partial_construction", changed < terrain.size(), "已付款施工逐批执行，当前仍有未放置的方块");
        require("paid_order", terrain.id().equals(invoice.getUUID("Id")), "客户端确认使用服务端报价的同一订单身份");
        payment(player, "terrain");
        var protectedPos = terrain.position(terrain.cell(0)); var before = player.level().getBlockState(protectedPos);
        require("protected_destroy", !player.serverLevel().destroyBlock(protectedPos, true) && player.level().getBlockState(protectedPos).equals(before),
                "施工中直接破坏入口也被阻止，不移除或掉落已放置方块");
        require("protected_change", !player.serverLevel().setBlock(protectedPos, Blocks.AIR.defaultBlockState(), 3)
                && player.level().getBlockState(protectedPos).equals(before), "其他方块修改入口不能扰动已付款施工区域");
        return null;
    }

    static String recovered(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server); var record = RealmSavedData.get(player.server).get(homeId);
        if (data.realmWorks().pending(homeId) != null || !record.key().equals(player.level().dimension())) return "WAIT";
        require("stopped_with_pending", stoppedDuringWork, "真实停服时施工订单仍未完成，并由重开后的服务器继续执行");
        require("same_order_recovered", data.realmWorks().get(terrain.id()).sameOrder(terrain) && record.editSequence() == terrain.sequence(),
                "重开沿用原付款计划和施工序号");
        payment(player, "recovered_terrain");
        require("paid_cells_restored", original.entrySet().stream().filter(entry -> entry.getValue().isAir()).allMatch(entry ->
                player.level().getBlockState(entry.getKey()).is(entry.getKey().getY() == PLOT.getY() + 2 ? Blocks.DIRT : Blocks.COBBLESTONE)), "原计划全部空格完成付费铺展");
        require("existing_cells_preserved", original.entrySet().stream().filter(entry -> !entry.getValue().isAir()).allMatch(entry ->
                player.level().getBlockState(entry.getKey()).equals(entry.getValue())), "施工保留选区内的全部原有方块");
        require("gold_survived", player.level().getBlockState(GOLD).is(Blocks.GOLD_BLOCK)
                && player.level().getBlockState(RealmFabricationScenario.GOLD).is(Blocks.GOLD_BLOCK), "选区内外的玩家金块均未被覆盖");
        return null;
    }

    static String oldOrderDidNotRefill(ServerPlayer player) {
        require("old_order_no_refill", player.level().getBlockState(HOLE).isAir()
                && ConquestSavedData.get(player.server).realmWorks().pending(homeId) == null,
                "正常挖掉铺展方块后重发旧订单，不会免费补回方块");
        payment(player, "after_old_replay"); return null;
    }

    static String completed(ServerPlayer player, String mode) {
        var data = ConquestSavedData.get(player.server); var record = RealmSavedData.get(player.server).get(homeId);
        if (data.realmWorks().pending(homeId) != null || record.editSequence() == sequenceBefore) return "WAIT";
        require("sequence_" + mode, record.editSequence() == sequenceBefore + 1, "一次正式改造只增加一个已应用序号");
        payment(player, mode);
        var level = player.serverLevel();
        switch (mode) {
            case "terrain" -> require("refill_paid", level.getBlockState(HOLE).is(Blocks.DIRT), "重新报价并支付一份泥土后才补回被挖掉的方块");
            case "night", "day" -> require("sky_" + mode, level.getDayTime() % 24000 == (mode.equals("night") ? 18000 : 6000)
                    && !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), "天象按钮改变真实家园时间与昼夜规则");
            case "rain", "clear" -> require("weather_" + mode, level.getLevelData().isRaining() == mode.equals("rain")
                    && !level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE), "天气按钮改变真实家园降雨与规则");
            case "cycle" -> require("natural_daylight", level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), "正式恢复自然昼夜规则");
            case "weather" -> require("natural_weather", level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE), "正式恢复自然天气规则");
            case "light", "heavy", "flow" -> require("field_" + mode, record.field(BlockPos.containing(START)) != null
                    && record.field(BlockPos.containing(START)).mode().equals(mode), "区域状态写入实际选区并替换原移动类型");
            case "off" -> require("field_removed", record.field(BlockPos.containing(START)) == null, "解除区域后移除持久移动场");
            default -> {
                var biome = ResourceLocation.parse(mode.substring(6));
                require("biome_applied", level.getBiome(GRASS).is(biome), "生物群系改为来源中的真实注册表对象");
                require("biome_preserves_land", level.getBlockState(GOLD).is(Blocks.GOLD_BLOCK) && level.getBlockState(GRASS).is(Blocks.GRASS_BLOCK),
                        "生态改造保留金块与玩家放置的草方块");
            }
        }
        return null;
    }

    static String outside(ServerPlayer player) {
        if (player.position().distanceToSqr(OUTSIDE) > 0.6 || player.getAttribute(Attributes.GRAVITY).hasModifier(RealmFields.GRAVITY)) return "WAIT";
        require("field_left", RealmSavedData.get(player.server).get(homeId).field(player.blockPosition()) == null
                && !player.getAttribute(Attributes.JUMP_STRENGTH).hasModifier(RealmFields.JUMP), "普通走出范围后清除重力和跳跃来源");
        return null;
    }

    static String beforeFinalSave(ServerPlayer player) {
        finalMoney = ConquestSavedData.get(player.server).account(player.getUUID()).save(); return null;
    }
    static String finalRestored(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server); var record = RealmSavedData.get(player.server).get(homeId);
        if (!record.key().equals(player.level().dimension()) || record.field(player.blockPosition()) == null
                || !player.getAttribute(Attributes.GRAVITY).hasModifier(RealmFields.GRAVITY)) return "WAIT";
        require("settings_restored", player.level().getDayTime() % 24000 == 6000 && !player.level().getLevelData().isRaining()
                && player.level().getBiome(GRASS).is(ResourceLocation.withDefaultNamespace("swamp"))
                && record.field(player.blockPosition()).mode().equals("light"), "关闭重开保留昼夜、天气、生态和真实移动区域");
        require("final_money", finalMoney.equals(data.account(player.getUUID()).save()) && data.realmWorks().pending().isEmpty(), "重开没有重复扣费或复建已完成施工");
        require("worlds_unchanged", identities.entrySet().stream().allMatch(entry -> RealmSavedData.get(player.server).get(entry.getKey()).seed() == entry.getValue()),
                "家园改造和重开不改变任何原世界身份与种子");
        require("native_unchanged", player.server.overworld().getDayTime() % 24000 == 6000 && !player.server.overworld().getLevelData().isRaining()
                && nativeTerrain.entrySet().stream().allMatch(entry -> player.server.overworld().getBlockState(entry.getKey()).equals(entry.getValue()))
                && data.dimension(Level.OVERWORLD.location()).stage() == 1 && data.dimension(Level.OVERWORLD.location()).losses().isEmpty(),
                "原生世界地形、天象、阶段与永久缺失均未受家园改造影响");
        return null;
    }

    private static void payment(ServerPlayer player, String label) {
        var before = com.arsenalgraft.rift.conquest.ResourceAccount.load(moneyBefore);
        var now = ConquestSavedData.get(player.server).account(player.getUUID());
        for (Tag value : invoice.getList("Costs", Tag.TAG_COMPOUND)) {
            var cost = (CompoundTag) value; var item = ResourceLocation.parse(cost.getString("Item"));
            require("payment_" + label + "_" + item, before.count(item) - now.count(item) == cost.getLong("Count"), "正式付款只扣除该报价的准确材料");
        }
    }
    static void require(String key, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, key, passed, detail);
        if (!passed) throw new IllegalStateException(key + ": " + detail);
    }
}
