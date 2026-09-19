package com.arsenalgraft.client;

import com.arsenalgraft.realm.*;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.net.InetAddress;
import java.util.Set;
import java.util.UUID;

/** 原样家园上的真实双客户端权限、容器撤权、异常回程与重登验证。 */
final class RealmMultiplayerScenario {
    static final String PREFIX = "realmMultiplayerShot";
    /** 客机身份可用系统属性覆盖，使并发验证里多个客机不会撞成同一个玩家。 */
    static final String GUEST = System.getProperty("arsenalgraft.conquestMultiplayerGuest", "RealmGuest");
    static final BlockPos DIRT = new BlockPos(-6, 80, 0), PLACE = new BlockPos(-5, 80, 0), CHEST = new BlockPos(-4, 80, 0);
    static final Vec3 STAND = new Vec3(-4.5, 80, 3.5);
    static final BlockPos NATIVE = new BlockPos(200, 120, 200), FALLBACK = new BlockPos(232, 120, 200);
    static volatile UUID homeId, otherId;
    static volatile ResourceKey<Level> homeKey;
    private static UUID guestId, pigId, otherDropId, hostGateId;
    private static int staleContainer, pigNetworkId;
    private static float pigHealth, recallHealth, hurtHealth, voidHealth;
    private static ListTag beforeReconnect;
    private static long savedPermission;
    private RealmMultiplayerScenario() {}

    /** 客机缺席是**预期**的阶段：断线释放交通（54）、离线撤权（56）与停服重开恢复（58）。 */
    private static final Set<Integer> GUEST_ABSENT_PHASES = Set.of(54, 56, 58);

    static String step(ServerPlayer host, int phase) {
        // 阶段 2 之后大多依赖客机在场；未就绪就返回 WAIT 重试，而不是让 guest(host) 返回 null 后解引用。
        // 但 54／56／58 恰恰要等客机离场，对它们用同一条守卫会让阶段永远无法通过
        // （realm_host_07 实测：客机 02:58:22 已断线，主机却在阶段 54 空等到 540 秒超时）。
        if (phase >= 2 && !GUEST_ABSENT_PHASES.contains(phase) && guest(host) == null) return "WAIT";
        return switch (phase) {
            case 0 -> setup(host);
            case 2 -> prepareGuest(host);
            case 4, 22 -> stranger(host);
            case 6, 16 -> permission(host, false);
            case 8 -> visitorStation(host);
            case 10 -> guestProof(host);
            case 12, 24 -> permission(host, true);
            case 14 -> builderProof(host);
            case 18 -> staleProof(host);
            case 20 -> revoked(host);
            case 26, 29 -> recallStation(host);
            case 28 -> moved(host);
            case 31 -> hurt(host);
            case 33 -> interrupted(host);
            case 35 -> returned(host, NATIVE, "normal");
            case 37 -> blockReturn(host);
            case 39 -> fallbackProof(host);
            case 41 -> voidFall(host);
            case 43 -> voidProof(host);
            case 44 -> concurrent(host);
            case 46 -> twoGates(host);
            case 48 -> independentGate(host);
            case 50 -> hostEntered(host);
            case 52 -> saveGuest(host);
            case 54 -> disconnected(host);
            case 56 -> offlineRevoked(host);
            case 58 -> restored(host);
            case 60 -> rejoined(host);
            case 61 -> contentionOpen(host);
            case 63 -> contentionSettle(host);
            case 65 -> contentionFriendly(host);
            default -> throw new IllegalArgumentException("未定义多人服务端阶段 " + phase);
        };
    }

    static JsonObject context() {
        JsonObject data = new JsonObject(); data.addProperty("home", homeId.toString());
        data.addProperty("other", otherId.toString()); data.addProperty("world", homeKey.location().toString());
        data.addProperty("container", staleContainer);
        data.addProperty("pig", pigNetworkId);
        return data;
    }

