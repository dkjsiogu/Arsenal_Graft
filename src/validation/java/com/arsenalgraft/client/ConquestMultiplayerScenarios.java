package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.mixin.ServerPlayerAccessor;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.net.InetAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 实际 C2S 操作与服务端观测分开，夹具仅设置材料、场地及额外身份资格。 */
final class ConquestMultiplayerScenarios {
    static final int RESTART = 31, COMPLETE = 35;
    static volatile int attackId = -1;
    private static final String B = "ConquestGuestB", C = "ConquestGuestC", D = "ConquestGuestD";
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation DIAMOND = ResourceLocation.withDefaultNamespace("diamond");
    private static final WorldPart PART = WorldPart.ALL.get("bovine_life");
    private static int previous = -1, effectTicks;
    private static long began, quoteClock;
    private static double vitality, remainingVitality;
    private static UUID beneficiary, proposal, instance;
    private static ConquestBattle battle;
    private static Map<ResourceLocation, Long> beforePayment;

    private ConquestMultiplayerScenarios() {}

    static String step(ServerPlayer host, int step) {
        try {
            boolean first = previous != step;
            if (first) {
                previous = step; began = ConquestSavedData.get(host.server).clock();
                ArsenalGraft.LOGGER.info("[{}] step {}", ConquestMultiplayerAutoShot.PREFIX, step);
            }
            if (ConquestSavedData.get(host.server).clock() - began > (step == 5 ? 9000 : 2400)) {
                return "多人步骤超时 " + step;
            }
            return advance(host, step, first);
        } catch (Throwable error) { return "多人步骤 " + step + "：" + error; }
    }

