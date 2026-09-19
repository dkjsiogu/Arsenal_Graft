package com.arsenalgraft.client;

import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreBlueprint;
import com.arsenalgraft.rift.conquest.CoreBuilder;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.model.CoreModelAssembly;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.UUID;

/** 隔离旧构件夹具：旧记录先等待毁灭授权，确认侵占并重开后步行通过。 */
final class ConquestCoreModelLifecycle {
    private static BlockPos legacy, replacement, obstacle;
    private static CoreLayout originalLayout;
    private static UUID originalId, originalOwner;
    private static int originalCount, originalStage;
    private static volatile Vec3 walkGoal;
    private static Vec3 walkStart;
    private static long walkBegan;

    private ConquestCoreModelLifecycle() {}

    static void tick(Minecraft mc) {
        Vec3 goal = walkGoal;
        if (goal == null) return;
        if (mc.screen != null) mc.setScreen(null);
        if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
        if (mc.player.position().subtract(goal).horizontalDistanceSqr() > 0.04)
            ConquestSurvivalPilot.move(mc, goal);
        else ConquestPlayerPilot.release(mc);
    }

    static String step(ServerPlayer player, int phase) {
        var data = ConquestSavedData.get(player.server);
        var core = ConquestRuntime.core(player);
        switch (phase) {
            case 0 -> prepareLegacy(player, data, core);
            case 1 -> {
                if (core.status() != CoreRecord.Status.PREVIEW) return "WAIT";
                check("model_upgrade_obstacle", core.placedCount() == originalCount + 1 && core.modelRevision() == 0
                        && player.serverLevel().getBlockState(legacy).is(ArsenalBlocks.corePart(core.layout().route(), CoreBlueprint.Part.SHELL))
                        && player.serverLevel().getBlockEntity(obstacle) instanceof ChestBlockEntity chest
                        && chest.getItem(0).is(Items.APPLE) && chest.getItem(0).getCount() == 7,
                        "缺少模型版本与毁灭授权的 READY 核心停在预览；旧构件与玩家箱内七个苹果均保留");
                ConquestConstructionFixture.build(player);
            }
            case 2 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (!core.ready()) return "WAIT";
                verifyIdentity(core);
                check("model_upgrade_geometry", player.serverLevel().getBlockState(legacy).isAir()
                        && player.serverLevel().getBlockState(replacement).is(ArsenalBlocks.corePart(core.layout().route(), CoreBlueprint.Part.MODEL))
                        && player.serverLevel().getBlockEntity(obstacle) == null
                        && core.placedCount() == originalCount, "授权后清理旧外壳与箱子并重建模型代理，没有残余旧构件");
                return "RESTART";
            }
            case 3 -> {
                verifyIdentity(core);
                check("model_upgrade_restart", core.ready(), "真实关闭并重开后，归属、阶段、布局及模型施工版本完整保留");
                walkStart = core.layout().arrival(0);
                Vec3 goal = Vec3.atBottomCenterOf(core.layout().at(0, 1, -10));
                player.teleportTo(player.serverLevel(), walkStart.x, walkStart.y, walkStart.z, 0, 0);
                player.setGameMode(GameType.SURVIVAL);
                walkBegan = player.serverLevel().getGameTime();
                walkGoal = goal;
            }
            case 4 -> {
                if (player.serverLevel().getGameTime() - walkBegan > 600) return "原模型下方步行未完成：" + player.position();
                if (player.position().subtract(walkGoal).horizontalDistanceSqr() > 0.25 || !player.onGround()) return "WAIT";
                check("walk_under_original_model", player.position().subtract(walkStart).horizontalDistance() > 9
                        && player.serverLevel().noCollision(player), "真实生存客户端经输入前进十格，模型下道路无隐形墙且正常落地");
                walkGoal = null;
                Minecraft.getInstance().execute(() -> {
                    var mc = Minecraft.getInstance();
                    ConquestPlayerPilot.release(mc);
                    AutoShotSupport.grab(mc, ConquestSystemsAutoShot.PREFIX, "model_underpass_walk");
                });
            }
            case 5 -> player.setGameMode(GameType.SPECTATOR);
            default -> { return "未知模型生命周期步骤 " + phase; }
        }
        return null;
    }

    private static void prepareLegacy(ServerPlayer player, ConquestSavedData data, CoreRecord core) {
        originalLayout = core.layout(); originalId = core.id(); originalOwner = core.owner();
        originalCount = core.placedCount(); originalStage = core.builtStage();
        var blocks = CoreBlueprint.create(originalLayout).blocks();
        var proxies = blocks.entrySet().stream().filter(entry -> entry.getValue() == CoreBlueprint.Part.MODEL)
                .map(java.util.Map.Entry::getKey).limit(2).toList();
        replacement = proxies.get(0); obstacle = proxies.get(1);
        int edge = originalLayout.width() / 2 - 2;
        legacy = originalLayout.at(edge, 4, edge);
        check("legacy_model_fixture", !blocks.containsKey(legacy) && player.serverLevel().getBlockState(legacy).isAir(),
                "仅在隔离场地插入旧登记外壳夹具");
        var shell = ArsenalBlocks.corePart(originalLayout.route(), CoreBlueprint.Part.SHELL);
        player.serverLevel().setBlockAndUpdate(legacy, shell.defaultBlockState());
        player.serverLevel().setBlockAndUpdate(replacement, shell.defaultBlockState());
        player.serverLevel().setBlockAndUpdate(obstacle, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) player.serverLevel().getBlockEntity(obstacle)).setItem(0, new ItemStack(Items.APPLE, 7));
        CompoundTag saved = data.save(new CompoundTag(), player.registryAccess());
        for (Tag value : saved.getList("Cores", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            if (!entry.getUUID("Id").equals(originalId)) continue;
            entry.remove("ModelRevision");
            entry.remove("DestructionApproval");
            var groups = entry.getList("Blocks", Tag.TAG_COMPOUND);
            for (Tag groupValue : groups) {
                var group = (CompoundTag) groupValue;
                group.putLongArray("Positions", Arrays.stream(group.getLongArray("Positions"))
                        .filter(pos -> pos != replacement.asLong()).toArray());
            }
            var group = new CompoundTag();
            group.putString("Block", BuiltInRegistries.BLOCK.getKey(shell).toString());
            group.putLongArray("Positions", new long[]{legacy.asLong(), replacement.asLong()});
            groups.add(group);
        }
        CoreBuilder.restart(core);
        var restored = ConquestSavedData.load(saved, player.registryAccess());
        restored.setDirty();
        player.server.overworld().getDataStorage().set("arsenalgraft_conquest", restored);
    }

    private static void verifyIdentity(CoreRecord core) {
        check("model_upgrade_identity", core.id().equals(originalId) && core.owner().equals(originalOwner)
                && core.layout().equals(originalLayout) && core.builtStage() == originalStage
                && core.modelRevision() == CoreModelAssembly.REVISION, "更新原模型保留核心身份、归属、阶段与布局");
    }

    private static void check(String name, boolean passed, String detail) {
        ConquestSystemsAutoShot.require(name, passed, detail);
    }
}