    private static String setup(ServerPlayer host) {
        var worlds = RealmSavedData.get(host.server);
        homeId = ConquestSavedData.get(host.server).realmCreations().home(host.getUUID());
        homeKey = worlds.get(homeId).key(); guestId = ConquestMultiplayerAutoShot.offline(GUEST);
        otherId = worlds.worlds().stream().filter(world -> world.kind() == RealmRecord.Kind.MANIFESTATION).findFirst().orElseThrow().id();
        check("original_home", worlds.worlds().size() == 3 && host.level().dimension().equals(homeKey),
                "沿用正式造界原样存档的家园和两个幻化世界");
        check("portal_dependency", RealmPortalBridge.available(), "双客户端使用真实 Immersive Portals 依赖");
        listen(host); plaza(host.server.overworld(), NATIVE); plaza(host.server.overworld(), FALLBACK);
        host.server.overworld().setDefaultSpawnPos(FALLBACK, 180);
        host.setGameMode(GameType.SURVIVAL); host.setInvulnerable(true);
        place(host, host.serverLevel(), new Vec3(6.5, 80, 6.5));
        check("fixture_scope", true, "回环 TCP、原生回程平台、私人物件、工具和伤害／堵塞／虚空站位为夹具；"
                + "授权、实际交互、步行穿门、撤返、断线与重开使用真实客户端");
        return null;
    }

