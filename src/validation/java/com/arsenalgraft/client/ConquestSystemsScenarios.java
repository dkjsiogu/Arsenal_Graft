package com.arsenalgraft.client;

import com.arsenalgraft.api.*;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.HostModificationActionPacket;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualSavedData;
import com.arsenalgraft.rift.conquest.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 场地和原料显式给定；事务和生命周期用正式服务及真实网络请求验证。 */
final class ConquestSystemsScenarios {
    static final int COMPLETE = 26;
    private static final ResourceLocation BOOK = id("arsenalgraft:enchanted/book");
    private static final ResourceLocation POTION = id("arsenalgraft:potion/potion");
    private static final ResourceLocation MILK = id("arsenalgraft:fluid/milk");
    private static List<BlockPos> oldBlocks;
    private static BlockPos obstacle, placement;
    private static int previous = -1, oldCount;
    private static long began;
    private static int savedClearance;
    private static UUID instance, hostId, oldOwner, coreId;
    private static UUID hostOrder;
    private static volatile boolean hostInstallSent;
    private static BodyHostEntity deadHost;

    private ConquestSystemsScenarios() {}

    static String step(ServerPlayer player, int phase) {
        if (phase < 0) return ConquestCoreModelLifecycle.step(player, phase + 6);
        var data = ConquestSavedData.get(player.server);
        if (previous != phase) { previous = phase; began = data.clock(); }
        if (data.clock() - began > 6000) return "框架步骤超时 " + phase;
        var core = phase >= 22 ? data.cores().stream().filter(record -> record.id().equals(coreId)).findFirst().orElse(null)
                : ConquestRuntime.core(player);
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var account = data.account(player.getUUID());
        switch (phase) {
            case 0 -> {
                coreId = core.id();
                oldBlocks = positions(core); oldCount = core.placedCount();
                BlockPos seed = new BlockPos(264, 140, 8);
                player.teleportTo(player.serverLevel(), 264.5, 145, 8.5, 0, 0);
                player.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
                ConquestRuntime.selectSeed(player, seed); ConquestRuntime.preview(player, RiftRitualRoute.MECHANICAL);
                core.preview(new CoreLayout(CoreLayout.align(seed), RiftRitualRoute.MECHANICAL, 6, true, 1), seed);
                obstacle = CoreBlueprint.create(core.requested()).blocks().keySet().stream().filter(pos -> !pos.equals(seed)).findFirst().orElseThrow();
                chest(player, obstacle); ConquestConstructionFixture.build(player);
            }
            case 1 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() != CoreRecord.Status.WARNING) return "WAIT";
                check("warning_preserves_old", core.placedCount() == oldCount && apples(player, obstacle) == 7,
                        "撤离预告期间保留原巨构 " + oldCount + " 个构件与新址箱内物品");
            }
            case 2 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (core.status() != CoreRecord.Status.CLEARING
                        || core.cleared() < new CoreClearance(core.requested()).chunkVolume() + 128) return "WAIT";
                savedClearance = core.cleared();
                check("partial_clearance", true, "低顶旋转巨构迁址清场中，已扫描 " + savedClearance + " 个方块");
                return "RESTART";
            }
            case 3 -> {
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (!core.ready()) return "WAIT";
                check("migration_restart", core.layout().center().getX() == 264 && core.layout().lowCeiling()
                        && core.layout().rotation() == 1 && core.modelRevision() == com.arsenalgraft.rift.model.CoreModelAssembly.REVISION
                        && core.builtStage() == 6 && core.cleared() >= savedClearance
                        && oldBlocks.stream().allMatch(pos -> player.serverLevel().getBlockState(pos).isAir()),
                        "真实重开继续清场及施工，旧址专用构件全部移除，新址保留低顶、旋转、阶段与原模型版本");
                check("construction_consumes_obstacle", player.serverLevel().getBlockEntity(obstacle) == null
                        && player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                                new AABB(obstacle).inflate(8)).stream().noneMatch(item -> item.getItem().is(Items.APPLE)),
                        "授权后的迁址摧毁箱子与箱内苹果，没有生成清场掉落");
                var at = core.layout().arrival(0); player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 0, 0);
                player.setGameMode(GameType.SURVIVAL);
            }
            case 4 -> {
                player.serverLevel().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
                player.setHealth(player.getMaxHealth() * 0.5F);
                manufacture(player, "ironhide_plating");
            }
            case 5 -> {
                check("install_preserves_wound", Math.abs(player.getHealth() / player.getMaxHealth() - 0.5) < 0.001,
                        "实际安装后经身体规则仍保留一半生命");
                own.clearAllModifications(player);
            }
            case 6 -> {
                check("remove_preserves_wound", Math.abs(player.getHealth() / player.getMaxHealth() - 0.5) < 0.001,
                        "实际卸载及规则过期保持同一伤势");
                player.serverLevel().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(true, player.server);
                player.getFoodData().setFoodLevel(20); player.getFoodData().setSaturation(6);
            }
            case 7 -> {
                check("vanilla_food_heals", player.getHealth() / player.getMaxHealth() > 0.55,
                        "真实 FoodData tick 经 Mixin 恢复比例生命：" + player.getHealth() + "/" + player.getMaxHealth());
                float before = player.getHealth(); com.arsenalgraft.combat.CombatSurvivalScaling.apply(player);
                check("login_no_free_heal", player.getHealth() == before, "再次应用基础生命不会补满");
                player.getInventory().clearContent(); account.credit(BOOK, 2);
                int variant = ConquestDelivery.variants(BOOK, player.level().dimension().location(), player.registryAccess()).indexOf(id("minecraft:mending"));
                check("book_source_variant", variant >= 0, "主世界交易来源允许经验修补");
                send("VARIANT", BOOK, variant);
            }
            case 8 -> {
                check("enchanted_delivery", player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.ENCHANTED_BOOK)
                        && stack.has(DataComponents.STORED_ENCHANTMENTS)) && account.count(BOOK) == 1,
                        "真实变体包交付带附魔组件的书，只扣一份额度");
                check("invalid_variant", !ConquestDelivery.deliverVariant(player, BOOK, -1) && account.count(BOOK) == 1, "非法选项不扣款");
                account.credit(POTION, 1); send("VARIANT", POTION, 0);
            }
            case 9 -> {
                check("potion_delivery", player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.POTION)
                        && stack.has(DataComponents.POTION_CONTENTS)) && account.count(POTION) == 0, "药水交付保留配方组件");
                player.getInventory().clearContent(); player.getInventory().setItem(0, new ItemStack(Items.BUCKET));
                account.credit(MILK, 2); send("FILL", MILK, 0);
            }
            case 10 -> {
                check("paid_container", player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.MILK_BUCKET))
                        && account.count(MILK) == 1 && !ConquestDelivery.fillContainer(player, MILK), "只消耗已有桶；无桶不能复制容器");
                for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                account.credit(id("minecraft:bucket"), 1);
                check("full_inventory_rollback", !ConquestDelivery.fillContainer(player, MILK)
                        && data.account(player.getUUID()).count(MILK) == 1
                        && data.account(player.getUUID()).count(id("minecraft:bucket")) == 1,
                        "背包满时奶与桶的付款共同回滚");
                player.getInventory().clearContent(); preparePlacement(player, 640);
                data.account(player.getUUID()).credit(id("arsenalgraft:living/cow"), 1); send("PLACE", id("arsenalgraft:living/cow"), 0);
            }
            case 11 -> {
                check("living_delivery", player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Cow.class,
                        new AABB(placement).inflate(6)).size() == 1 && account.count(id("arsenalgraft:living/cow")) == 0,
                        "真实放置一只活牛，并消耗同一库存额度");
                preparePlacement(player, 658); account.credit(id("arsenalgraft:block/spawner"), 1); send("PLACE", id("arsenalgraft:block/spawner"), 0);
            }
            case 12 -> {
                var be = player.serverLevel().getBlockEntity(placement);
                check("empty_spawner", player.serverLevel().getBlockState(placement).is(Blocks.SPAWNER) && be != null
                        && be.getPersistentData().getBoolean("arsenalgraft_empty_object"), "交付刷怪笼是有状态的空对象");
                preparePlacement(player, 676); account.credit(id("arsenalgraft:block/nether_portal"), 1); send("PLACE", id("arsenalgraft:block/nether_portal"), 0);
            }
            case 13 -> {
                check("nether_portal_shape", count(player, Blocks.NETHER_PORTAL, 5) == 6 && count(player, Blocks.OBSIDIAN, 5) == 14,
                        "下界门包含 2×3 门面与完整框架");
                preparePlacement(player, 694); account.credit(id("arsenalgraft:block/end_portal"), 1); send("PLACE", id("arsenalgraft:block/end_portal"), 0);
            }
            case 14 -> {
                check("end_portal_shape", count(player, Blocks.END_PORTAL, 5) == 9 && count(player, Blocks.END_PORTAL_FRAME, 5) == 12,
                        "末地门交付九格门面与十二个带眼门框");
                preparePlacement(player, 712); account.credit(id("arsenalgraft:block/end_gateway"), 1); send("PLACE", id("arsenalgraft:block/end_gateway"), 0);
            }
            case 15 -> {
                check("gateway_shape", player.serverLevel().getBlockState(placement.above(2)).is(Blocks.END_GATEWAY)
                        && count(player, Blocks.BEDROCK, 5) == 12, "末地折跃门按原版十字形生成，可放在平地上");
                preparePlacement(player, 740);
                InstalledModification mod = manufacture(player, "reinforced_arm"); instance = mod.getSlotId();
                for (var component : mod.getComponents().values()) if (component instanceof InventoryComponent inventory) {
                    ItemStack weapon = new ItemStack(Items.IRON_SWORD); weapon.setDamageValue(37); inventory.setItem(0, weapon);
                }
                Minecraft.getInstance().execute(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new ModificationActionPacket(
                        ModificationActionPacket.Action.UNINSTALL, null, instance.toString(), UUID.randomUUID())));
            }
            case 16 -> {
                if (own.getStoredModifications().stream().noneMatch(mod -> mod.getSlotId().equals(instance))) return "WAIT";
                BodyHostEntity host = ArsenalEntityTypes.MECHANICAL_AUTOMATON.get().create(player.serverLevel());
                host.moveTo(player.getX() + 2, player.getY(), player.getZ()); host.claimControl(player.getUUID());
                player.serverLevel().addFreshEntity(host); hostId = host.getUUID();
                hostOrder = UUID.randomUUID(); hostInstallSent = false;
            }
            case 17 -> {
                var host = (BodyHostEntity) player.serverLevel().getEntity(hostId);
                if (host == null) return "WAIT";
                if (!hostInstallSent) {
                    hostInstallSent = true;
                    int entityId = host.getId();
                    Minecraft.getInstance().execute(() -> {
                        var level = Minecraft.getInstance().level;
                        if (level == null || !(level.getEntity(entityId) instanceof BodyHostEntity seen)
                                || !seen.getUUID().equals(hostId)) { hostInstallSent = false; return; }
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new HostModificationActionPacket(
                                HostModificationActionPacket.Action.INSTALL, entityId, id("arsenalgraft:reinforced_arm"), hostOrder));
                    });
                    return "WAIT";
                }
                if (host.modificationInventory().getAllModifications().isEmpty()) {
                    if (data.clock() - began > 200) return "宿主安装未完成：服务端实体 " + host.getId()
                            + "，距离平方 " + player.distanceToSqr(host) + "，订单已接收 " + own.orderCompleted(hostOrder)
                            + "，原实例仍在玩家仓库 " + (own.getOwnedModification(instance) != null);
                    return "WAIT";
                }
                check("host_same_instance", host.modificationInventory().getAllModifications().iterator().next().getSlotId().equals(instance)
                        && own.getOwnedModification(instance) == null, "实际宿主安装包移动原实例，玩家侧不残留副本");
                deadHost = host; host.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
                ConquestHostRecovery.died(host);
            }
            case 18 -> {
                if (own.getOwnedModification(instance) == null) return "WAIT";
                check("host_return_once", own.getStoredModifications().stream().filter(mod -> mod.getSlotId().equals(instance)).count() == 1,
                        "宿主实际死亡及重复回调只返还一个实例");
                return "RESTART";
            }
            case 19 -> {
                ConquestHostRecovery.claim(player);
                InstalledModification mod = own.getOwnedModification(instance);
                check("host_restart_receipt", mod != null && own.getStoredModifications().stream().filter(value -> value.getSlotId().equals(instance)).count() == 1
                        && mod.getComponents().values().stream().filter(InventoryComponent.class::isInstance).map(InventoryComponent.class::cast)
                        .anyMatch(inventory -> inventory.getItem(0).is(Items.IRON_SWORD) && inventory.getItem(0).getDamageValue() == 37),
                        "真实重开后收件回执不复制，原武器磨损保留");
                player.setGameMode(GameType.SPECTATOR); player.teleportTo(player.serverLevel(), 480.5, 162, 2.5, 0, 0);
                oldOwner = UUID.randomUUID(); CompoundTag old = new CompoundTag(); old.putString("Dimension", "minecraft:overworld");
                old.putString("Route", "mechanical"); ListTag nodes = new ListTag();
                nodes.add(oldNode(new BlockPos(480, 160, 0), Blocks.IRON_ORE));
                nodes.add(oldNode(new BlockPos(481, 160, 0), Blocks.DIAMOND_ORE)); old.put("Nodes", nodes);
                player.serverLevel().setBlockAndUpdate(new BlockPos(480, 160, 0), Blocks.AIR.defaultBlockState());
                chest(player, new BlockPos(481, 160, 0)); RiftRitualSavedData.get(player.server).put(oldOwner, old);
            }
            case 20 -> {
                if (!player.serverLevel().getBlockState(new BlockPos(480, 160, 0)).is(Blocks.IRON_ORE)) return "WAIT";
                check("legacy_protects_build", apples(player, new BlockPos(481, 160, 0)) == 7
                        && RiftRitualSavedData.get(player.server).entries().containsKey(oldOwner), "旧地形只归还空位，玩家箱子保留并延后处理");
                player.serverLevel().setBlockAndUpdate(new BlockPos(481, 160, 0), Blocks.AIR.defaultBlockState());
            }
            case 21 -> {
                if (RiftRitualSavedData.get(player.server).entries().containsKey(oldOwner)) return "WAIT";
                check("legacy_one_shot", player.serverLevel().getBlockState(new BlockPos(481, 160, 0)).is(Blocks.DIAMOND_ORE),
                        "让出位置后归还原方块，旧账本条目清除，不恢复旧产线");
                ConquestRuntime.dismantle(player);
            }
            case 22 -> { if (core.status() != CoreRecord.Status.RETIRED) return "WAIT"; }
            case 23 -> {
                check("retired_core", core.placedCount() == 0 && player.serverLevel().getBlockState(new BlockPos(480, 160, 0)).is(Blocks.IRON_ORE),
                        "拆除只删除归属构件，归还的世界方块保留");
                return "RESTART";
            }
            case 24 -> {
                check("retirement_restart", core.status() == CoreRecord.Status.RETIRED && core.placedCount() == 0
                        && !RiftRitualSavedData.get(player.server).entries().containsKey(oldOwner), "拆除和旧账本完成标志跨真实重开持久化");
            }
            case 25 -> { return null; }
            default -> { return "未定义框架步骤 " + phase; }
        }
        return null;
    }

    private static List<BlockPos> positions(CoreRecord core) {
        var result = new ArrayList<BlockPos>();
        for (Tag tag : core.save(true).getList("Blocks", Tag.TAG_COMPOUND))
            for (long packed : ((CompoundTag) tag).getLongArray("Positions")) result.add(BlockPos.of(packed));
        return List.copyOf(result);
    }

    static void verifyUnloadScheduling(ServerPlayer player) {
        try {
            var map = player.serverLevel().getChunkSource().chunkMap;
            var field = net.minecraft.server.level.ChunkMap.class.getDeclaredField("unloadQueue");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") var queue = (java.util.Queue<Runnable>) field.get(map);
            var drain = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("processUnloads", java.util.function.BooleanSupplier.class);
            drain.setAccessible(true);
            var completed = new java.util.concurrent.atomic.AtomicInteger();
            queue.add(completed::incrementAndGet);
            queue.add(completed::incrementAndGet);
            drain.invoke(map, (java.util.function.BooleanSupplier) () -> true);
            ConquestInvasionAutoShot.check("unload_ready_tasks", completed.get() == 2, "真实区块卸载队列正常处理已就绪任务");
            var released = new java.util.concurrent.atomic.AtomicBoolean();
            var attempts = new java.util.concurrent.atomic.AtomicInteger();
            Runnable waiting = new Runnable() {
                @Override public void run() {
                    if (attempts.incrementAndGet() > 8) throw new IllegalStateException("未完成卸载在同一轮无限重试");
                    if (!released.get()) queue.add(this);
                    else completed.incrementAndGet();
                }
            };
            try {
                queue.add(waiting);
                drain.invoke(map, (java.util.function.BooleanSupplier) () -> true);
                ConquestInvasionAutoShot.check("unload_yields_pending", attempts.get() == 1 && queue.contains(waiting),
                        "未完成任务只试一次并保留，允许外部生成任务继续运行");
                released.set(true);
                drain.invoke(map, (java.util.function.BooleanSupplier) () -> true);
                ConquestInvasionAutoShot.check("unload_retry_completes", attempts.get() == 2 && completed.get() == 3 && !queue.contains(waiting),
                        "依赖完成后下一轮执行原任务一次，没有丢失或重复完成");
            } finally { released.set(true); queue.remove(waiting); }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("区块卸载调度回归失败", error);
        }
    }
    private static void preparePlacement(ServerPlayer player, int x) {
        placement = new BlockPos(x, 150, 0);
        for (BlockPos floor : BlockPos.betweenClosed(placement.offset(-4, -1, -4), placement.offset(4, -1, 4)))
            player.serverLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        float pitch = (float) Math.toDegrees(Math.atan2(player.getEyeHeight() + 0.01, 4));
        player.teleportTo(player.serverLevel(), x + 0.5, 150, 4.5, 180, pitch);
    }
    private static int count(ServerPlayer player, Block block, int radius) {
        int count = 0;
        for (BlockPos at : BlockPos.betweenClosed(placement.offset(-radius, -radius, -radius), placement.offset(radius, radius, radius)))
            if (player.serverLevel().getBlockState(at).is(block)) count++;
        return count;
    }
    private static void chest(ServerPlayer player, BlockPos at) {
        player.serverLevel().setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) player.serverLevel().getBlockEntity(at)).setItem(0, new ItemStack(Items.APPLE, 7));
    }
    private static int apples(ServerPlayer player, BlockPos at) {
        return player.serverLevel().getBlockEntity(at) instanceof ChestBlockEntity chest && chest.getItem(0).is(Items.APPLE) ? chest.getItem(0).getCount() : -1;
    }
    private static CompoundTag oldNode(BlockPos at, Block block) {
        CompoundTag node = new CompoundTag(); node.putInt("X", at.getX()); node.putInt("Y", at.getY()); node.putInt("Z", at.getZ());
        node.putBoolean("Depleted", true); node.put("State", NbtUtils.writeBlockState(block.defaultBlockState())); return node;
    }
    private static InstalledModification manufacture(ServerPlayer player, String name) {
        var template = ModificationRegistry.getTemplate(id("arsenalgraft:" + name));
        var account = ConquestSavedData.get(player.server).account(player.getUUID());
        template.getRequirements().forEach(cost -> account.credit(cost.itemId(), cost.count()));
        var tier = GraftTier.requiredFor(template, 1); account.credit(BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
        return MaterialPayment.prepare(player, template.getRequirements(), tier, template.getChipCost())
                .execute(() -> ModificationRegistry.grantModification(player, template.getId()));
    }
    private static ResourceLocation id(String id) { return ResourceLocation.parse(id); }
    private static void check(String name, boolean passed, String detail) { ConquestSystemsAutoShot.require(name, passed, detail); }
    private static void send(String action, ResourceLocation key, int value) {
        Minecraft.getInstance().execute(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new ConquestActionPacket(
                ConquestActionPacket.Action.valueOf(action), value, new UUID(0, 0), key.toString(), 0, UUID.randomUUID())));
    }
}
