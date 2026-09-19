package com.arsenalgraft.client;

import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.UUID;

import static com.arsenalgraft.client.RealmEndScenario.*;

/** 用真实龙战快照注入恢复窗口，验证缺晶和击破回调，再重新支付四水晶完成正常重开。 */
final class RealmEndRecoveryScenario {
    private static EndDragonFight.Data snapshot;
    private static int began;

    private RealmEndRecoveryScenario() {}

    static void breakDuringRestore(ServerPlayer player, Set<UUID> crystals) {
        var level = player.serverLevel();
        snapshot = EndDragonFight.Data.CODEC.parse(NbtOps.INSTANCE,
                EndDragonFight.Data.CODEC.encodeStart(NbtOps.INSTANCE, level.getDragonFight().saveData()).getOrThrow()).getOrThrow();
        require("recovery_fault_scope", snapshot.isRespawning() && crystals.size() == 4,
                "显式故障注入：从真实复活快照重新构造龙战，在首次恢复扫描前以真实伤害回调击破水晶；后续四水晶另行供给夹具");
        var restoring = new EndDragonFight(level, level.getSeed(), snapshot);
        level.setDragonFight(restoring);
        for (UUID id : crystals) if (level.getEntity(id) instanceof EndCrystal crystal)
            crystal.hurt(player.damageSources().playerAttack(player), 1);
        require("restoring_crystal_break", !restoring.saveData().isRespawning()
                && level.getBlockState(podium.west()).is(Blocks.END_PORTAL),
                "恢复列表尚未建立时，真实水晶伤害中断复活并恢复中央出口，没有空引用");
        require("crystal_break_no_refund", player.getInventory().countItem(Items.END_CRYSTAL) == 0
                && crystals.stream().noneMatch(id -> level.getEntity(id) instanceof EndCrystal crystal && crystal.isAlive()),
                "水晶被实际摧毁且不退回已消耗物品");
        level.setBlockAndUpdate(podium.west(), Blocks.AIR.defaultBlockState());
        level.setDragonFight(new EndDragonFight(level, level.getSeed(), snapshot));
        level.getDragonFight().addPlayer(player);
        began = player.server.getTickCount();
    }

    static String verifyMissing(ServerPlayer player, Set<UUID> crystals) {
        var level = player.serverLevel();
        if (level.getDragonFight().saveData().isRespawning()) {
            if (player.server.getTickCount() - began > 200) throw new IllegalStateException("缺失水晶的恢复流程未结束");
            return "WAIT";
        }
        var state = level.getDragonFight().saveData();
        require("missing_crystals_restore_exit", state.dragonKilled() && state.previouslyKilled()
                && state.dragonUUID().equals(snapshot.dragonUUID()) && state.gateways().equals(snapshot.gateways())
                && level.getBlockState(podium.west()).is(Blocks.END_PORTAL) && level.getDragons().isEmpty(),
                "实体数据加载完成后确认缺晶，恢复真实出口并保留击杀和折跃进度，不凭空生成龙");
        require("missing_crystals_reset_beams", level.getEntitiesOfClass(EndCrystal.class, new AABB(podium).inflate(128, 160, 128))
                .stream().allMatch(crystal -> !crystal.isInvulnerable() && crystal.getBeamTarget() == null),
                "中断后尖塔水晶取消复活保护和光束");
        crystals.clear(); crystalIndex = 0;
        player.getInventory().setItem(2, new ItemStack(Items.END_CRYSTAL, 4));
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        Vec3 at = Vec3.atCenterOf(podium).add(20, 17, 20);
        player.teleportTo(level, at.x, at.y, at.z, player.getYRot(), 0); player.setDeltaMovement(Vec3.ZERO);
        return null;
    }
}
