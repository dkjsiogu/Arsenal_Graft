package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.ModificationDataSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.List;

/** 宿主报废只返还同一已付费实例；主人离线时留在存档收件箱。 */
public final class ConquestHostRecovery {
    private ConquestHostRecovery() {}

    public static void died(BodyHostEntity host) {
        if (!(host.level() instanceof ServerLevel level)) return;
        var instances = host.modificationInventory().getAllModifications().stream()
                .filter(mod -> mod.manufacturedBy() != null || host.controller() != null).toList();
        if (instances.isEmpty()) return;
        var data = ConquestSavedData.get(level.getServer());
        if (!data.retiredHosts.add(host.getUUID())) return;
        for (InstalledModification mod : instances) {
            var owner = mod.manufacturedBy() == null ? host.controller() : mod.manufacturedBy();
            var returned = mod.serializeNBT(level.registryAccess());
            returned.putUUID("ReturnReceipt", java.util.UUID.randomUUID());
            data.returnedInstances.computeIfAbsent(owner, ignored -> new LinkedHashMap<>()).put(mod.getSlotId(), returned);
            ConquestSacrifices.moveInstance(level.getServer(), mod, null);
        }
        data.setDirty();
        level.getServer().overworld().getDataStorage().save();
        level.getServer().getPlayerList().getPlayers().forEach(ConquestHostRecovery::claim);
    }

    public static void claim(ServerPlayer player) {
        var data = ConquestSavedData.get(player.server);
        var returned = data.returnedInstances.get(player.getUUID());
        if (returned == null) return;
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean changed = false;
        for (var entry : returned.entrySet()) {
            var receipt = entry.getValue().getUUID("ReturnReceipt");
            if (own.orderCompleted(receipt)) continue;
            if (own.getOwnedModification(entry.getKey()) == null) {
                InstalledModification mod = InstalledModification.deserializeNBT(player.registryAccess(), entry.getValue());
                if (mod == null) continue;
                own.storeManufactured(mod);
            }
            own.completeOrder(receipt);
            changed = true;
        }
        if (changed) {
            ModificationDataSync.sync(player, "宿主报废返还实例");
            ConquestRuntime.tell(player, "宿主上的已制造改造已返回工坊，等级、组件与献祭保留");
        }
    }
}
