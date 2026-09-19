package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.genetic.GeneticCombat;
import com.arsenalgraft.body.genetic.GeneticMovement;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.ModificationDataSync;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.net.InetAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 真实联机基因行为的隔离材料与站位夹具，生命与命中仍由正式服务端处理。 */
final class GeneticMultiplayerScenario {
    static final String GUEST = "GeneticGuest";
    static final Map<UUID, Float> DAMAGE = new HashMap<>();
    static Vec3 origin;
    static UUID targetId;
    private static Set<UUID> instances;
    private static ServerPlayer oldGuest;
    private static float maximum, armor, savedDebt, hostHealth;
    private static int guestTicks;

    private GeneticMultiplayerScenario() {}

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
        for (BlockPos pos : BlockPos.betweenClosed(-16, 139, -16, 120, 146, 24))
            level.setBlock(pos, pos.getY() == 139 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        host.setGameMode(GameType.SURVIVAL);
        host.setNoGravity(true);
        host.teleportTo(level, 16.5, 144, 8.5, 90, 0);
        check("fixture", true, "独立回环 TCP；显式原料、无 AI 靶与观察站位，飞行位移只由第二客户端按键产生");
        return null;
    }

    static String prepare(ServerPlayer host) {
        var guest = guest(host);
        if (guest == null) return "WAIT";
        check("tcp_guest", !guest.connection.getConnection().isMemoryConnection(), "客机是独立进程，通过 TCP 加入主机");
        guest.setGameMode(GameType.SURVIVAL);
        for (String name : GeneticScenario.INSTALL) {
            var template = ModificationRegistry.getTemplate(GeneticScenario.id(name));
            var tier = GraftTier.requiredFor(template, 1);
            for (var cost : template.getRequirements()) EquipmentGraftScenario.creditMissing(guest, cost.itemId(), cost.count());
            EquipmentGraftScenario.creditMissing(guest, BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
            var payment = MaterialPayment.prepare(guest, template.getRequirements(), tier, template.getChipCost());
            var mod = payment == null ? null : payment.execute(() -> ModificationRegistry.grantModification(guest, template.getId()));
            if (mod == null) throw new IllegalStateException("联机基因制造失败 " + name);
            if (!name.equals("adaptive_epidermis")) {
                var spec = template.getLevelable();
                for (var cost : spec.requirementsFor(2)) EquipmentGraftScenario.creditMissing(guest, cost.itemId(), cost.count());
                EquipmentGraftScenario.creditMissing(guest, BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 2).item()),
                        spec.upgradeChipCost(template.getChipCost(), 2));
                if (guest.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).upgradeModification(guest, mod.getSlotId()) == null)
                    throw new IllegalStateException("联机基因升级失败 " + name);
            }
        }
        ModificationDataSync.sync(guest, "联机基因材料夹具");
        guest.setHealth(guest.getMaxHealth());
        guest.teleportTo(host.serverLevel(), 0.5, 140, 0.5, -90, 0);
        var team = host.getScoreboard().addPlayerTeam("genetic_players");
        team.setAllowFriendlyFire(false);
        host.getScoreboard().addPlayerToTeam(host.getScoreboardName(), team);
        host.getScoreboard().addPlayerToTeam(guest.getScoreboardName(), team);
        instances = ids(guest);
        maximum = guest.getMaxHealth(); armor = guest.getArmorValue();
        return null;
    }

    static String course(ServerPlayer host) {
        var guest = guest(host);
        if (!guest.getAbilities().flying || !GeneticMovement.controlsFlight(guest)) return "WAIT";
        origin = guest.position();
        maximum = guest.getMaxHealth(); armor = guest.getArmorValue();
        host.teleportTo(host.serverLevel(), origin.x + 16, origin.y, origin.z + 6, 90, 0);
        targetId = GeneticScenario.target(guest, origin.add(34, 0, 0), "联机飞行撞击靶").getUUID();
        DAMAGE.clear(); hostHealth = host.getHealth();
        check("normal_takeoff", !guest.getAbilities().mayfly && guest.getY() > 142,
                "客机普通双击跳跃起飞，使用生存基因属性而非创造权限");
        return null;
    }

    static String hit(ServerPlayer host) {
        var target = target(host);
        if (target.getHealth() == target.getMaxHealth()) return "WAIT";
        check("remote_real_collision", DAMAGE.getOrDefault(targetId, 0f) > 100 && guest(host).getX() > origin.x + 30,
                "第二客户端飞行经过三十格，服务端真实目标承受基因撞击 " + DAMAGE.getOrDefault(targetId, 0f));
        return null;
    }

    static String friendlyCourse(ServerPlayer host) {
        var guest = guest(host);
        if (inertia(guest).cooldown() > 0 || GeneticCombat.speed(guest) > 0.05) return "WAIT";
        target(host).discard();
        guest.teleportTo(host.serverLevel(), origin.x, origin.y, origin.z, -90, 0);
        guest.setDeltaMovement(Vec3.ZERO);
        host.teleportTo(host.serverLevel(), origin.x + 16, origin.y, origin.z, 90, 0);
        targetId = GeneticScenario.target(guest, origin.add(34, 0, 0), "队友后方撞击靶").getUUID();
        hostHealth = host.getHealth(); DAMAGE.clear();
        return null;
    }

    static String friendlySafe(ServerPlayer host) {
        String result = hit(host);
        if (result != null) return result;
        check("real_teammate_safe", DAMAGE.getOrDefault(host.getUUID(), 0f) == 0 && host.getHealth() == hostHealth,
                "高速穿过真实同队玩家，未产生任何伤害事件，后方敌靶仍正常命中");
        target(host).discard();
        host.teleportTo(host.serverLevel(), guest(host).getX() + 10, origin.y, origin.z + 8, 90, 0);
        return null;
    }

    static String beforeDrop(ServerPlayer host) {
        var guest = guest(host);
        if (GeneticCombat.speed(guest) < 0.6 || inertia(guest).debt() < 10) return "WAIT";
        oldGuest = guest; savedDebt = inertia(guest).debt(); guestTicks = guest.tickCount;
        check("flying_before_disconnect", guest.getAbilities().flying, "实际高速推进中保存断线前的代谢与实例");
        return null;
    }

    static String dropped(ServerPlayer host) {
        if (guest(host) != null) return "WAIT";
        check("disconnect_motion", GeneticCombat.speed(oldGuest) == 0 && !GeneticMovement.controlsFlight(oldGuest),
                "断线旧实体失去基因飞行来源，动作历史被释放");
        savedDebt = inertia(oldGuest).debt();
        return null;
    }

    static String rejoined(ServerPlayer host) {
        var guest = guest(host);
        if (guest == null || !GeneticMovement.controlsFlight(guest)) return "WAIT";
        check("rejoin_same_instances", ids(guest).equals(instances), "重连仅保留原四件 UUID 与二级器官，无新副本");
        check("rejoin_passive_attributes", guest.getMaxHealth() == maximum && guest.getArmorValue() == armor,
                "远程玩家重连后被动生命与护甲恢复：" + guest.getMaxHealth());
        check("rejoin_metabolism", Math.abs(inertia(guest).debt() - savedDebt) <= 6,
                "重连保留断线代谢，只允许登录后在线恢复：" + savedDebt + " → " + inertia(guest).debt());
        check("rejoin_new_session", guest != oldGuest && guest.tickCount < guestTicks && GeneticCombat.speed(guest) < 1,
                "新实体未继承高速位移历史");
        guest.teleportTo(host.serverLevel(), origin.x, 140, origin.z, -90, 0);
        guest.setDeltaMovement(Vec3.ZERO);
        host.teleportTo(host.serverLevel(), origin.x + 16, origin.y, origin.z + 6, 90, 0);
        return null;
    }

    static String cross(ServerPlayer host) {
        var guest = guest(host);
        var nether = host.server.getLevel(Level.NETHER);
        for (BlockPos pos : BlockPos.betweenClosed(0, 120, 0, 6, 126, 6))
            nether.setBlock(pos, pos.getY() == 120 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        guest.teleportTo(nether, 3.5, 121, 3.5, 0, 0);
        check("dimension_motion_reset", GeneticCombat.speed(guest) == 0, "维度事件同步清理先前飞行轨迹，跨维度不扫掠攻击");
        return null;
    }

    static String returnHome(ServerPlayer host) {
        var guest = guest(host);
        check("dimension_identity", ids(guest).equals(instances) && guest.level().dimension() == Level.NETHER,
                "下界中仍持有原组基因，维度身份与状态一致");
        guest.teleportTo(host.serverLevel(), origin.x, 140, origin.z, -90, 0);
        return null;
    }

    static GeneticComponent inertia(ServerPlayer player) { return GeneticRuntime.component(player, GeneticComponent.Kind.INERTIA); }
    static ServerPlayer guest(ServerPlayer host) { return host.server.getPlayerList().getPlayerByName(GUEST); }
    private static LivingEntity target(ServerPlayer host) { return (LivingEntity) host.serverLevel().getEntity(targetId); }
    private static Set<UUID> ids(ServerPlayer player) {
        return ModificationRegistry.getPlayerModifications(player).stream().map(mod -> mod.getSlotId()).collect(Collectors.toSet());
    }
    static void check(String name, boolean passed, String detail) {
        AutoShotSupport.check(GeneticMultiplayerAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