    private static void listen(ServerPlayer host) {
        // 端口被占（残留监听、另一轮运行、端口写错）要在开局报清楚，别让它伪装成产品 BindException。
        ValidationPreflight.requireFreePort(PREFIX, ConquestMultiplayerAutoShot.PORT);
        try {
            host.server.setUsesAuthentication(false);
            host.server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), ConquestMultiplayerAutoShot.PORT);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    private static void plaza(ServerLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-12, -1, -12), center.offset(12, 7, 12)))
            level.setBlock(pos, pos.getY() == center.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
    }

    private static String prepareGuest(ServerPlayer host) {
        var guest = guest(host); if (guest == null) return "WAIT";
        check("tcp_connection", !guest.connection.getConnection().isMemoryConnection(), "第二玩家通过本机真实 TCP 连接");
        guest.setGameMode(GameType.SURVIVAL); guest.setInvulnerable(true);
        guest.getInventory().clearContent();
        guest.getInventory().setItem(0, new ItemStack(Items.GOLD_BLOCK, 8));
        guest.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SHOVEL));
        guest.getInventory().setItem(2, new ItemStack(Items.APPLE, 4));
        guest.getInventory().setItem(3, new ItemStack(Items.WOODEN_SWORD));
        guest.getInventory().setItem(4, new ItemStack(Items.EMERALD, 2));
        guest.getInventory().setChanged(); guest.containerMenu.broadcastChanges();
        place(guest, host.server.overworld(), Vec3.atBottomCenterOf(NATIVE)); return null;
    }

    private static String stranger(ServerPlayer host) {
        var guest = guest(host); var worlds = RealmSavedData.get(host.server);
        check("unauthorized_packets_" + host.server.getTickCount(), guest.level().dimension().equals(Level.OVERWORLD)
                && worlds.accessibleCount(guestId) == 0 && !worlds.get(homeId).mayVisit(guestId)
                && RealmRuntime.get(host.server).gates().snapshot(guestId).isEmpty(),
                "猜测世界 UUID、开门与自授建设权包均被实际服务端拒绝"); return null;
    }

    private static String permission(ServerPlayer host, boolean builder) {
        var world = RealmSavedData.get(host.server).get(homeId);
        if (!world.mayVisit(guestId) || world.mayBuild(guestId) != builder) return "WAIT";
        check("permission_" + world.permissionVersion(), RealmSavedData.get(host.server).accessibleCount(guestId) == 1,
                "正式授权只开放指定家园，未泄露两个未授权幻化世界");
        if (!builder && staleContainer != 0) check("server_closed_container", guest(host).containerMenu == guest(host).inventoryMenu,
                "权限持久化成功后立即关闭失去建设权的已有容器");
        return null;
    }

    private static String visitorStation(ServerPlayer host) {
        var guest = guest(host); if (!guest.level().dimension().equals(homeKey)) return "WAIT";
        var level = guest.serverLevel();
        check("guest_walked_home", RealmSavedData.get(host.server).returnTo(guestId, homeKey.location()).feet().equals(NATIVE),
                "访客通过正式界门到达家园并记录自己的原生回程位置");
        RealmRuntime.get(host.server).gates().close(guestId);
        level.setBlockAndUpdate(DIRT, Blocks.DIRT.defaultBlockState()); level.setBlockAndUpdate(PLACE, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5)); chest.setItem(1, new ItemStack(Items.NETHERITE_INGOT, 3)); chest.setChanged();
        Pig pig = EntityType.PIG.create(level); pig.setPos(-2.5, 80, 0.5); pig.setNoAi(true);
        level.addFreshEntity(pig); pigId = pig.getUUID(); pigNetworkId = pig.getId(); pigHealth = pig.getHealth();
        place(guest, level, STAND); guest.getFoodData().setFoodLevel(10);
        var drop = new ItemEntity(level, STAND.x, STAND.y, STAND.z, new ItemStack(Items.AMETHYST_SHARD, 7));
        drop.setDeltaMovement(Vec3.ZERO); drop.setPickUpDelay(0); level.addFreshEntity(drop); otherDropId = drop.getUUID();
        return null;
    }

    private static String guestProof(ServerPlayer host) {
        var guest = guest(host); var level = guest.serverLevel(); var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
        check("visitor_cannot_build", level.getBlockState(DIRT).is(Blocks.DIRT) && level.getBlockState(PLACE).isAir()
                && guest.getInventory().countItem(Items.GOLD_BLOCK) == 8, "访客真实拆建被拒绝，材料不被消耗");
        check("visitor_container_denied", guest.containerMenu == guest.inventoryMenu && chest.getItem(0).getCount() == 5,
                "访客右键未打开实际箱子，也未取走其中物资");
        check("visitor_attack_denied", ((Pig) level.getEntity(pigId)).getHealth() == pigHealth, "访客真实攻击没有伤害家园生物");
        check("visitor_food_allowed", guest.getInventory().countItem(Items.APPLE) == 3 && guest.getFoodData().getFoodLevel() > 10,
                "访客正常进食，真实消耗一颗苹果并恢复饥饿");
        check("visitor_pickup_ownership", guest.getInventory().countItem(Items.EMERALD) == 2
                && guest.getInventory().countItem(Items.AMETHYST_SHARD) == 0 && level.getEntity(otherDropId) != null,
                "访客取回自身真实掉落，不能拾取没有归属自己的世界掉落"); return null;
    }

    private static String builderProof(ServerPlayer host) {
        var guest = guest(host); var level = guest.serverLevel(); var chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
        check("builder_real_actions", level.getBlockState(DIRT).isAir() && level.getBlockState(PLACE).is(Blocks.GOLD_BLOCK)
                && guest.getInventory().countItem(Items.GOLD_BLOCK) == 7 && guest.getInventory().countItem(Items.DIAMOND) == 5
                && chest.getItem(0).isEmpty(), "建设授权立即生效，真实挖掘、付款放置和箱内转移成功");
        check("builder_pickup_allowed", guest.getInventory().countItem(Items.AMETHYST_SHARD) == 7,
                "取得建设权后可正常拾取此前被访客保护的掉落");
        check("container_kept_open", guest.containerMenu != guest.inventoryMenu, "降权前保留真实已打开容器");
        staleContainer = guest.containerMenu.containerId; return null;
    }

    private static String staleProof(ServerPlayer host) {
        var guest = guest(host); var chest = (ChestBlockEntity) guest.level().getBlockEntity(CHEST);
        check("stale_menu_rejected", guest.containerMenu == guest.inventoryMenu && chest.getItem(1).getCount() == 3
                && guest.getInventory().countItem(Items.NETHERITE_INGOT) == 0,
                "降权后旧容器编号发出的真实取物包不能继续操作箱子"); return null;
    }

    private static String revoked(ServerPlayer host) {
        var guest = guest(host);
        if (!guest.level().dimension().equals(Level.OVERWORLD)) return "WAIT";
        check("revoke_safe_return", !RealmSavedData.get(host.server).get(homeId).mayVisit(guestId)
                && guest.position().distanceToSqr(Vec3.atBottomCenterOf(NATIVE)) < 4
                && !RealmRuntime.get(host.server).returns().pending(guestId), "撤权自动送回访客自己的安全锚点并释放请求");
        return null;
    }

    private static String recallStation(ServerPlayer host) {
        var guest = guest(host); if (!guest.level().dimension().equals(homeKey)) return "WAIT";
        RealmRuntime.get(host.server).gates().close(guestId); place(guest, guest.serverLevel(), STAND);
        recallHealth = guest.getHealth(); return null;
    }

    private static String moved(ServerPlayer host) {
        var guest = guest(host);
        check("recall_move_cancelled", guest.level().dimension().equals(homeKey) && guest.position().distanceToSqr(STAND) > 2.25
                && !RealmRuntime.get(host.server).returns().pending(guestId), "真实移动超过 1.5 格中断五秒撤返"); return null;
    }

    private static String hurt(ServerPlayer host) {
        var guest = guest(host);
        check("recall_pending_before_hit", RealmRuntime.get(host.server).returns().pending(guestId), "实际客户端已开始撤返后注入一次真实承伤");
        guest.setInvulnerable(false); guest.hurt(guest.damageSources().generic(), 1); guest.setInvulnerable(true);
        hurtHealth = guest.getHealth();
        check("recall_actual_health_loss", hurtHealth < recallHealth, "伤害调用后立即记录真实生命损失，避免之后正常回血掩盖承伤");
        return null;
    }

    private static String interrupted(ServerPlayer host) {
        var guest = guest(host);
        check("recall_damage_cancelled", guest.level().dimension().equals(homeKey) && hurtHealth < recallHealth
                && !RealmRuntime.get(host.server).returns().pending(guestId), "已记录的真实生命损失中断撤返，玩家留在原世界；当前生命 "
                + guest.getHealth() + "，受伤后 " + hurtHealth); return null;
    }

    private static String returned(ServerPlayer host, BlockPos at, String label) {
        var guest = guest(host); if (!guest.level().dimension().equals(Level.OVERWORLD)) return "WAIT";
        check("return_" + label, guest.position().distanceToSqr(Vec3.atBottomCenterOf(at)) < 4
                && !RealmRuntime.get(host.server).returns().pending(guestId) && guest.fallDistance == 0,
                "实际撤返落在预期安全地面并释放请求与下落速度"); return null;
    }

    private static String blockReturn(ServerPlayer host) {
        if (!guest(host).level().dimension().equals(homeKey)) return "WAIT";
        RealmRuntime.get(host.server).gates().close(guestId);
        for (BlockPos pos : BlockPos.betweenClosed(NATIVE.offset(-8, -13, -8), NATIVE.offset(8, 13, 8)))
            host.server.overworld().setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        return null;
    }

    private static String fallbackProof(ServerPlayer host) {
        if (returned(host, FALLBACK, "blocked_anchor") != null) return "WAIT";
        check("blocked_building_preserved", BlockPos.betweenClosedStream(NATIVE.offset(-8, -13, -8), NATIVE.offset(8, 13, 8))
                .allMatch(pos -> host.server.overworld().getBlockState(pos).is(Blocks.STONE)),
                "原回程点被堵时使用世界出生点，没有清除任何夹具建筑方块"); return null;
    }

    private static String voidFall(ServerPlayer host) {
        var guest = guest(host); if (!guest.level().dimension().equals(homeKey)) return "WAIT";
        RealmRuntime.get(host.server).gates().close(guestId); voidHealth = guest.getHealth();
        place(guest, guest.serverLevel(), new Vec3(20.5, guest.level().getMinBuildHeight() + 7, 20.5)); return null;
    }

    private static String voidProof(ServerPlayer host) {
        if (returned(host, FALLBACK, "home_void") != null) return "WAIT";
        check("home_void_rescue", guest(host).getHealth() == voidHealth && RealmSavedData.get(host.server).get(homeId).mayBuild(guestId),
                "家园虚空自动救援保留生命和权限，不要求先点撤返"); return null;
    }

    private static String concurrent(ServerPlayer host) {
        var runtime = RealmRuntime.get(host.server); runtime.gates().close(host.getUUID()); runtime.gates().close(guestId);
        place(host, host.server.overworld(), Vec3.atBottomCenterOf(FALLBACK.south(4)));
        place(guest(host), host.server.overworld(), Vec3.atBottomCenterOf(FALLBACK.east(8).south(4)));
        if (!runtime.sleep(homeKey.location())) return "WAIT";
        check("home_sleep_before_two_gates", !runtime.active(homeKey.location()), "双开门前实际关闭家园运行实例"); return null;
    }

    private static String twoGates(ServerPlayer host) {
        var gates = RealmRuntime.get(host.server).gates(); var own = gates.snapshot(host.getUUID()); var remote = gates.snapshot(guestId);
        if (own.isEmpty() || remote.isEmpty()) return "WAIT";
        hostGateId = own.getUUID("Frame");
        check("independent_private_gates", gates.count() == 2 && !hostGateId.equals(remote.getUUID("Frame")),
                "两个真实玩家同时持有独立界门；就绪状态 " + own.getBoolean("Ready") + "/" + remote.getBoolean("Ready")); return null;
    }

    private static String independentGate(ServerPlayer host) {
        var gates = RealmRuntime.get(host.server).gates(); var own = gates.snapshot(host.getUUID());
        if (!own.getBoolean("Ready")) return "WAIT";
        check("closing_one_keeps_other", gates.count() == 1 && gates.snapshot(guestId).isEmpty() && own.getUUID("Frame").equals(hostGateId),
                "客机正常关闭自己的门，主机原门继续完成准备且可穿越"); return null;
    }

    private static String hostEntered(ServerPlayer host) {
        if (!host.level().dimension().equals(homeKey)) return "WAIT";
        check("host_gate_still_usable", !RealmRuntime.get(host.server).sleep(homeKey.location()),
                "主机步行通过保留的界门，有玩家时世界拒绝休眠"); return null;
    }

    private static String saveGuest(ServerPlayer host) {
        var guest = guest(host); if (!guest.level().dimension().equals(homeKey)) return "WAIT";
        RealmRuntime.get(host.server).gates().close(host.getUUID()); RealmRuntime.get(host.server).gates().close(guestId);
        beforeReconnect = guest.getInventory().save(new ListTag()); return null;
    }

    private static String disconnected(ServerPlayer host) {
        if (guest(host) != null) return "WAIT";
        check("disconnect_releases_transit", RealmRuntime.get(host.server).gates().snapshot(guestId).isEmpty()
                && !RealmRuntime.get(host.server).returns().pending(guestId), "客机真实断线后没有遗留交通请求"); return null;
    }

    private static String offlineRevoked(ServerPlayer host) {
        var world = RealmSavedData.get(host.server).get(homeId); if (world.mayVisit(guestId)) return "WAIT";
        savedPermission = world.permissionVersion(); host.server.saveEverything(false, true, true); return null;
    }

    private static String restored(ServerPlayer host) {
        var worlds = RealmSavedData.get(host.server); var world = worlds.get(homeId);
        check("permissions_after_restart", worlds.worlds().size() == 3 && world.permissionVersion() == savedPermission
                && !world.mayVisit(guestId) && worlds.accessibleCount(guestId) == 0,
                "真实关闭重开恢复撤权及访问索引，历史世界身份数量不变");
        listen(host); return null;
    }

    private static String rejoined(ServerPlayer host) {
        var guest = guest(host); if (guest == null || !guest.level().dimension().equals(Level.OVERWORLD)) return "WAIT";
        check("revoked_login_returns_safely", guest.isAlive() && !RealmRuntime.get(host.server).returns().pending(guestId)
                && !RealmSavedData.get(host.server).get(homeId).mayVisit(guestId), "在家园离线后被撤权的客机，重开重登后安全返回原生世界");
        check("guest_inventory_preserved", beforeReconnect.equals(guest.getInventory().save(new ListTag())),
                "实际拆建所得、工具磨损、已取物与个人库存通过断线和服务器重开完整保留"); return null;
    }

    private static ServerPlayer guest(ServerPlayer host) { return host.server.getPlayerList().getPlayer(guestId); }
    private static void place(ServerPlayer player, ServerLevel level, Vec3 at) {
        player.teleportTo(level, at.x, at.y, at.z, 180, 0); player.setDeltaMovement(Vec3.ZERO); player.fallDistance = 0;
    }
    private static final net.minecraft.resources.ResourceLocation CONTENTION_WORLD =
            net.minecraft.resources.ResourceLocation.parse("arsenalgraft:realm/contention-audit");
    private static final UUID THIRD = new UUID(0, 99);

    private static UUID guestUuid(ServerPlayer host) {
        for (ServerPlayer player : host.server.getPlayerList().getPlayers()) {
            if (!player.getUUID().equals(host.getUUID())) return player.getUUID();
        }
        return null;
    }

    private static String guestName(ServerPlayer host) {
        for (ServerPlayer player : host.server.getPlayerList().getPlayers()) {
            if (!player.getUUID().equals(host.getUUID())) return player.getGameProfile().getName();
        }
        return null;
    }

    /** 5.1：夹具为主机两份、客机一份，双方均为产权人后开启产能争夺。 */
    private static String contentionOpen(ServerPlayer host) {
        ConquestSavedData data = ConquestSavedData.get(host.server);
        UUID guest = guestUuid(host);
        if (guest == null) return "争夺验证需要客机在线";
        if (!data.victory(CONTENTION_WORLD, 1, java.util.List.of(host.getUUID(), guest, THIRD)))
            return "争夺夹具：份额结算失败";
        if (!data.transfer(CONTENTION_WORLD, THIRD, THIRD, host.getUUID()))
            return "争夺夹具：接管第三份失败";
        var dimension = data.dimension(CONTENTION_WORLD);
        check("contention_fixture_shares",
                dimension.heldUnits(host.getUUID()) == 2 && dimension.heldUnits(guest) == 1,
                "夹具：主机两份、客机一份");
        check("contention_opened",
                data.openContention(CONTENTION_WORLD, host.getUUID(), guest, 24000, false) != null,
                "双方均为产权人且明确参与时开启产能争夺");
        return null;
    }

    /** 5.1：敌对击杀只转移一份，失利不没收库存，本场不重复结算。 */
    private static String contentionSettle(ServerPlayer host) {
        ConquestSavedData data = ConquestSavedData.get(host.server);
        UUID guest = guestUuid(host);
        if (guest == null) return "争夺验证需要客机在线";
        var dimension = data.dimension(CONTENTION_WORLD);
        long hostBefore = dimension.heldUnits(host.getUUID());
        long guestBefore = dimension.heldUnits(guest);
        long stock = data.account(host.getUUID()).count(net.minecraft.resources.ResourceLocation.withDefaultNamespace("iron_ingot"));
        boolean seized = data.settleContention(CONTENTION_WORLD, host.getUUID(), guest);
        check("contention_transfers_one_share",
                seized && dimension.heldUnits(guest) == guestBefore + 1
                        && dimension.heldUnits(host.getUUID()) == hostBefore - 1,
                "敌对击杀只转移一份产权");
        check("contention_not_transfer_all", dimension.heldUnits(host.getUUID()) > 0,
                "失败者保留剩余份额，不是无范围的 transferAll");
        check("contention_keeps_stock",
                data.account(host.getUUID()).count(net.minecraft.resources.ResourceLocation.withDefaultNamespace("iron_ingot")) == stock,
                "失利不没收既有库存与改造");
        check("contention_once_per_match",
                !data.settleContention(CONTENTION_WORLD, host.getUUID(), guest),
                "同一失败者本场不再重复结算");
        return null;
    }

    /** 5.1：统一友方判定真实识别同队，同队不能开启争夺；失利后保留资格与库存。 */
    private static String contentionFriendly(ServerPlayer host) {
        ConquestSavedData data = ConquestSavedData.get(host.server);
        UUID guest = guestUuid(host);
        if (guest == null) return "友方判定需要客机在线";
        var source = host.createCommandSourceStack();
        host.server.getCommands().performPrefixedCommand(source, "team add contention");
        host.server.getCommands().performPrefixedCommand(source, "team join contention " + host.getGameProfile().getName());
        host.server.getCommands().performPrefixedCommand(source, "team join contention " + guestName(host));
        boolean sameTeam = com.arsenalgraft.rift.conquest.ConquestRelations.sameTeam(host.server, host.getUUID(), guest);
        check("friendly_same_team", sameTeam, "统一友方判定真实识别同队关系");
        check("friendly_blocks_contention",
                data.openContention(CONTENTION_WORLD, host.getUUID(), guest, 24000, sameTeam) == null,
                "同队不能开启争夺：误伤不能变成夺权");
        check("post_loss_rights_kept",
                data.dimension(CONTENTION_WORLD).heldUnits(host.getUUID()) > 0
                        && data.dimension(CONTENTION_WORLD).qualified(host.getUUID()),
                "失利后保留剩余份额与产权人资格，可重新起步");
        check("contention_does_not_touch_realm_ownership",
                RealmSavedData.get(host.server).worlds().stream()
                        .anyMatch(record -> record.owner().equals(host.getUUID())),
                "产能争夺不动私人世界所有权与建造权限");
        host.server.getCommands().performPrefixedCommand(source, "team empty contention");
        host.server.getCommands().performPrefixedCommand(source, "team remove contention");
        return null;
    }

    static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }
}