    private static String advance(ServerPlayer host, int step, boolean first) throws Exception {
        var data = ConquestSavedData.get(host.server);
        var dimension = data.dimension(OVERWORLD);
        ServerPlayer guest = player(host, B);
        UUID b = ConquestMultiplayerAutoShot.offline(B);
        switch (step) {
            case 0 -> {
                require("standalone", net.neoforged.fml.ModList.get().getMods().size() == 3, "只加载本体、Minecraft 和 NeoForge");
                listen(host); beneficiary = host.getUUID();
                host.server.setDifficulty(Difficulty.NORMAL, true);
                host.setGameMode(GameType.SPECTATOR);
                BlockPos seed = new BlockPos(8, 160, 8);
                host.teleportTo(host.serverLevel(), 8.5, 163, 8.5, 0, 0);
                host.serverLevel().setBlockAndUpdate(seed, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
                ConquestRuntime.selectSeed(host, seed); ConquestRuntime.preview(host, RiftRitualRoute.MECHANICAL);
                ConquestConstructionFixture.build(host);
            }
            case 1 -> {
                var core = ConquestRuntime.core(host);
                if (core.status() == CoreRecord.Status.BLOCKED) return core.problem();
                if (!core.ready()) return "WAIT";
                ConquestLoadouts.equip(host, "mechanical", 1); host.setGameMode(GameType.SURVIVAL);
                host.teleportTo(host.serverLevel(), 8.5, 161.1, 8.5, 0, 0);
                command(step, B, "idle", true);
            }
            case 2 -> {
                if (guest == null || !ConquestMultiplayerAutoShot.acknowledged(1)) return "WAIT";
                require("tcp_guest", !guest.connection.getConnection().isMemoryConnection(), "第二个真实客户端通过回环 TCP 加入");
                ConquestLoadouts.equip(guest, "mechanical", 1); guest.setGameMode(GameType.SURVIVAL);
                guest.teleportTo(host.serverLevel(), 9.5, 161.1, 8.5, 0, 0);
                command(step, B, "idle", true, packet("JOIN", beneficiary, "", 0, 0));
            }
            case 3 -> {
                if (!ConquestMultiplayerAutoShot.acknowledged(2)) return "WAIT";
                hostPacket(packet("CHALLENGE", beneficiary, "", 0, 1));
            }
            case 4 -> {
                battle = ConquestRuntime.battle(beneficiary);
                if (battle == null) return "WAIT";
                require("two_fronts", battle.party().size() == 2 && battle.fronts().length == 2, "两个玩家实际组队、双前线启动");
                command(step, B, "fight", true);
            }
            case 5 -> {
                if (!battle.done()) return "WAIT";
                require("cooperative_victory", battle.won() && dimension.heldUnits(beneficiary) == 1 && dimension.heldUnits(b) == 1,
                        battle.result() + "，耗时 " + battle.elapsed() + " tick，核心 " + battle.integrity());
                Minecraft.getInstance().execute(() -> AutoShotSupport.grab(Minecraft.getInstance(), ConquestMultiplayerAutoShot.PREFIX, "two_front_victory"));
            }
            case 6 -> {
                if (Boolean.getBoolean("arsenalgraft.conquestMultiplayerPvPOnly")) {
                    data.victory(OVERWORLD, 1, List.of(beneficiary, b));
                    require("pvp_only_fixture", true, "故障定位跳过已通过的双人战斗，资格为显式夹具；本轮不证明合作通关");
                }
                preparePvP(host, guest);
                data.account(b).credit(DIAMOND, 1000);
                JsonObject transfer = packet("GIVE_RESOURCE", beneficiary, DIAMOND.toString(), 100, 0);
                command(step, B, "idle", true, transfer, transfer.deepCopy());
                vitality = total(guest);
            }
            case 7 -> {
                if (!ConquestMultiplayerAutoShot.acknowledged(6)) return "WAIT";
                require("gift_replay", data.account(b).count(DIAMOND) == 900 && data.account(beneficiary).count(DIAMOND) == 100,
                        "真实赠送包重放只付款一次");
            }
            case 8 -> {
                if (first) vitality = total(guest);
                if (total(guest) >= vitality) { attackId = guest.getId(); return "WAIT"; }
                attackId = -1;
                guest.getItemBySlot(EquipmentSlot.CHEST).setDamageValue(Items.IRON_CHESTPLATE.getDefaultInstance().getMaxDamage() - 1);
                effectTicks = guest.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration();
                command(step, B, "idle", false);
            }
            case 9 -> {
                ServerPlayer body = body(host);
                if (guest != null || body == null) return "WAIT";
                vitality = total(body);
                require("disconnect_body", body.getHealth() > 0, "断线后出现可受击身体");
            }
            case 10 -> {
                ServerPlayer body = body(host);
                if (body == null) return "断线身体在攻击前消失";
                if (total(body) >= vitality) { attackId = body.getId(); return "WAIT"; }
                attackId = -1; remainingVitality = total(body);
                require("body_gear_effects", body.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                        && body.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() < effectTicks,
                        "真实挥剑损坏胸甲，断线期间药水继续计时，剩余生命／吸收 " + remainingVitality);
                command(step, B, "idle", true);
            }
            case 11 -> {
                if (guest == null || !guest.isAlive()) return "WAIT";
                require("reconnect_reconciliation", body(host) == null && guest.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                        && total(guest) <= remainingVitality + 2 && guest.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && guest.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() < effectTicks,
                        "重连继承受伤、空装备槽与剩余药水，没有第二具身体");
            }
            case 12 -> {
                if (first) { preparePvP(host, guest); vitality = total(guest); }
                if (total(guest) >= vitality) { attackId = guest.getId(); return "WAIT"; }
                attackId = -1; command(step, B, "idle", false);
            }
            case 13 -> {
                if (guest != null) return "WAIT";
                if (dimension.heldUnits(b) > 0) {
                    ServerPlayer body = body(host);
                    if (body != null) attackId = body.getId();
                    return "WAIT";
                }
                attackId = -1;
                require("pvp_transfer", dimension.heldUnits(beneficiary) == 2 && data.account(b).count(DIAMOND) == 900,
                        "真实攻击杀死断线身体，只转移未来产能，保留既有库存");
                command(step, B, "idle", true);
            }
            case 14 -> {
                if (guest == null || !guest.isAlive()) return "WAIT";
                require("dead_reconnect", dimension.heldUnits(b) == 0 && body(host) == null, "死亡重连不能恢复已失去的产权");
                command(step, C, "idle", true);
            }
            case 15 -> {
                ServerPlayer third = player(host, C);
                if (third == null) return "WAIT";
                data.victory(OVERWORLD, 1, List.of(third.getUUID()));
                require("third_identity", dimension.units().size() == 3 && data.account(third.getUUID()).count(ResourceLocation.withDefaultNamespace("iron_ingot")) == 0,
                        "第三真实网络身份授予资格夹具；不重复首胜奖励");
                command(step, D, "idle", true);
            }
            case 16 -> {
                ServerPlayer fourth = player(host, D);
                if (fourth == null) return "WAIT";
                data.victory(OVERWORLD, 1, List.of(fourth.getUUID()));
                require("four_identities", dimension.units().size() == 4 && dimension.heldUnits(beneficiary) == 2,
                        "四个真实登录身份共四份唯一资格，两客户端轮换，不代表四人同时在线");
                command(step, D, "idle", true, packet("GIVE_UNIT", beneficiary, fourth.getUUID().toString(), dimension.ownershipVersion(), 0));
            }
            case 17 -> {
                if (dimension.heldUnits(ConquestMultiplayerAutoShot.offline(D)) != 0) return "WAIT";
                command(step, C, "idle", true);
            }
            case 18 -> {
                ServerPlayer third = player(host, C);
                if (third == null) return "WAIT";
                command(step, C, "idle", true, packet("GIVE_UNIT", beneficiary, third.getUUID().toString(), dimension.ownershipVersion(), 0));
            }
            case 19 -> {
                if (!dimension.soleOwner(beneficiary)) return "WAIT";
                require("ownership_gifts", dimension.heldUnits(beneficiary) == 4, "赠送与 PvP 共用原资格单位，数量守恒");
                command(step, B, "idle", true);
            }
            case 20 -> {
                if (guest == null) return "WAIT";
                hostPacket(packet("GIVE_UNIT", b, b.toString(), dimension.ownershipVersion(), 0));
            }
            case 21 -> {
                if (dimension.heldUnits(b) != 1) return "WAIT";
                for (int stage = 2; stage <= 6; stage++) data.victory(OVERWORLD, stage, List.of(beneficiary, b));
                InstalledModification mod = manufacture(host, PART.template()); instance = mod.getSlotId();
                PART.costs().forEach((item, count) -> { data.account(beneficiary).credit(item, count / 2); data.account(b).credit(item, count / 2); });
                hostPacket(packet("SACRIFICE_PROPOSE", instance, PART.id(), 0, 0));
            }
            case 22 -> {
                var proposals = ConquestSacrifices.snapshot(host);
                if (proposals.isEmpty()) return "WAIT";
                proposal = proposals.getCompound(0).getUUID("Id");
                hostPacket(packet("SACRIFICE_ARM", proposal, "", 0, 1));
            }
            case 23 -> {
                if (data.clock() - began < 70) return "WAIT";
                hostPacket(packet("SACRIFICE_COMMIT", proposal, "", 0, 0));
            }
            case 24 -> {
                require("consent_required", !dimension.losses().contains(PART.id())
                        && host.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(instance).worldPart().isEmpty(),
                        "等待三秒仍不能绕过另一位产权人的同意");
                JsonArray packets = new JsonArray();
                PART.costs().forEach((item, count) -> packets.add(packet("SACRIFICE_PLEDGE", proposal, item.toString(), count / 2, 0)));
                packets.add(packet("SACRIFICE_APPROVE", proposal, "", 0, 1));
                ConquestMultiplayerAutoShot.command(step, B, "idle", true, packets);
            }
            case 25 -> {
                if (!ConquestMultiplayerAutoShot.acknowledged(24)) return "WAIT";
                data.settleAll(); quoteClock = data.clock(); beforePayment = new LinkedHashMap<>();
                PART.costs().forEach((item, count) -> beforePayment.put(item, data.account(beneficiary).count(item) + data.account(b).count(item)));
                hostPacket(packet("SACRIFICE_ARM", proposal, "", 0, 1));
            }
            case 26 -> {
                if (data.clock() - began < 70) return "WAIT";
                hostPacket(packet("SACRIFICE_COMMIT", proposal, "", 0, 0));
            }
            case 27 -> {
                if (!dimension.losses().contains(PART.id())) return "WAIT";
                data.settleAll(); long committed = dimension.lossRecords().get(PART.id()).getLong("Clock");
                for (var entry : PART.costs().entrySet()) {
                    double beforeRate = rate(entry.getKey(), java.util.Set.of());
                    double afterRate = rate(entry.getKey(), dimension.losses());
                    double expected = beforePayment.get(entry.getKey()) - entry.getValue()
                            + beforeRate * (committed - quoteClock) / 1200.0 + afterRate * (data.clock() - committed) / 1200.0;
                    long actual = data.account(beneficiary).count(entry.getKey()) + data.account(b).count(entry.getKey());
                    require("shared_payment", Math.abs(actual - expected) < 3,
                            entry.getKey() + " 双方总扣款 " + entry.getValue() + "，已扣除期间实际产出，差 " + (actual - expected));
                }
                require("shared_binding", host.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(instance).worldPart().equals(PART.id()),
                        "合作付款绑定同一已制造实例");
            }
            case 28 -> {
                preparePvP(host, guest); vitality = total(guest);
            }
            case 29 -> {
                if (total(guest) >= vitality) { attackId = guest.getId(); return "WAIT"; }
                attackId = -1; command(step, B, "idle", false);
            }
            case 30 -> {
                ServerPlayer body = body(host);
                if (guest != null || body == null) return "WAIT";
                remainingVitality = total(body); effectTicks = body.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration();
                require("body_before_stop", remainingVitality > 0, "保留一次未死亡的断线身体，准备真实停服重开");
            }
            case 32 -> {
                if (first) listen(host);
                ServerPlayer body = body(host);
                if (body == null) return "WAIT";
                require("body_after_restart", Math.abs(total(body) - remainingVitality) < 2
                                && body.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() <= effectTicks,
                        "停服不会凭空治疗或重复生成身体");
                command(step, B, "idle", true);
            }
            case 33 -> {
                if (guest == null || !guest.isAlive()) return "WAIT";
                require("restart_reconciliation", body(host) == null && total(guest) <= remainingVitality + 2
                                && dimension.heldUnits(b) == 1 && dimension.units().size() == 4,
                        "重连后身体移除，四份产权与先前献祭持久化");
            }
            case 34 -> {
                require("sacrifice_restart", dimension.losses().contains(PART.id())
                        && host.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getOwnedModification(instance).worldPart().equals(PART.id()),
                        "合作献祭与原实例在真实重开后仍一致");
            }
            default -> { return "未定义的多人场景 " + step; }
        }
        return null;
    }

    private static void listen(ServerPlayer player) throws Exception {
        player.server.setUsesAuthentication(false); player.server.setPvpAllowed(true);
        player.server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), ConquestMultiplayerAutoShot.PORT);
    }

    private static ServerPlayer player(ServerPlayer host, String name) { return host.server.getPlayerList().getPlayerByName(name); }

    private static ServerPlayer body(ServerPlayer host) {
        ServerPlayer found = null;
        for (var entity : host.serverLevel().getAllEntities()) if (entity instanceof ServerPlayer body && body.getTags().contains(ConquestPvP.BODY_TAG)) {
            if (found != null) throw new IllegalStateException("断线身体重复");
            found = body;
        }
        return found;
    }

    private static double total(ServerPlayer player) { return player.getHealth() + player.getAbsorptionAmount(); }

    private static void preparePvP(ServerPlayer host, ServerPlayer guest) {
        for (ServerPlayer player : List.of(host, guest)) {
            if (instance == null || player != host) player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
            com.arsenalgraft.rule.RuleAttributeState.cleanup(player);
            com.arsenalgraft.body.PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
            player.removeAllEffects(); player.setGameMode(GameType.SURVIVAL);
            player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(140);
            player.setHealth(player.getMaxHealth()); player.setAbsorptionAmount(player == guest ? 10 : 0);
            player.getFoodData().setFoodLevel(18); player.getFoodData().setSaturation(0);
            for (EquipmentSlot slot : EquipmentSlot.values()) player.setItemSlot(slot, ItemStack.EMPTY);
            ((ServerPlayerAccessor) player).arsenalgraft$setSpawnInvulnerableTime(0);
            player.teleportTo(host.serverLevel(), player == host ? 8.5 : 10.5, 161.1, 8.5, -90, 0);
            com.arsenalgraft.network.ModificationDataSync.sync(player, "PvP 夹具已退出阶段构筑");
        }
        host.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guest.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        guest.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1200, 0));
    }

    private static InstalledModification manufacture(ServerPlayer player, ResourceLocation id) {
        var data = ConquestSavedData.get(player.server); var template = ModificationRegistry.getTemplate(id);
        template.getRequirements().forEach(cost -> data.account(player.getUUID()).credit(cost.itemId(), cost.count()));
        var tier = GraftTier.requiredFor(template, 1);
        data.account(player.getUUID()).credit(BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
        return MaterialPayment.prepare(player, template.getRequirements(), tier, template.getChipCost())
                .execute(() -> ModificationRegistry.grantModification(player, id));
    }

    private static double rate(ResourceLocation item, java.util.Set<String> losses) {
        return ConquestCatalog.sources(OVERWORLD).stream().filter(source -> source.resource().equals(item))
                .mapToDouble(source -> source.rateEighths(6, losses) * source.numerator() / (8.0 * source.denominator())).sum();
    }

    private static JsonObject packet(String action, UUID target, String key, long amount, int value) {
        JsonObject packet = new JsonObject(); packet.addProperty("action", action); packet.addProperty("target", target.toString());
        packet.addProperty("key", key); packet.addProperty("amount", amount); packet.addProperty("value", value);
        packet.addProperty("order", UUID.randomUUID().toString()); return packet;
    }

    private static void command(int step, String name, String action, boolean connect, JsonObject... packets) throws Exception {
        JsonArray list = new JsonArray(); for (var packet : packets) list.add(packet);
        ConquestMultiplayerAutoShot.command(step, name, action, connect, list);
    }

    private static void hostPacket(JsonObject packet) { Minecraft.getInstance().execute(() -> ConquestMultiplayerAutoShot.send(packet)); }

    private static void require(String name, boolean condition, String detail) {
        AutoShotSupport.check(ConquestMultiplayerAutoShot.PREFIX, name, condition, detail);
        if (!condition) throw new IllegalStateException(name + ": " + detail);
    }
}
