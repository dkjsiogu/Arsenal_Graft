package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 装备实机的固定物资与靶场夹具；产品操作由客户端菜单和攻击输入完成。 */
final class EquipmentGraftScenario {
    static final Item[] ITEMS = {Items.IRON_SWORD, Items.IRON_CHESTPLATE, Items.BOW, Items.TRIDENT};
    static final RiftRitualRoute[] ROUTES = {RiftRitualRoute.MECHANICAL, RiftRitualRoute.FLESH,
            RiftRitualRoute.MAGIC, RiftRitualRoute.MECHANICAL};
    static final UUID[] IDS = new UUID[ITEMS.length];
    static UUID targetId;
    static int originalButton;
    private static ItemStack before, refused;
    private static EquipmentGraft.Quote quote;
    private static Map<ResourceLocation, Long> money, refusedMoney;
    private static Map<UUID, ItemStack> saved;
    private static Map<ResourceLocation, Long> savedMoney;
    private static int swordWear, bowWear, tridentWear;
    private static float targetHealth;

    private EquipmentGraftScenario() {}

    static String setup(ServerPlayer player) {
        var level = player.serverLevel();
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        for (BlockPos pos : BlockPos.betweenClosed(-5, 88, -18, 5, 95, 5))
            level.setBlock(pos, pos.getY() == 88 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        player.teleportTo(level, 0.5, 89, 0.5, 180, 0);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        for (int i = 0; i < ITEMS.length; i++) {
            ItemStack stack = new ItemStack(ITEMS[i]);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("实机载体 " + i));
            CompoundTag foreign = new CompoundTag(); foreign.putString("OtherModPayload", "keep-" + i);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(foreign));
            stack.setDamageValue(stack.getMaxDamage() / 4);
            var enchantment = i == 3 ? Enchantments.LOYALTY : i == 1 ? Enchantments.PROTECTION
                    : i == 2 ? Enchantments.POWER : Enchantments.SHARPNESS;
            stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), 2);
            player.getInventory().setItem(i, stack);
        }
        player.getInventory().setItem(4, new ItemStack(Items.ARROW, 16));
        player.getInventory().setItem(5, new ItemStack(Items.IRON_INGOT, 2));
        credit(player, "minecraft:iron_ingot", 2);
        credit(player, "minecraft:copper_ingot", 4);
        credit(player, "arsenalgraft:graft", 1);
        var target = EntityType.IRON_GOLEM.create(level);
        target.setNoAi(true); target.setPersistenceRequired();
        target.setCustomName(Component.literal("装备验收靶"));
        target.moveTo(0.5, 89, -2, 0, 0);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(5000);
        target.setHealth(5000);
        level.addFreshEntity(target); targetId = target.getUUID();
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges(); ConquestRuntime.sync(player);
        require("fixture", true, "隔离生存靶场提供四件带名称、附魔、外部组件及磨损的实物；材料由仓库与背包共同付款，本轮不证明自然采集");
        return null;
    }

    static String remember(ServerPlayer player, int index, boolean repair, boolean fund) {
        before = menu(player).equipment().copy();
        quote = EquipmentGraft.quote(before, ROUTES[index], repair);
        require("quote_" + index + "_" + repair, quote != null, "正式菜单中的服务端物品有有效报价");
        if (fund) {
            for (var cost : quote.materials()) creditMissing(player, cost.itemId(), cost.count());
            if (quote.chips() > 0) creditMissing(player, BuiltInRegistries.ITEM.getKey(quote.tier().item()), quote.chips());
            ConquestRuntime.sync(player);
        }
        money = money(player);
        if (index == 0 && IDS[0] == null) originalButton = EquipmentGraftMenu.buttonId(quote);
        return null;
    }

    static String paid(ServerPlayer player, int index) {
        var menu = menu(player);
        if (menu.status() != 1) return "WAIT";
        ItemStack actual = menu.equipment();
        var imprint = EquipmentGraft.read(actual);
        require("paid_" + index + "_" + quote.level() + "_" + quote.repair(), imprint != null
                && imprint.level() == quote.level() && imprint.route() == ROUTES[index], "实际物品已逐级改造，路线与报价一致");
        if (IDS[index] == null) IDS[index] = imprint.id();
        require("identity_" + index, IDS[index].equals(imprint.id())
                && actual.get(DataComponents.CUSTOM_NAME).equals(before.get(DataComponents.CUSTOM_NAME))
                && actual.get(DataComponents.ENCHANTMENTS).equals(before.get(DataComponents.ENCHANTMENTS))
                && actual.get(DataComponents.CUSTOM_DATA).copyTag().getString("OtherModPayload").equals("keep-" + index),
                "UUID、名称、附魔和其他模组数据保留");
        double oldWear = before.getDamageValue() / (double) before.getMaxDamage();
        double newWear = actual.getDamageValue() / (double) actual.getMaxDamage();
        require("wear_" + index + "_" + quote.repair(), quote.repair() ? actual.getDamageValue() == 0
                : newWear >= oldWear && newWear - oldWear < 0.005, "升级保留磨损比例，只有付费维修归零");
        var remaining = money(player);
        for (var cost : quote.materials()) require("payment_" + index + "_" + cost.itemId(),
                money.getOrDefault(cost.itemId(), 0L) - remaining.getOrDefault(cost.itemId(), 0L) == cost.count(),
                "仓库与背包合计恰好支付 " + cost.count());
        if (quote.chips() > 0) {
            ResourceLocation chip = BuiltInRegistries.ITEM.getKey(quote.tier().item());
            require("chips_" + index, money.getOrDefault(chip, 0L) - remaining.getOrDefault(chip, 0L) == quote.chips(),
                    "真实芯片扣除 " + quote.chips());
        }
        refused = actual.copy(); refusedMoney = remaining;
        return null;
    }

    static String refused(ServerPlayer player, int status) {
        var menu = menu(player);
        if (menu.status() != status) return "WAIT";
        require("rejected_" + status, ItemStack.matches(refused, menu.equipment()) && refusedMoney.equals(money(player)),
                status == 3 ? "旧报价重复请求被拒绝，装备与全部材料不变" : "材料不足请求被拒绝，装备与全部材料不变");
        return null;
    }

    static String returned(ServerPlayer player, int index) {
        if (player.containerMenu instanceof EquipmentGraftMenu) return "WAIT";
        require("return_" + index, find(player, IDS[index]) != null && count(player, IDS[index]) == 1,
                "关闭工坊返还唯一原实物，无丢失或复制");
        return null;
    }

    static String combatReady(ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (EquipmentGraft.read(chest) == null || !player.getMainHandItem().is(Items.IRON_SWORD)) return "WAIT";
        require("equipped_attributes", player.getArmorValue() == 7
                && player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 1
                && player.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.1
                && player.getAttributeValue(Attributes.ATTACK_DAMAGE) >= 9,
                "真实穿戴带来基因步速／装甲，机械剑保留原攻击并获得升级增幅");
        swordWear = player.getMainHandItem().getDamageValue();
        targetHealth = target(player).getHealth();
        return null;
    }

    static String meleeAndArmor(ServerPlayer player) {
        if (target(player).getHealth() >= targetHealth) return "WAIT";
        require("melee", find(player, IDS[0]).getDamageValue() > swordWear, "正常客户端近战命中且改造武器实际磨损");
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(14000);
        player.setHealth(player.getMaxHealth()); player.invulnerableTime = 0;
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        int beforeDamage = chest.getDamageValue(); float health = player.getHealth();
        player.hurt(player.damageSources().mobAttack(target(player)), 2000);
        int worn = chest.getDamageValue() - beforeDamage;
        require("scaled_armor_wear", player.getHealth() < health && !chest.isEmpty() && worn > 0 && worn < 20,
                "真实 2000 入站伤害扣除生命 " + (health - player.getHealth()) + "；改造胸甲磨损 " + worn + "，未瞬间报废");
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(140);
        player.setHealth(player.getMaxHealth()); player.setDeltaMovement(0, 0, 0);
        player.teleportTo(player.serverLevel(), 0.5, 89, 0.5, 180, 0);
        target(player).teleportTo(0.5, 89, -12); target(player).setDeltaMovement(0, 0, 0);
        bowWear = find(player, IDS[2]).getDamageValue();
        tridentWear = find(player, IDS[3]).getDamageValue();
        return null;
    }

    static String projectile(ServerPlayer player, int index) {
        var shot = EquipmentGraftAutoShot.SHOTS.get(IDS[index]);
        if (shot == null) return "WAIT";
        double expected = shot[0] * (1 + EquipmentGraft.weaponGain(1));
        require("projectile_" + index, Math.abs(shot[1] - expected) < 0.01,
                "真实碰撞读取发射时的载体印记：" + shot[0] + " → " + shot[1] + "，换手不改变其来源");
        ItemStack actual = find(player, IDS[index]);
        if (actual == null) return "WAIT";
        require("projectile_item_" + index, actual.getDamageValue() > (index == 2 ? bowWear : tridentWear)
                && count(player, IDS[index]) == 1, "发射实际磨损；弓保留或忠诚三叉戟返回唯一实物");
        return null;
    }

    static String rememberSave(ServerPlayer player) {
        saved = new HashMap<>();
        for (UUID id : IDS) {
            var stack = find(player, id);
            require("save_item_" + id, stack != null, "保存前原实例存在");
            saved.put(id, stack.copy());
        }
        savedMoney = money(player);
        return null;
    }

    static String reopened(ServerPlayer player) {
        for (UUID id : IDS) require("reload_" + id, count(player, id) == 1 && ItemStack.matches(saved.get(id), find(player, id)),
                "重开后数量=" + count(player, id) + "；身份／附魔／外部组件／战斗磨损完全相同，包括退出时留在菜单中的剑");
        require("reload_materials", savedMoney.equals(money(player)), "重开不重复付款或返款");
        return null;
    }

    static Map<ResourceLocation, Long> money(ServerPlayer player) {
        Map<ResourceLocation, Long> result = new LinkedHashMap<>();
        ConquestSavedData.get(player.server).account(player.getUUID()).balances().forEach((id, value) -> {
            if (value.whole() > 0) result.put(id, value.whole());
        });
        for (ItemStack stack : player.getInventory().items) if (MaterialPayment.fungible(stack))
            result.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), (long) stack.getCount(), Long::sum);
        return result;
    }

    static void creditMissing(ServerPlayer player, ResourceLocation item, long needed) {
        long missing = needed - money(player).getOrDefault(item, 0L);
        if (missing > 0) credit(player, item.toString(), missing);
    }

    static void credit(ServerPlayer player, String item, long count) {
        var data = ConquestSavedData.get(player.server);
        data.account(player.getUUID()).credit(ResourceLocation.parse(item), count); data.setDirty();
    }

    static ItemStack find(ServerPlayer player, UUID id) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            var imprint = EquipmentGraft.read(stack);
            if (imprint != null && imprint.id().equals(id)) return stack;
        }
        return null;
    }

    private static int count(ServerPlayer player, UUID id) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var imprint = EquipmentGraft.read(player.getInventory().getItem(i));
            if (imprint != null && imprint.id().equals(id)) count++;
        }
        return count;
    }

    private static EquipmentGraftMenu menu(ServerPlayer player) {
        if (!(player.containerMenu instanceof EquipmentGraftMenu menu)) throw new IllegalStateException("服务端装备菜单未打开");
        return menu;
    }

    static IronGolem target(ServerPlayer player) { return (IronGolem) player.serverLevel().getEntity(targetId); }

    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(EquipmentGraftAutoShot.PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }
}
