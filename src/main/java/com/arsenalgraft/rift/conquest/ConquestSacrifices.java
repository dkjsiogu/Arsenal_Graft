package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.LocalText;
import net.minecraft.network.chat.Component;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.network.ModificationDataSync;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 同意与出资绑定一份明确提案；待确认状态不扣钱，提交时统一核对。 */
public final class ConquestSacrifices {
    public static final int HOLD_TICKS = 60;
    private static final Map<UUID, Proposal> PROPOSALS = new LinkedHashMap<>();
    private ConquestSacrifices() {}

    public static UUID propose(ServerPlayer player, String partId, UUID instance) {
        WorldPart part = WorldPart.ALL.get(partId);
        var data = ConquestSavedData.get(player.server);
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification mod = own.getOwnedModification(instance);
        if (part == null || !part.dimension().equals(player.level().dimension().location()) || mod == null
                || !eligible(data, part, player.getUUID(), mod)) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_requirements"));
            return null;
        }
        if (part.id().equals("end_stone") && (!mod.isActive() || own.getModification(instance) == null)) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_warframe"));
            return null;
        }
        PROPOSALS.values().removeIf(proposal -> proposal.beneficiary.equals(player.getUUID()));
        Proposal proposal = new Proposal(UUID.randomUUID(), part, player.getUUID(), instance,
                data.dimension(part.dimension()).ownershipVersion());
        PROPOSALS.put(proposal.id, proposal);
        syncAll(player.server);
        return proposal.id;
    }

    private static boolean eligible(ConquestSavedData data, WorldPart part, UUID owner, InstalledModification mod) {
        var dimension = data.dimension(part.dimension());
        long count = data.dimensions().stream().flatMap(value -> value.lossRecords().values().stream())
                .filter(record -> record.hasUUID("Beneficiary") && record.getUUID("Beneficiary").equals(owner)).count();
        return dimension.stage() == 6 && !dimension.units().isEmpty() && !part.unavailable(dimension.losses())
                && mod.getTemplateId().equals(part.template()) && mod.getLevel() >= part.minimumLevel()
                && mod.worldPart().isEmpty() && count < 3;
    }

    public static void approve(ServerPlayer player, UUID proposalId, boolean approved) {
        Proposal proposal = valid(player, proposalId);
        if (proposal == null || !owners(ConquestSavedData.get(player.server), proposal).contains(player.getUUID())) return;
        if (approved) proposal.approved.add(player.getUUID());
        else proposal.approved.remove(player.getUUID());
        proposal.armedAt = -1;
        syncAll(player.server);
    }

    /** 出资金额来自玩家明确选中的一行，取消出资设为零；确认前不会冻结账户。 */
    public static void pledge(ServerPlayer player, UUID proposalId, ResourceLocation item, long amount) {
        Proposal proposal = valid(player, proposalId);
        if (proposal == null || player.getUUID().equals(proposal.beneficiary) || amount < 0
                || !proposal.part.costs().containsKey(item)) return;
        long others = proposal.pledges.entrySet().stream().filter(entry -> !entry.getKey().equals(player.getUUID()))
                .mapToLong(entry -> entry.getValue().getOrDefault(item, 0L)).sum();
        if (amount > proposal.part.costs().get(item) - others) return;
        proposal.pledges.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashMap<>()).put(item, amount);
        proposal.armedAt = -1;
        syncAll(player.server);
    }

    public static void arm(ServerPlayer player, UUID proposalId, boolean begin) {
        Proposal proposal = valid(player, proposalId);
        if (proposal == null || !proposal.beneficiary.equals(player.getUUID())) return;
        proposal.armedAt = begin ? ConquestSavedData.get(player.server).clock() : -1;
        if (begin) proposal.approved.add(player.getUUID());
    }

    public static boolean commit(ServerPlayer player, UUID proposalId) {
        Proposal proposal = valid(player, proposalId);
        if (proposal == null || !proposal.beneficiary.equals(player.getUUID())) return false;
        var data = ConquestSavedData.get(player.server);
        if (proposal.armedAt < 0 || data.clock() - proposal.armedAt < HOLD_TICKS) return false;
        proposal.armedAt = -1;
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification mod = own.getOwnedModification(proposal.instance);
        if (mod == null || !eligible(data, proposal.part, player.getUUID(), mod)
                || !proposal.approved.containsAll(owners(data, proposal))) return reject(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_unapproved"));
        if (proposal.part.id().equals("end_stone") && (!mod.isActive() || own.getModification(mod.getSlotId()) == null))
            return reject(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_keep_warframe"));
        data.settleAll();
        Map<UUID, Map<ResourceLocation, Long>> costs = new LinkedHashMap<>();
        Map<ResourceLocation, Long> remainder = new LinkedHashMap<>(proposal.part.costs());
        proposal.pledges.forEach((owner, pledge) -> {
            costs.put(owner, Map.copyOf(pledge));
            pledge.forEach((item, amount) -> remainder.compute(item, (key, total) -> total - amount));
        });
        costs.put(player.getUUID(), remainder);
        Map<UUID, ResourceAccount> paid = new LinkedHashMap<>();
        for (var entry : costs.entrySet()) {
            ResourceAccount account = data.account(entry.getKey()).copy();
            if (!account.pay(entry.getValue())) return reject(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_unpaid"));
            paid.put(entry.getKey(), account);
        }
        CompoundTag record = proposal.part.frozenTargets();
        record.putUUID("Order", proposal.id);
        record.putUUID("Beneficiary", player.getUUID());
        record.putUUID("InstanceId", mod.getSlotId());
        record.putBoolean("WasInstalled", own.getModification(mod.getSlotId()) != null);
        record.putLong("Clock", data.clock());
        record.putLong("OwnershipVersion", proposal.version);
        CompoundTag instance = mod.serializeNBT(player.registryAccess());
        instance.putString("WorldPart", proposal.part.id());
        record.put("InstanceData", instance);
        if (!data.recordLoss(proposal.part.dimension(), proposal.part.id(), record)) return false;
        paid.forEach(data::replaceAccount);
        // 账本同时保存费用和可重放的实例绑定。重启时先恢复绑定，再开放缺失世界。
        player.server.overworld().getDataStorage().save();
        mod.bindWorldPart(proposal.part.id());
        WorldPartBenefits.refresh(player);
        ModificationDataSync.sync(player, "永久献祭");
        PROPOSALS.remove(proposal.id);
        WorldLossRuntime.refresh(player.server);
        syncAll(player.server);
        ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.sacrificed", proposal.part.name()));
        return true;
    }

    private static boolean reject(ServerPlayer player, Component reason) { ConquestRuntime.tell(player, reason); return false; }

    private static Proposal valid(ServerPlayer player, UUID id) {
        Proposal proposal = PROPOSALS.get(id);
        if (proposal == null) return null;
        var dimension = ConquestSavedData.get(player.server).dimension(proposal.part.dimension());
        if (dimension.ownershipVersion() != proposal.version || proposal.part.unavailable(dimension.losses())) {
            PROPOSALS.remove(id);
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.sacrifice_stale"));
            return null;
        }
        return proposal;
    }

    private static Set<UUID> owners(ConquestSavedData data, Proposal proposal) {
        return Set.copyOf(data.dimension(proposal.part.dimension()).units().values());
    }

    /** 仅修复账本先落盘而玩家文件未落盘的绑定；已转入宿主的实例不复制回玩家。 */
    public static void reconcile(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (var dimension : data.dimensions()) for (var entry : dimension.lossRecords().entrySet()) {
            CompoundTag record = entry.getValue();
            if (!record.hasUUID("Beneficiary") || !record.getUUID("Beneficiary").equals(player.getUUID())
                    || record.hasUUID("HolderHost")) continue;
            InstalledModification mod = own.getOwnedModification(record.getUUID("InstanceId"));
            if (mod == null) {
                mod = InstalledModification.deserializeNBT(player.registryAccess(), record.getCompound("InstanceData"));
                if (mod != null && (!record.getBoolean("WasInstalled") || own.installExisting(mod) == null)) own.storeManufactured(mod);
            } else if (mod.worldPart().isEmpty()) mod.bindWorldPart(entry.getKey());
        }
        WorldPartBenefits.refresh(player);
    }

    public static void moveInstance(MinecraftServer server, InstalledModification mod, UUID host) {
        if (mod.worldPart().isEmpty()) return;
        var data = ConquestSavedData.get(server);
        data.dimensions().forEach(dimension -> dimension.lossRecords().values().forEach(record -> {
            if (record.hasUUID("InstanceId") && record.getUUID("InstanceId").equals(mod.getSlotId())) {
                if (host == null) record.remove("HolderHost");
                else record.putUUID("HolderHost", host);
                record.put("InstanceData", mod.serializeNBT(server.registryAccess()));
                data.setDirty();
            }
        }));
    }

    public static ListTag snapshot(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        ListTag rows = new ListTag();
        PROPOSALS.values().forEach(proposal -> {
            if (!proposal.beneficiary.equals(player.getUUID()) && !owners(data, proposal).contains(player.getUUID())
                    && !proposal.pledges.containsKey(player.getUUID())) return;
            CompoundTag row = new CompoundTag();
            row.putUUID("Id", proposal.id);
            row.putUUID("Beneficiary", proposal.beneficiary);
            row.putUUID("Instance", proposal.instance);
            row.putString("Part", proposal.part.id());
            row.putLong("Version", proposal.version);
            row.putBoolean("Valid", data.dimension(proposal.part.dimension()).ownershipVersion() == proposal.version);
            ListTag owners = new ListTag();
            owners(data, proposal).forEach(owner -> {
                CompoundTag person = new CompoundTag();
                person.putUUID("Owner", owner);
                var online = player.server.getPlayerList().getPlayer(owner);
                person.putString("Name", online == null
                        ? LocalText.encode("message.arsenalgraft.conquest.offline_owner", owner.toString().substring(0, 8)) : online.getName().getString());
                person.putBoolean("Approved", proposal.approved.contains(owner));
                owners.add(person);
            });
            row.put("Owners", owners);
            CompoundTag pledges = new CompoundTag();
            proposal.pledges.forEach((owner, values) -> {
                CompoundTag amounts = new CompoundTag();
                values.forEach((item, amount) -> amounts.putLong(item.toString(), amount));
                pledges.put(owner.toString(), amounts);
            });
            row.put("Pledges", pledges);
            rows.add(row);
        });
        return rows;
    }

    private static void syncAll(MinecraftServer server) { server.getPlayerList().getPlayers().forEach(ConquestRuntime::sync); }
    public static void stop() { PROPOSALS.clear(); }

    private static final class Proposal {
        final UUID id, beneficiary, instance;
        final WorldPart part;
        final long version;
        final Set<UUID> approved = new LinkedHashSet<>();
        final Map<UUID, Map<ResourceLocation, Long>> pledges = new HashMap<>();
        long armedAt = -1;
        Proposal(UUID id, WorldPart part, UUID beneficiary, UUID instance, long version) {
            this.id = id; this.part = part; this.beneficiary = beneficiary; this.instance = instance; this.version = version;
        }
    }
}
