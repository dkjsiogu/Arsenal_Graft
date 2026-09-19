package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import com.arsenalgraft.network.ModificationDataSync;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 真实 TCP 双客户端验证法身归属隔离、友军保护与断线／维度生命周期。 */
final class ArcaneMultiplayerScenario {
    static final String GUEST = "ArcaneGuest", TARGET = "联机术式靶";
    static final Vec3 GUARD = new Vec3(8.5, 119.99, 8.5);
    private static UUID targetId, guestId, hostProjectionId, guestProjectionId;
    private static Set<UUID> guestInstances, hostInstances;
    private static List<String> guestInventory;
    private static double initialMana;
    private static float hostHealth, targetHealth;

    private ArcaneMultiplayerScenario() {}

    static String setup(ServerPlayer host) {
        try {
            host.server.setUsesAuthentication(false);
            host.server.setPvpAllowed(true);
            host.server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), ConquestMultiplayerAutoShot.PORT);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
        host.server.setDifficulty(Difficulty.NORMAL, true);
        var level = host.serverLevel(); level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, host.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, host.server);
        for (BlockPos pos : BlockPos.betweenClosed(-24, 119, -24, 24, 124, 32))
            level.setBlock(pos, pos.getY() == 119 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        targetId = ArcaneArtsScenario.target(host, new Vec3(0.5, 120, 14.5), TARGET, false).getUUID();
        equip(host); hostInstances = ids(host);
        host.teleportTo(level, 3.5, 120, 13.5, 140, 0);
        check("fixture", true, "独立客户端、回环 TCP、显式靶场及材料；正式制造付款与实际施法网络入口");
        return null;
    }

    static String prepare(ServerPlayer host) {
        var guest = guest(host); if (guest == null) return "WAIT";
        check("tcp_guest", !guest.connection.getConnection().isMemoryConnection(), "第二玩家通过实际 TCP 连接");
        equip(guest); guest.teleportTo(host.serverLevel(), 0.5, 120, 0.5, 0, 0);
        var team = host.getScoreboard().addPlayerTeam("arcane_friends"); team.setAllowFriendlyFire(false);
        host.getScoreboard().addPlayerToTeam(host.getScoreboardName(), team);
        host.getScoreboard().addPlayerToTeam(guest.getScoreboardName(), team);
        guestId = guest.getUUID(); guestInstances = ids(guest);
        guestInventory = guest.getInventory().items.stream().map(Object::toString).toList();
        initialMana = ArcaneEnergy.current(guest); hostHealth = host.getHealth(); targetHealth = target(host).getHealth();
        return null;
    }

    static String casted(ServerPlayer host) {
        if (target(host).getHealth() >= targetHealth || ArcaneRuntime.activeSpells(guestId) != 0) return "WAIT";
        check("guest_real_cast", Math.abs(initialMana - ArcaneEnergy.current(guest(host)) - 70) < 0.001,
                "客机 R 键经网络触发天坠，实际命中与魔能扣除 70");
        check("real_teammate_safe", host.getHealth() == hostHealth && host.distanceTo(target(host)) < 5,
                "真实同队玩家在天坠范围内，未受区域伤害");
        target(host).discard();
        host.teleportTo(host.serverLevel(), -5.5, 120, 0.5, 0, 0);
        return null;
    }

    static String guestSummoned(ServerPlayer host) {
        var projection = ArcaneRuntime.projection(guestId);
        if (projection == null) return "WAIT";
        guestProjectionId = projection.getUUID();
        check("guest_projection", guestInstances.contains(projection.sourceId()), "客机法身引用客机原改造实例");
        return null;
    }

    static String both(ServerPlayer host) {
        var own = ArcaneRuntime.projection(host.getUUID()); var remote = ArcaneRuntime.projection(guestId);
        if (own == null || remote == null) return "WAIT";
        hostProjectionId = own.getUUID();
        check("two_owners", !own.getUUID().equals(remote.getUUID()) && !own.sourceId().equals(remote.sourceId())
                        && hostInstances.contains(own.sourceId()) && guestInstances.contains(remote.sourceId()),
                "两个真实玩家各有一个独立法身，源实例与实体身份均独立");
        unchanged(host);
        return null;
    }

    static String guarded(ServerPlayer host) {
        var remote = ArcaneRuntime.projection(guestId);
        if (remote == null || remote.command() != ArcaneIncarnationEntity.Command.GUARD
                || remote.position().distanceToSqr(Vec3.atBottomCenterOf(remote.guardPosition())) > 4) return "WAIT";
        var own = ArcaneRuntime.projection(host.getUUID());
        check("owner_command_isolation", remote.guardPosition().distToCenterSqr(GUARD) < 4 && own != null
                        && own.command() == ArcaneIncarnationEntity.Command.FOLLOW,
                "客机守点只操纵其自己的法身，主机法身保持跟随");
        return null;
    }

    static String foreignSelectionRejected(ServerPlayer host) {
        var selection = ArcaneArts.selected(guest(host));
        check("foreign_instance_rejected", selection != null && selection.entry() != null
                        && guestInstances.contains(selection.entry().modification().getSlotId())
                        && ArcaneRuntime.projection(host.getUUID()).getUUID().equals(hostProjectionId),
                "客机发送主机术式 UUID 无法选中或夺取主机实例");
        return null;
    }

    static String dropped(ServerPlayer host) {
        if (guest(host) != null) return "WAIT";
        check("logout_owner_cleanup", ArcaneRuntime.projection(guestId) == null && projections(host, guestId) == 0
                        && ArcaneRuntime.activeSpells(guestId) == 0, "真实客机断线后仅清理该玩家法身和术式");
        check("other_owner_survives_logout", ArcaneRuntime.projection(host.getUUID()) != null
                        && ArcaneRuntime.projection(host.getUUID()).getUUID().equals(hostProjectionId), "另一在线玩家的原法身继续存在");
        return null;
    }

    static String rejoined(ServerPlayer host) {
        var guest = guest(host); if (guest == null || ArcaneArts.entries(guest).size() != 3) return "WAIT";
        check("rejoin_no_projection_copy", ArcaneRuntime.projection(guestId) == null && projections(host, guestId) == 0,
                "重连没有还原旧法身或自行施法");
        unchanged(host);
        return null;
    }

    static String resummoned(ServerPlayer host) {
        var projection = ArcaneRuntime.projection(guestId); if (projection == null) return "WAIT";
        check("fresh_input_new_projection", !projection.getUUID().equals(guestProjectionId)
                        && guestInstances.contains(projection.sourceId()) && projections(host, guestId) == 1,
                "重连后新按键召唤新实体，仍引用原改造 UUID");
        return null;
    }

    static String cross(ServerPlayer host) {
        var nether = host.server.getLevel(Level.NETHER);
        for (BlockPos pos : BlockPos.betweenClosed(7, 139, 7, 13, 143, 13))
            nether.setBlock(pos, pos.getY() == 139 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        guest(host).teleportTo(nether, 10.5, 140, 10.5, 0, 0);
        return null;
    }

    static String crossed(ServerPlayer host) {
        if (guest(host).level().dimension() != Level.NETHER) return "WAIT";
        check("dimension_owner_cleanup", ArcaneRuntime.projection(guestId) == null && projections(host, guestId) == 0,
                "客机离开维度，主机观察世界中的客机法身被移除");
        check("other_owner_survives_dimension", ArcaneRuntime.projection(host.getUUID()) != null
                        && ArcaneRuntime.projection(host.getUUID()).getUUID().equals(hostProjectionId), "另一法身不受客机换维度影响");
        guest(host).teleportTo(host.serverLevel(), 0.5, 120, 0.5, 0, 0);
        return null;
    }

    static String finished(ServerPlayer host) {
        unchanged(host);
        check("no_transit_projection", ArcaneRuntime.projection(guestId) == null, "回返后没有残留法身");
        return null;
    }

    private static void equip(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL); player.getInventory().clearContent();
        player.getInventory().setItem(1, new ItemStack(Items.COOKED_BEEF, 8));
        for (String name : ArcaneArtsScenario.INSTALL) {
            var template = ModificationRegistry.getTemplate(ArcaneArtsScenario.id(name)); var tier = GraftTier.requiredFor(template, 1);
            for (var cost : template.getRequirements()) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
            EquipmentGraftScenario.creditMissing(player, BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
            var payment = MaterialPayment.prepare(player, template.getRequirements(), tier, template.getChipCost());
            var mod = payment == null ? null : payment.execute(() -> ModificationRegistry.grantModification(player, template.getId()));
            if (mod == null) throw new IllegalStateException("联机材料无法合法制造 " + name);
        }
        player.getAttribute(ArcaneEnergy.MAX_ENERGY).setBaseValue(1000);
        player.getAttribute(ArcaneEnergy.ENERGY_REGEN).setBaseValue(0);
        ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
        player.getFoodData().setFoodLevel(20); player.getFoodData().setSaturation(20); player.setHealth(player.getMaxHealth());
        ModificationDataSync.sync(player, "联机术式材料夹具");
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
    }

    private static void unchanged(ServerPlayer host) {
        check("original_instances_items", ids(host).equals(hostInstances) && ids(guest(host)).equals(guestInstances)
                        && guest(host).getInventory().items.stream().map(Object::toString).toList().equals(guestInventory),
                "双方原改造 UUID 集合及客机逐槽物品保持不变");
    }

    static String foreignKey(ServerPlayer host) { return ArcaneArts.entries(host).getFirst().key(); }
    private static long projections(ServerPlayer host, UUID owner) {
        return host.serverLevel().getEntitiesOfClass(ArcaneIncarnationEntity.class, host.getBoundingBox().inflate(96), value -> value.ownerId().equals(owner)).size();
    }
    private static Set<UUID> ids(ServerPlayer player) { return ModificationRegistry.getPlayerModifications(player).stream().map(mod -> mod.getSlotId()).collect(Collectors.toSet()); }
    private static LivingEntity target(ServerPlayer host) { return (LivingEntity) host.serverLevel().getEntity(targetId); }
    private static ServerPlayer guest(ServerPlayer host) { return host.server.getPlayerList().getPlayerByName(GUEST); }
    static void check(String name, boolean value, String detail) {
        AutoShotSupport.check(ArcaneMultiplayerAutoShot.PREFIX, name, value, detail);
        if (!value) throw new IllegalStateException(name + ": " + detail);
    }
}
