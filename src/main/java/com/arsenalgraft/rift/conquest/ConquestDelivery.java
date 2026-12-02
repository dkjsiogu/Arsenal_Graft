package com.arsenalgraft.rift.conquest;

import net.minecraft.network.chat.Component;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 受目录约束的特殊交付：合法附魔、流体、活体和完整自然对象。 */
public final class ConquestDelivery {
    private static final JsonObject VARIANTS = ConquestCatalog.readData("item-variants").getAsJsonObject();

    private ConquestDelivery() {}

    public static List<ResourceLocation> variants(ResourceLocation resource, ResourceLocation dimension,
                                                 net.minecraft.core.HolderLookup.Provider registries) {
        if (!VARIANTS.has(resource.toString())) return List.of();
        var row = VARIANTS.getAsJsonObject(resource.toString());
        if (!row.has(dimension.toString())) return List.of();
        List<ResourceLocation> options = new ArrayList<>();
        var baseId = ResourceLocation.withDefaultNamespace(resource.getPath().substring(resource.getPath().indexOf('/') + 1));
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(baseId));
        row.getAsJsonArray(dimension.toString()).forEach(value -> {
            ResourceLocation id = ResourceLocation.parse(value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString());
            if (resource.getPath().startsWith("enchanted/")) {
                var enchantment = registries.lookupOrThrow(Registries.ENCHANTMENT).get(ResourceKey.create(Registries.ENCHANTMENT, id));
                if (enchantment.isEmpty() || allowedEnchantmentLevel(resource, dimension, id, stack, enchantment.get()) == 0) return;
            }
            if (!options.contains(id)) options.add(id);
        });
        return List.copyOf(options);
    }

    public static boolean deliverVariant(ServerPlayer player, ResourceLocation resource, int index) {
        var source = ConquestSavedData.get(player.server).dimension(player.level().dimension().location()).source();
        var options = variants(resource, source, player.registryAccess());
        if (index < 0 || index >= options.size()) return false;
        var option = options.get(index);
        String path = resource.getPath();
        if (path.startsWith("enchanted/")) {
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(path.substring(10)));
            var enchantment = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolder(ResourceKey.create(Registries.ENCHANTMENT, option)).orElse(null);
            if (enchantment == null || item == Items.AIR) return false;
            ItemStack result = new ItemStack(item);
            int level = allowedEnchantmentLevel(resource, source, option, result, enchantment);
            if (level == 0) return false;
            if (item == Items.BOOK) result = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(enchantment, level));
            else {
                if (!enchantment.value().canEnchant(result)) return false;
                result.enchant(enchantment, level);
            }
            return ConquestInventory.give(player, resource, result, 1) == 1;
        }
        if (path.startsWith("potion/")) {
            var potion = player.registryAccess().registryOrThrow(Registries.POTION)
                    .getHolder(ResourceKey.create(Registries.POTION, option)).orElse(null);
            if (potion == null) return false;
            ItemStack result = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(path.substring(7))));
            result.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
            return ConquestInventory.give(player, resource, result, 1) == 1;
        }
        return false;
    }

    /** 用原版附魔能力和来源等级区间求可出现的最高等级，随机附魔保留其原版上限。 */
    public static int allowedEnchantmentLevel(ResourceLocation resource, ResourceLocation dimension, ResourceLocation id,
            ItemStack item, net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment) {
        if (!VARIANTS.has(resource.toString())) return 0;
        var dimensions = VARIANTS.getAsJsonObject(resource.toString());
        if (!dimensions.has(dimension.toString()) || !item.is(Items.BOOK) && !enchantment.value().canEnchant(item)) return 0;
        int highest = 0;
        for (var element : dimensions.getAsJsonArray(dimension.toString())) {
            var rule = element.getAsJsonObject();
            if (!rule.get("id").getAsString().equals(id.toString())) continue;
            if (rule.get("mode").getAsString().equals("random")) highest = enchantment.value().getMaxLevel();
            else if (item.getEnchantmentValue() > 0 && item.isPrimaryItemFor(enchantment)) {
                int min = Math.max(1, Math.round((rule.get("min").getAsInt() + 1) * 0.85f));
                int max = Math.round((rule.get("max").getAsInt() + 1 + 2 * (item.getEnchantmentValue() / 4)) * 1.15f);
                for (int level = enchantment.value().getMaxLevel(); level >= 1; level--) {
                    if (enchantment.value().getMinCost(level) <= max && enchantment.value().getMaxCost(level) >= min) {
                        highest = Math.max(highest, level); break;
                    }
                }
            }
        }
        return highest;
    }

    /** 容器由玩家支付，避免奶桶和蜂蜜瓶凭空复制桶／玻璃。 */
    public static boolean fillContainer(ServerPlayer player, ResourceLocation resource) {
        String fluid = resource.getPath().replace("fluid/", "");
        var item = switch (fluid) {
            case "water" -> Items.WATER_BUCKET; case "lava" -> Items.LAVA_BUCKET;
            case "milk" -> Items.MILK_BUCKET; case "honey" -> Items.HONEY_BOTTLE;
            case "powder_snow" -> Items.POWDER_SNOW_BUCKET; default -> Items.AIR;
        };
        if (!resource.getNamespace().equals("arsenalgraft") || !resource.getPath().startsWith("fluid/") || item == Items.AIR) return false;
        var container = fluid.equals("honey") ? Items.GLASS_BOTTLE : Items.BUCKET;
        var payment = MaterialPayment.prepare(player, List.of(new TemplateRequirement(resource, 1),
                new TemplateRequirement(BuiltInRegistries.ITEM.getKey(container), 1)), GraftTier.BASIC, 0);
        if (payment == null) return false;
        return Boolean.TRUE.equals(payment.execute(() -> player.getInventory().add(new ItemStack(item)) ? Boolean.TRUE : null));
    }

    public static boolean place(ServerPlayer player, ResourceLocation resource) {
        if (!com.arsenalgraft.realm.RealmProtection.mayBuild(player)) return false;
        if (ConquestCatalog.sources().stream().noneMatch(source -> source.resource().equals(resource))
                && ConquestCrafting.recipes().stream().noneMatch(recipe -> recipe.output().equals(resource))) return false;
        var data = ConquestSavedData.get(player.server);
        data.settleAll();
        if (data.account(player.getUUID()).count(resource) < 1) return false;
        BlockHitResult hit = player.level().clip(new ClipContext(player.getEyePosition(),
                player.getEyePosition().add(player.getLookAngle().scale(6)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) { ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.deliver_aim")); return false; }
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        if (!player.serverLevel().hasChunkAt(pos) || !player.serverLevel().mayInteract(player, pos)) return false;
        String path = resource.getPath();
        if (path.startsWith("living/")) return release(player, resource, pos);
        Map<BlockPos, BlockState> blocks = object(resource, pos);
        if (blocks.isEmpty()) return false;
        var level = player.serverLevel();
        for (var entry : blocks.entrySet()) {
            BlockPos at = entry.getKey();
            if (!level.hasChunkAt(at) || level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at)
                    || !level.mayInteract(player, at) || !level.getBlockState(at).isAir()
                    || WorldLossRuntime.missing(level, entry.getValue())
                    || !clearForObject(player, at, entry.getValue())) {
                ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.deliver_blocked"));
                return false;
            }
        }
        if (!data.account(player.getUUID()).pay(Map.of(resource, 1L))) return false;
        List<BlockPos> placed = new ArrayList<>();
        for (var entry : blocks.entrySet()) {
            if (!level.setBlock(entry.getKey(), entry.getValue(), 2)) {
                placed.forEach(at -> level.setBlock(at, Blocks.AIR.defaultBlockState(), 2));
                data.account(player.getUUID()).credit(resource, 1);
                return false;
            }
            placed.add(entry.getKey());
            var blockEntity = level.getBlockEntity(entry.getKey());
            if (blockEntity != null && (entry.getValue().is(Blocks.SPAWNER) || entry.getValue().is(Blocks.TRIAL_SPAWNER)
                    || entry.getValue().is(Blocks.VAULT))) {
                blockEntity.getPersistentData().putBoolean("arsenalgraft_empty_object", true);
                blockEntity.setChanged();
            }
        }
        data.setDirty();
        return true;
    }

    private static boolean clearForObject(ServerPlayer player, BlockPos pos, BlockState state) {
        var shape = state.getCollisionShape(player.level(), pos);
        return shape.isEmpty() || player.level().noCollision(null, shape.bounds().move(pos));
    }

    private static boolean release(ServerPlayer player, ResourceLocation resource, BlockPos pos) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.withDefaultNamespace(resource.getPath().substring(7)));
        if (type == null || WorldLossRuntime.missing(player.level(), type)) return false;
        Entity entity = type.create(player.serverLevel());
        if (entity == null) return false;
        entity.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot(), 0);
        if (!player.level().noCollision(entity)) return false;
        if (entity instanceof Mob mob) {
            mob.finalizeSpawn(player.serverLevel(), player.level().getCurrentDifficultyAt(pos), MobSpawnType.EVENT, null);
            mob.setPersistenceRequired();
        }
        var data = ConquestSavedData.get(player.server);
        if (!data.account(player.getUUID()).pay(Map.of(resource, 1L))) return false;
        if (!player.serverLevel().addFreshEntity(entity)) {
            data.account(player.getUUID()).credit(resource, 1);
            return false;
        }
        data.setDirty();
        return true;
    }

    private static Map<BlockPos, BlockState> object(ResourceLocation resource, BlockPos pos) {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        String path = resource.getPath();
        if (path.equals("fluid/water")) blocks.put(pos, Blocks.WATER.defaultBlockState());
        else if (path.equals("fluid/lava")) blocks.put(pos, Blocks.LAVA.defaultBlockState());
        else if (path.equals("fluid/powder_snow")) blocks.put(pos, Blocks.POWDER_SNOW.defaultBlockState());
        else if (path.equals("block/nether_portal")) {
            // 框架必须先完整，原版相邻形状更新会熄灭尚无完整框架的门面。
            for (int x = -1; x <= 2; x++) for (int y = 0; y <= 4; y++)
                if (x == -1 || x == 2 || y == 0 || y == 4) blocks.put(pos.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState());
            for (int x = 0; x <= 1; x++) for (int y = 1; y <= 3; y++) blocks.put(pos.offset(x, y, 0),
                    Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X));
        } else if (path.equals("block/end_portal")) {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) blocks.put(pos.offset(x, 0, z), Blocks.END_PORTAL.defaultBlockState());
            for (int i = -1; i <= 1; i++) {
                frame(blocks, pos.offset(i, 0, -2), Direction.SOUTH); frame(blocks, pos.offset(i, 0, 2), Direction.NORTH);
                frame(blocks, pos.offset(-2, 0, i), Direction.EAST); frame(blocks, pos.offset(2, 0, i), Direction.WEST);
            }
        } else if (path.equals("block/end_gateway")) {
            BlockPos center = pos.above(2);
            blocks.put(center, Blocks.END_GATEWAY.defaultBlockState());
            blocks.put(center.above(2), Blocks.BEDROCK.defaultBlockState());
            blocks.put(pos, Blocks.BEDROCK.defaultBlockState());
            for (int y : new int[]{-1, 1}) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                if (x == 0 || z == 0) blocks.put(center.offset(x, y, z), Blocks.BEDROCK.defaultBlockState());
            }
        } else if (path.startsWith("block/")) {
            var id = ResourceLocation.withDefaultNamespace(path.substring(6));
            if (BuiltInRegistries.BLOCK.containsKey(id)) blocks.put(pos, BuiltInRegistries.BLOCK.get(id).defaultBlockState());
        }
        return blocks;
    }

    private static void frame(Map<BlockPos, BlockState> blocks, BlockPos pos, Direction facing) {
        blocks.put(pos, Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(EndPortalFrameBlock.FACING, facing).setValue(EndPortalFrameBlock.HAS_EYE, true));
    }
}
