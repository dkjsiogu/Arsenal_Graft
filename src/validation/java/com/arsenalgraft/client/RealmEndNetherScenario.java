package com.arsenalgraft.client;

import com.arsenalgraft.realm.RealmRuntime;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.arsenalgraft.client.RealmEndScenario.*;

/** 先检查未改动的真实下界落点，再提供原版点火所需的明确框架夹具。 */
final class RealmEndNetherScenario {
    private RealmEndNetherScenario() {}

    static String frame(ServerPlayer player) {
        if (!player.level().dimension().equals(netherKey)) return "WAIT";
        var level = player.serverLevel();
        var feet = player.blockPosition(); var floor = feet.below(); var support = level.getBlockState(floor);
        require("nether_safe_arrival", !player.isOnFire() && !player.isInLava()
                && level.getFluidState(feet).isEmpty() && support.isFaceSturdy(level, floor, Direction.UP)
                && !support.is(Blocks.MAGMA_BLOCK) && !support.is(Blocks.CAMPFIRE) && !support.is(Blocks.SOUL_CAMPFIRE),
                "步行穿门后停留超过两秒，未着火、未落入流体，实际支撑地面安全；检查先于框架夹具");
        netherPortal = feet.east(6);
        RealmRuntime.get(player.server).gates().close(player.getUUID());
        require("nether_identity", level.dimensionType().hasCeiling() && level.getDragonFight() == null,
                "已有下界幻化仍保留下界生态且不创建龙战");
        for (int x = -2; x <= 3; x++) for (int z = -2; z <= 4; z++) {
            level.setBlockAndUpdate(netherPortal.offset(x, -1, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
            for (int y = 0; y < 5; y++) level.setBlockAndUpdate(netherPortal.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) if (x == -1 || x == 2 || y == -1 || y == 3)
            level.setBlockAndUpdate(netherPortal.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState());
        player.setGameMode(GameType.SURVIVAL); player.setInvulnerable(true);
        player.getAbilities().flying = false; player.getAbilities().mayfly = false; player.onUpdateAbilities();
        Vec3 at = Vec3.atBottomCenterOf(netherPortal.south(3)); player.teleportTo(level, at.x, at.y, at.z, 180, 0);
        player.getInventory().setItem(3, new ItemStack(Items.FLINT_AND_STEEL));
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges(); return null;
    }

    static String lit(ServerPlayer player) {
        if (!player.level().getBlockState(netherPortal).is(Blocks.NETHER_PORTAL)) return "WAIT";
        int blocks = 0;
        for (int x = 0; x < 2; x++) for (int y = 0; y < 3; y++)
            if (player.level().getBlockState(netherPortal.offset(x, y, 0)).is(Blocks.NETHER_PORTAL)) blocks++;
        require("nether_real_ignition", blocks == 6 && player.getInventory().getItem(3).getDamageValue() == 1,
                "真实打火石消耗耐久，并在私人下界通过原版形状生成六格门面"); return null;
    }
}
