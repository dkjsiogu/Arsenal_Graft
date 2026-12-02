package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.Map;

/** 三路起步防御走正式安装包和真实伤害，再检查耗能与适应期满。 */
final class EarlyDefenseScenario {
    static final String[] TEMPLATES = {"ironhide_plating", "arcane_mantle", "adaptive_epidermis"};
    private static final float INBOUND = 40;
    private static Map<ResourceLocation, Long> before;
    private static long expires;

    private EarlyDefenseScenario() {}

    static String prepare(ServerPlayer player, int route) {
        player.teleportTo(player.serverLevel(), 0.5, 89, 0.5, 180, 0);
        player.serverLevel().setBlockAndUpdate(player.blockPosition().offset(3, 0, 0),
                com.arsenalgraft.block.ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get().defaultBlockState());
        player.setDeltaMovement(0, 0, 0);
        for (var installed : java.util.List.copyOf(ModificationRegistry.getPlayerModifications(player)))
            ModificationRegistry.removeModification(player, installed.getId());
        var template = ModificationRegistry.getTemplate(id(route));
        for (var cost : template.getRequirements()) EquipmentGraftScenario.creditMissing(player, cost.itemId(), cost.count());
        var chip = BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 1).item());
        EquipmentGraftScenario.creditMissing(player, chip, template.getChipCost());
        before = EquipmentGraftScenario.money(player);
        ConquestRuntime.sync(player);
        return null;
    }

    static String installedAndHit(ServerPlayer player, int route) {
        if (!ModificationRegistry.hasModification(player, id(route))) return "WAIT";
        var template = ModificationRegistry.getTemplate(id(route));
        var after = EquipmentGraftScenario.money(player);
        for (var cost : template.getRequirements()) require("defense_payment_" + route + "_" + cost.itemId(),
                before.getOrDefault(cost.itemId(), 0L) - after.getOrDefault(cost.itemId(), 0L) == cost.count(),
                "起步防御通过正式安装扣除全部材料");
        require("defense_health_" + route, player.getMaxHealth() > 40, "身体真实生命承载提升到 " + player.getMaxHealth());
        if (route == 0) {
            float lost = hit(player, INBOUND);
            require("mechanical_defense", player.getArmorValue() >= 6 && lost > 0 && lost < INBOUND * 0.9F,
                    "铁皮护甲及承伤规则共同生效，" + INBOUND + " 入站实际损失 " + lost);
        } else if (route == 1) {
            var capacity = player.getAttribute(ArcaneEnergy.MAX_ENERGY);
            var capacityId = ResourceLocation.parse("arsenalgraft:validation_equipment_capacity");
            capacity.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(capacityId, 20,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
            ArcaneEnergy.setCurrent(player, ArcaneEnergy.max(player));
            capacity.removeModifier(capacityId);
            double reduced = ArcaneEnergy.max(player);
            require("magic_capacity_decrease", ArcaneEnergy.consume(player, reduced + 100) == reduced
                    && ArcaneEnergy.current(player) == 0, "容量缩小后不能消费已超出当前上限的旧余额");
            ArcaneEnergy.setCurrent(player, reduced);
            capacity.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(capacityId, -1,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            ArcaneEnergy.tick(player);
            capacity.removeModifier(capacityId);
            require("magic_zero_capacity", ArcaneEnergy.current(player) == 0,
                    "容量归零 tick 清除内部余额，恢复容量不凭空返还魔能");
            ArcaneEnergy.setCurrent(player, 0);
            float empty = hit(player, INBOUND);
            ArcaneEnergy.setCurrent(player, 100);
            float protectedLoss = hit(player, INBOUND);
            double spent = 100 - ArcaneEnergy.current(player);
            require("magic_atomic_shield", spent > 0 && protectedLoss > 0
                    && Math.abs(protectedLoss / empty - 0.65) < 0.025,
                    "空池损失 " + empty + "，有能量损失 " + protectedLoss + "，实际消耗本模组魔能 " + spent);
            ArcaneEnergy.setCurrent(player, 0.5);
            float partial = hit(player, INBOUND);
            require("magic_partial_shield", ArcaneEnergy.current(player) == 0 && partial > protectedLoss && partial < empty,
                    "只剩 0.5 魔能时按实扣量抵伤，池耗尽，损失 " + partial);
            ArcaneEnergy.setCurrent(player, 100);
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().genericKill(), 1);
            require("magic_destruction_excluded", ArcaneEnergy.current(player) == 100,
                    "绕过无敌的毁灭伤害不消耗护体法衣魔能");
        } else {
            require("genetic_base_armor", player.getArmorValue() == 4, "超适应表皮未受击时只有自身 4 点护甲");
            float first = hit(player, INBOUND);
            require("genetic_adaptation", player.getArmorValue() == 12, "真实受击后适应窗口增加 8 护甲");
            float second = hit(player, INBOUND);
            require("genetic_repeat", second < first && player.getArmorValue() == 12,
                    "窗口内再次受击损失从 " + first + " 降至 " + second + "，护甲不重复堆叠");
            expires = player.serverLevel().getGameTime() + 85;
        }
        return null;
    }

    static String expired(ServerPlayer player, int route) {
        if (route != 2) return null;
        if (player.serverLevel().getGameTime() < expires) return "WAIT";
        require("genetic_expired", player.getArmorValue() == 4, "80 tick 适应期满，实际护甲恢复到 4");
        return null;
    }

    private static float hit(ServerPlayer player, float damage) {
        player.setHealth(player.getMaxHealth()); player.invulnerableTime = 0;
        player.setDeltaMovement(0, 0, 0);
        float health = player.getHealth();
        player.hurt(player.damageSources().mobAttack(EquipmentGraftScenario.target(player)), damage);
        return health - player.getHealth();
    }

    static ResourceLocation id(int route) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", TEMPLATES[route]); }
    private static void require(String name, boolean passed, String detail) { EquipmentGraftScenario.require(name, passed, detail); }
}
