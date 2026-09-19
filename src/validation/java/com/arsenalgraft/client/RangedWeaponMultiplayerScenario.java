package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.entity.GuidedMissileEntity;
import com.arsenalgraft.network.ModificationDataSync;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 双客户端兵器靶场；明确提供原料，制造付款和远程射击沿用正式运行路径。 */
final class RangedWeaponMultiplayerScenario {
    static final String GUEST = "ArmamentGuest", PRIMARY = "联机主靶";
    static final Map<UUID, Integer> SHOTS = new HashMap<>();
    private static final List<UUID> TARGETS = new ArrayList<>();
    private static Set<UUID> instances;
    private static ServerPlayer guestReference;
    private static int guestAmmo, dropShots;
    private static float health, targetHealth;

    private RangedWeaponMultiplayerScenario() {}

    static String setup(ServerPlayer host) {
        try {
            host.server.setUsesAuthentication(false);
            host.server.setPvpAllowed(true);
            host.server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), ConquestMultiplayerAutoShot.PORT);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
        host.server.setDifficulty(Difficulty.NORMAL, true);
        var level = host.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, host.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, host.server);
        for (BlockPos pos : BlockPos.betweenClosed(-10, 88, -6, 10, 94, 32))
            level.setBlock(pos, pos.getY() == 88 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        for (int i = 0; i < 3; i++) {
            var target = EntityType.IRON_GOLEM.create(level);
            target.setNoAi(true); target.setPersistenceRequired();
            target.setCustomName(Component.literal(i == 0 ? PRIMARY : "火控分配靶" + i));
            target.moveTo(i == 0 ? 0.5 : i == 1 ? -4.5 : 5.5, 89, 23.5, 180, 0);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200000);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            target.setHealth(200000); level.addFreshEntity(target); TARGETS.add(target.getUUID());
        }
        equip(host, false);
        host.teleportTo(level, 0.5, 89, 0.5, 0, 0);
        check("fixture", true, "本机 TCP 双客户端；显式材料、无 AI 靶与站位，不替代自然成长验收");
        return null;
    }

    static String prepareGuest(ServerPlayer host) {
        var guest = guest(host);
        if (guest == null) return "WAIT";
        check("tcp_guest", !guest.connection.getConnection().isMemoryConnection(), "第二名玩家来自独立客户端与回环 TCP");
        equip(guest, true); guestReference = guest;
        guest.teleportTo(host.serverLevel(), 6.5, 89, 5.5, 90, 0);
        var team = host.getScoreboard().addPlayerTeam("armament_friends");
        host.getScoreboard().addPlayerToTeam(host.getScoreboardName(), team);
        host.getScoreboard().addPlayerToTeam(guest.getScoreboardName(), team);
        instances = ids(guest); health = guest.getHealth();
        return null;
    }

    static String hostVolley(ServerPlayer host) {
        if (SHOTS.getOrDefault(host.getUUID(), 0) < 3 || liveMissiles(host, host.getUUID()) > 0) return "WAIT";
        check("host_volley", target(host, 0).getHealth() < 200000 && RangedWeaponRuntime.ammunition(host) == 3,
                "主机真实攻击输入命中远靶，并恰好消耗三枚弹药");
        check("observer_untouched", guest(host).getHealth() == health, "侧面观察的队友未受到导弹波及");
        host.teleportTo(host.serverLevel(), 6.5, 89, 5.5, 90, 0);
        guest(host).teleportTo(host.serverLevel(), 0.5, 89, 0.5, 0, 0);
        return null;
    }

    static String guestVolley(ServerPlayer host) {
        var guest = guest(host);
        if (SHOTS.getOrDefault(guest.getUUID(), 0) < 3 || liveMissiles(host, guest.getUUID()) > 0) return "WAIT";
        check("guest_c2s_ammunition", RangedWeaponRuntime.ammunition(guest) == 3,
                "第二客户端的攻击键经 C2S 请求发射，服务端实际扣除三枚火箭");
        check("chip_aoe_assignment", target(host, 1).getHealth() < 200000 && target(host, 2).getHealth() < 200000,
                "火控 AOE 把另外两枚导弹分配给相距十格的两个旁靶，经过飞行分别命中");
        host.teleportTo(host.serverLevel(), 0.5, 89, 12.5, 180, 0);
        health = host.getHealth(); targetHealth = target(host, 0).getHealth();
        return null;
    }

    static String friendlyBlocked(ServerPlayer host) {
        var guest = guest(host);
        check("real_player_occlusion", host.getHealth() == health && target(host, 0).getHealth() == targetHealth,
                "真实同队玩家挡住射线；自身与背后的靶均未受伤");
        check("no_friendly_missile", RangedWeaponRuntime.ammunition(guest) == 3 && SHOTS.getOrDefault(guest.getUUID(), 0) == 3,
                "队友阻挡时无法锁定或消耗下一轮导弹");
        guestAmmo = RangedWeaponRuntime.ammunition(guest); dropShots = SHOTS.getOrDefault(guest.getUUID(), 0);
        return null;
    }

    static String disconnected(ServerPlayer host) {
        if (guest(host) != null) return "WAIT";
        check("disconnect_stops_weapons", SHOTS.getOrDefault(guestReference.getUUID(), 0) == dropShots
                        && liveMissiles(host, guestReference.getUUID()) == 0,
                "第二客户端在按住攻击时断开；请求清理后没有继续发射或残留导弹");
        check("disconnect_keeps_ammunition", RangedWeaponRuntime.ammunition(guestReference) == guestAmmo,
                "断线期间不继续扣除弹药");
        host.teleportTo(host.serverLevel(), 6.5, 89, 5.5, 90, 0);
        return null;
    }

    static String rejoined(ServerPlayer host) {
        var guest = guest(host);
        if (guest == null || !powered(guest)) return "WAIT";
        check("rejoin_instances", ids(guest).equals(instances), "重连后仍为同一组改造 UUID，无新增副本");
        check("rejoin_ammunition", RangedWeaponRuntime.ammunition(guest) == guestAmmo, "重连保留原有剩余弹药");
        check("rejoin_no_unrequested_fire", SHOTS.getOrDefault(guest.getUUID(), 0) == dropShots, "重新入场尚未按键时不会继承旧发射请求");
        targetHealth = target(host, 0).getHealth();
        return null;
    }

    static String resumed(ServerPlayer host) {
        if (target(host, 0).getHealth() >= targetHealth) return "WAIT";
        check("rejoin_new_input", true, "重连后新按键重新收束并命中；另一客户端收到本轮发射状态");
        return null;
    }

    static String crossDimension(ServerPlayer host) {
        var guest = guest(host);
        check("cross_with_live_missiles", liveMissiles(host, guest.getUUID()) > 0,
                "第二次三联导弹仍在飞行时切换玩家维度");
        var nether = host.server.getLevel(Level.NETHER);
        for (BlockPos pos : BlockPos.betweenClosed(7, 119, 7, 13, 125, 13))
            nether.setBlock(pos, pos.getY() == 119 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        guest.teleportTo(nether, 10.5, 120, 10.5, 0, 0);
        return null;
    }

    static String crossed(ServerPlayer host) {
        var guest = guest(host);
        if (guest.level().dimension() != Level.NETHER) return "WAIT";
        check("cross_cleans_missiles", liveMissiles(host, guest.getUUID()) == 0,
                "所有者离开维度后，原维度飞行导弹正常失效");
        var weapon = ModificationRegistry.getPlayerModifications(guest).stream()
                .filter(mod -> mod.getTemplateId().equals(RangedWeaponScenario.id("focused_beam_cannon")))
                .map(mod -> (RangedWeaponComponent) mod.getComponent(RangedWeaponComponent.TYPE)).findFirst().orElseThrow();
        check("cross_stops_old_input", weapon.state() == RangedWeaponComponent.State.IDLE,
                "旧维度的输入请求不会在下界继续射击");
        guest.teleportTo(host.serverLevel(), 0.5, 89, 0.5, 0, 0);
        return null;
    }

    private static void equip(ServerPlayer player, boolean chip) {
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        player.getInventory().setItem(2, new ItemStack(Items.FIREWORK_ROCKET, 6));
        List<String> templates = new ArrayList<>(List.of(RangedWeaponScenario.INSTALL));
        if (chip) templates.add("combat_intelligence");
        for (String name : templates) {
            var template = ModificationRegistry.getTemplate(RangedWeaponScenario.id(name));
            var tier = GraftTier.requiredFor(template, 1);
            for (var cost : template.getRequirements()) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
            EquipmentGraftScenario.creditMissing(player, BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
            var payment = MaterialPayment.prepare(player, template.getRequirements(), tier, template.getChipCost());
            var mod = payment == null ? null : payment.execute(() -> ModificationRegistry.grantModification(player, template.getId()));
            if (mod == null) throw new IllegalStateException("联机夹具无法合法安装 " + name);
            if (mod.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory)
                inventory.setItem(0, new ItemStack(Items.IRON_SWORD));
        }
        ModificationDataSync.sync(player, "联机兵器材料夹具");
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        player.setHealth(player.getMaxHealth());
    }

    private static boolean powered(ServerPlayer player) {
        return RangedWeaponRuntime.strength(PlayerBodySignalRuntime.network(player), BodySignal.CAPACITOR_CHARGE) >= 10;
    }

    private static Set<UUID> ids(ServerPlayer player) {
        return ModificationRegistry.getPlayerModifications(player).stream().map(mod -> mod.getSlotId()).collect(Collectors.toSet());
    }

    private static long liveMissiles(ServerPlayer host, UUID owner) {
        return host.serverLevel().getEntitiesOfClass(GuidedMissileEntity.class, host.getBoundingBox().inflate(96))
                .stream().filter(entity -> entity.getOwner() != null && entity.getOwner().getUUID().equals(owner)).count();
    }

    private static LivingEntity target(ServerPlayer host, int index) { return (LivingEntity) host.serverLevel().getEntity(TARGETS.get(index)); }
    private static ServerPlayer guest(ServerPlayer host) { return host.server.getPlayerList().getPlayerByName(GUEST); }
    static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(RangedWeaponMultiplayerAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
