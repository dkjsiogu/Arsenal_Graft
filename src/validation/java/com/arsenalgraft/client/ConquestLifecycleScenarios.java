package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.rift.conquest.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 仅验证代码建立受控原料与目标区段；所有消费、收益和缺失均调用正式服务端入口。 */
final class ConquestLifecycleScenarios {
    static final List<String> PARTS = List.of("diamond_vein", "bovine_life", "sculk_memory", "ancient_debris",
            "blaze_life", "soul_sand", "chorus_growth", "shulker_life", "end_stone");
    private static final Map<String, List<BlockPos>> NEAR = new LinkedHashMap<>(), FAR = new LinkedHashMap<>();
    private static final Map<String, List<UUID>> ENTITIES = new LinkedHashMap<>();
    private static final Map<String, UUID> INSTANCES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, ServerPlayer> OWNERS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, BlockPos> CHESTS = new LinkedHashMap<>();
    private static UUID proposal, crafted;
    private static final float RELOGIN_HEALTH_FRACTION = 0.37F;
    private static long armedAt;
    private static int cleanupWaits;
    private ConquestLifecycleScenarios() {}

    static String prepare(ServerPlayer player) {
        player.server.setDifficulty(Difficulty.NORMAL, true);
        player.teleportTo(player.serverLevel(), 8.5, 200, 8.5, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true; player.setNoGravity(true);
        var data = ConquestSavedData.get(player.server);
        transactions(player);
        for (var key : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
            ServerLevel level = player.server.getLevel(key);
            ServerPlayer owner = key == Level.OVERWORLD ? player : new FakePlayer(level,
                    new GameProfile(UUID.nameUUIDFromBytes(key.location().toString().getBytes(StandardCharsets.UTF_8)), "ConquestAudit"));
            owner.setGameMode(GameType.SURVIVAL);
            OWNERS.put(key.location(), owner);
            for (int stage = 1; stage <= 6; stage++) require("fixture_stage", data.victory(key.location(), stage, List.of(owner.getUUID())), key + " S" + stage);
            BlockPos chestPos = new BlockPos(1030, key == Level.NETHER ? 96 : 186, 28);
            level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 2);
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestPos);
            chest.setItem(0, new ItemStack(Items.APPLE, 7)); chest.setChanged();
            CHESTS.put(key.location(), chestPos);
        }
        WorldLossRuntime.refresh(player.server);
        for (int i = 0; i < PARTS.size(); i++) {
            WorldPart part = WorldPart.ALL.get(PARTS.get(i));
            var owner = OWNERS.get(part.dimension());
            var level = owner.serverLevel();
            int y = part.dimension().equals(Level.NETHER.location()) ? 100 : 190;
            List<BlockPos> near = new ArrayList<>(), far = new ArrayList<>();
            int b = 0;
            for (String id : part.blocks()) {
                var state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
                BlockPos pos = new BlockPos(24 + i * 4, y + b, 24);
                level.setBlock(pos, state, 2); near.add(pos);
                BlockPos remote = new BlockPos(1024 + i * 4, y + b++, 24);
                level.setBlock(remote, state, 2); far.add(remote);
            }
            NEAR.put(part.id(), near); FAR.put(part.id(), far);
            var template = ModificationRegistry.getTemplate(part.template());
            require("standalone_template", template != null, part.template().toString());
            InstalledModification mod = new InstalledModification(template);
            mod.setLevel(part.minimumLevel()); mod.setManufacturedBy(owner.getUUID());
            owner.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).storeManufactured(mod);
            INSTANCES.put(part.id(), mod.getSlotId());
            part.costs().forEach((item, amount) -> data.account(owner.getUUID()).credit(item, amount));
        }
        player.server.saveEverything(false, true, true);
        require("far_seed_saved", FAR.values().stream().mapToInt(List::size).sum() > 0, "远端目标已写入新隔离存档，先真实关闭后再献祭");
        return null;
    }

    private static void transactions(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        var iron = ResourceLocation.withDefaultNamespace("iron_ingot");
        data.account(player.getUUID()).credit(iron, 3_000_000_000L);
        var tooExpensive = MaterialPayment.prepare(player, List.of(new TemplateRequirement(iron, 3_000_000_001L)), GraftTier.BASIC, 0);
        require("payment_insufficient", tooExpensive == null && data.account(player.getUUID()).count(iron) == 3_000_000_000L, "余额不足无部分扣费");
        var payment = MaterialPayment.prepare(player, List.of(new TemplateRequirement(iron, 2_147_483_648L)), GraftTier.BASIC, 0);
        require("payment_rollback", payment != null && payment.execute(() -> null) == null
                && data.account(player.getUUID()).count(iron) == 3_000_000_000L, "long 付款及拒绝回滚");
        var template = ModificationRegistry.getTemplate(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "reinforced_arm"));
        data.account(player.getUUID()).credit(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft"), template.getChipCost());
        var manufacture = MaterialPayment.prepare(player, template.getRequirements(), GraftTier.BASIC, template.getChipCost());
        var mod = manufacture.execute(() -> ModificationRegistry.grantModification(player, template.getId()));
        require("manufacture", mod != null && data.account(player.getUUID()).count(iron) == 2_999_999_996L, "真实材料换取改造实例");
        crafted = mod.getSlotId();
        long balance = data.account(player.getUUID()).count(iron);
        require("stow", ModificationRegistry.removeModification(player, crafted.toString()), "卸下存回工坊");
        require("equip_same_instance", ModificationRegistry.equipStored(player, crafted) == mod
                && data.account(player.getUUID()).count(iron) == balance, "原 UUID、组件与免费再装");
        data.account(player.getUUID()).credit(ResourceLocation.withDefaultNamespace("oak_log"), 3);
        require("batch_crafting", ConquestCrafting.craft(player, ResourceLocation.withDefaultNamespace("oak_planks"), 3)
                && data.account(player.getUUID()).count(ResourceLocation.withDefaultNamespace("oak_planks")) == 12, "原版木材配方批量守恒");
        player.getInventory().items.set(0, new ItemStack(Items.DIAMOND, 12));
    }

    static String prepareWoundedReload(ServerPlayer player) {
        player.getAttribute(Attributes.MAX_HEALTH).addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "validation_transient_health"), 2.2,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        player.getFoodData().setFoodLevel(10); player.getFoodData().setSaturation(0);
        player.setHealth(player.getMaxHealth() * RELOGIN_HEALTH_FRACTION);
        var saved = player.saveWithoutId(new CompoundTag());
        require("wounded_save", Math.abs(saved.getFloat("ArsenalGraftHealthFraction") - RELOGIN_HEALTH_FRACTION) < 0.001,
                "真实玩家 NBT 保存临时增血后的 37% 生命比例");
        return null;
    }

    static String afterSeedReload(ServerPlayer player) {
        require("wounded_relogin", Math.abs(player.getHealth() / player.getMaxHealth() - RELOGIN_HEALTH_FRACTION) < 0.005,
                "真实关闭／重开后仍为 37% 生命，临时属性丢失不会补满：" + player.getHealth() + "/" + player.getMaxHealth());
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        require("instance_relogin", own.getModification(crafted) != null, "制造实例跨真实关闭／重开保留");
        player.setGameMode(GameType.SURVIVAL); player.getAbilities().invulnerable = true; player.setNoGravity(true);
        var oldOwners = Map.copyOf(OWNERS); OWNERS.clear();
        for (var entry : oldOwners.entrySet()) {
            ServerLevel level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, entry.getKey()));
            ServerPlayer owner = entry.getKey().equals(Level.OVERWORLD.location()) ? player : new FakePlayer(level, entry.getValue().getGameProfile());
            if (owner != player) owner.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).deserializeNBT(level.registryAccess(),
                    entry.getValue().getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).serializeNBT(level.registryAccess()));
            owner.setGameMode(GameType.SURVIVAL); OWNERS.put(entry.getKey(), owner);
        }
        require("unloaded_far_before_loss", FAR.values().stream().flatMap(List::stream)
                .noneMatch(pos -> player.server.overworld().hasChunkAt(pos)), "远端目标不在当前已加载区域");
        return null;
    }

    static String arm(ServerPlayer player, int index) {
        WorldPart part = WorldPart.ALL.get(PARTS.get(index));
        ServerPlayer owner = OWNERS.get(part.dimension());
        var own = owner.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var mod = own.getOwnedModification(INSTANCES.get(part.id()));
        if (part.id().equals("end_stone")) require("hover_precondition", own.equipStored(mod.getSlotId()) != null, "先装上奥术战体");
        List<UUID> spawned = new ArrayList<>();
        for (String id : part.entities()) {
            Entity entity = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).create(owner.serverLevel());
            entity.moveTo(35 + index * 4, part.dimension().equals(Level.NETHER.location()) ? 110 : 190, 35, 0, 0);
            entity.setNoGravity(true);
            if (entity instanceof Mob mob) { mob.setNoAi(true); mob.setPersistenceRequired(); }
            require("entity_before_loss", owner.serverLevel().addFreshEntity(entity), id);
            spawned.add(entity.getUUID());
        }
        ENTITIES.put(part.id(), spawned);
        proposal = ConquestSacrifices.propose(owner, part.id(), mod.getSlotId());
        require("proposal", proposal != null, part.id());
        ConquestSacrifices.arm(owner, proposal, true);
        require("hold_required", !ConquestSacrifices.commit(owner, proposal), "未满 3 秒不能提交 " + part.id());
        armedAt = ConquestSavedData.get(player.server).clock();
        cleanupWaits = 0;
        return null;
    }

    static String commit(ServerPlayer player, int index) {
        var data = ConquestSavedData.get(player.server);
        if (data.clock() - armedAt < ConquestSacrifices.HOLD_TICKS) return "WAIT";
        WorldPart part = WorldPart.ALL.get(PARTS.get(index));
        ServerPlayer owner = OWNERS.get(part.dimension());
        data.settleAll();
        var before = data.account(owner.getUUID()).copy();
        require("commit_loss", ConquestSacrifices.commit(owner, proposal), part.id());
        part.costs().forEach((item, amount) -> require("exact_sacrifice_payment",
                before.count(item) - data.account(owner.getUUID()).count(item) == amount, part.id() + " " + item + " ×" + amount));
        var mod = owner.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(INSTANCES.get(part.id()));
        require("binding", part.id().equals(mod.worldPart()), "收益绑定原实例 " + mod.getSlotId());
        if (part.id().equals("end_stone")) require("hover_before_cleanup", owner.isNoGravity(), "缺失末地石时悬浮已生效");
        require("no_repeat_commit", !ConquestSacrifices.commit(owner, proposal), "同一提案不能再扣费");
        return null;
    }

    static String checkLoss(ServerPlayer player, int index) {
        WorldPart part = WorldPart.ALL.get(PARTS.get(index));
        var owner = OWNERS.get(part.dimension()); var level = owner.serverLevel();
        for (BlockPos pos : NEAR.get(part.id())) {
            require("logical_missing", level.getBlockState(pos).isAir(), part.id() + " " + pos);
            var chunk = level.getChunkAt(pos);
            if (!chunk.getSection(chunk.getSectionIndex(pos.getY())).getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15).isAir()) {
                if (++cleanupWaits > 1200) return "物理清理超时 " + part.id();
                return "WAIT";
            }
        }
        for (UUID id : ENTITIES.get(part.id())) require("existing_entity_removed", level.getEntity(id) == null || level.getEntity(id).isRemoved(), part.id());
        for (String id : part.entities()) {
            var entity = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).create(level);
            entity.moveTo(40, 110, 40, 0, 0);
            require("new_entity_blocked", !level.addFreshEntity(entity), id);
        }
        int i = 0;
        for (String id : part.blocks()) {
            var state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
            BlockPos pos = new BlockPos(80 + index, 100 + i++, 80);
            require("new_block_blocked", !level.setBlock(pos, state, 3) && !level.getBlockState(pos).is(state.getBlock()), id);
        }
        require("old_inventory", player.getInventory().items.get(0).is(Items.DIAMOND)
                && player.getInventory().items.get(0).getCount() == 12, "旧库存不消失");
        require("physical_cleanup", true, part.id() + "：加载区段原始调色板已清空");
        return null;
    }

    static String afterLossReload(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        require("nine_saved_losses", data.dimensions().stream().mapToInt(d -> d.losses().size()).sum() == 9, "九项缺失跨真实存档重开");
        for (String id : PARTS) {
            WorldPart part = WorldPart.ALL.get(id);
            var level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, part.dimension()));
            for (BlockPos pos : FAR.get(id)) {
                var chunk = level.getChunkAt(pos);
                require("unloaded_chunk_missing", chunk.getBlockState(pos).isAir()
                        && chunk.getSection(chunk.getSectionIndex(pos.getY())).getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15).isAir(), id + " " + pos);
            }
            var fresh = level.getChunkAt(new BlockPos(2048, 90, 0));
            int[] remaining = {0};
            for (var section : fresh.getSections()) section.getStates().count((state, count) -> {
                if (part.blocks().contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())) remaining[0] += count;
            });
            require("new_chunk_missing", remaining[0] == 0, id + " · 真实方块剩余 " + remaining[0]);
        }
        require("reconciled_real_player", player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getStoredModifications().stream()
                .filter(mod -> !mod.worldPart().isEmpty()).count() == 3, "真实玩家的三个献祭实例保留，未复制");
        CHESTS.forEach((dimension, pos) -> {
            var level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            var blockEntity = level.getBlockEntity(pos);
            require("unrelated_block_entity_preserved", blockEntity instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest
                    && chest.getItem(0).is(Items.APPLE) && chest.getItem(0).getCount() == 7,
                    dimension + "：未献祭的箱子及库存跨重开保留");
        });
        return null;
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(ConquestLifecycleAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }
}
