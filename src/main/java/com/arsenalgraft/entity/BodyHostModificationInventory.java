package com.arsenalgraft.entity;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyLoadAnalyzer;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;

/** Host-local modification inventory for a non-player Body shell. */
public final class BodyHostModificationInventory implements INBTSerializable<CompoundTag> {
    private final BodyHostProfile hostProfile;
    private final PlayerModificationData data = new PlayerModificationData();

    public BodyHostModificationInventory(@Nonnull BodyHostProfile hostProfile) {
        this.hostProfile = hostProfile;
        data.setSelectedBodyHostType(hostProfile.type());
    }

    /**
     * Installs a template only when this host supports the template slot.
     *
     * @param template Modification template to install.
     * @return The installed modification, or null when the slot/capacity rules reject it.
     */
    @Nullable
    public InstalledModification installModification(@Nonnull ModificationTemplate template) {
        if (!canInstall(template)) {
            return null;
        }
        return data.installModification(template);
    }

    public boolean canInstall(@Nonnull ModificationTemplate template) {
        return hostProfile.accepts(template.getSlotType());
    }

    public InstalledModification installExisting(InstalledModification mod) {
        return mod.getTemplate() != null && canInstall(mod.getTemplate()) ? data.installExisting(mod) : null;
    }

    public InstalledModification detach(java.util.UUID id) {
        InstalledModification mod = data.getModification(id);
        return mod != null && data.uninstallModification(id) ? mod : null;
    }

    /**
     * 按槽位 ID 移除一个已装改造。宿主也执行组件的 {@code onUninstall} 副作用
     * (如 inventory 组件把物品吐回世界),否则带储物/法术书仓的改造被拆时物品静默丢失。
     *
     * @param host 承载宿主(用于把组件物品吐到宿主位置;可为 null 时仅摘副作用)
     */
    public boolean uninstallModification(@Nonnull java.util.UUID slotId, @Nullable net.minecraft.world.entity.LivingEntity host) {
        InstalledModification mod = data.getModification(slotId);
        if (mod == null || !data.uninstallModification(slotId)) {
            return false;
        }
        try {
            if (host != null) {
                mod.onUninstall(host instanceof net.minecraft.world.entity.player.Player p ? p : null);
            }
        } catch (Exception e) {
            // 组件副作用失败不阻断卸载(与玩家侧 uninstallSafely 同哲学),但记日志。
            com.arsenalgraft.ArsenalGraft.LOGGER.warn("宿主卸载改造 {} 时组件副作用失败: {}",
                    mod.getTemplateId(), e.toString());
        }
        return true;
    }

    /** 兼容无宿主实体的调用(仅数据层移除,不触发组件副作用)。 */
    public boolean uninstallModification(@Nonnull java.util.UUID slotId) {
        return uninstallModification(slotId, null);
    }

    public int getInstalledCount() {
        return data.getInstalledCount();
    }

    @Nonnull
    public Collection<InstalledModification> getAllModifications() {
        return data.getAllModifications();
    }

    @Nonnull
    public BodyHostProfile hostProfile() {
        return com.arsenalgraft.rift.conquest.WorldPartBenefits.capacity(hostProfile, getAllModifications());
    }

    @Nonnull
    public List<ModificationBodyProfile> activeProfiles() {
        return data.getAllModifications().stream()
                .filter(InstalledModification::isActive)
                .map(InstalledModification::getTemplate)
                .filter(template -> template != null)
                .map(ModificationTemplate::getBodyProfile)
                .toList();
    }

    @Nonnull
    public BodyLoadSnapshot loadSnapshot() {
        return BodyLoadAnalyzer.summarize(activeProfiles(), hostProfile());
    }

    @Nonnull
    public BodySignalNetwork refreshLoadSignals(@Nonnull BodySignalNetwork network) {
        return PlayerBodySignalRuntime.refreshInstalledLoad(network, activeProfiles(), hostProfile());
    }

    @Override
    @Nonnull
    public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        return data.serializeNBT(provider);
    }

    @Override
    public void deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        data.deserializeNBT(provider, tag);
        data.setSelectedBodyHostType(hostProfile.type());
        removeIncompatibleModifications();
    }

    public int removeIncompatibleModifications() {
        int removed = 0;
        for (InstalledModification modification : List.copyOf(data.getAllModifications())) {
            if (hostProfile.accepts(modification.getSlotType())) {
                continue;
            }
            if (data.uninstallModification(modification.getSlotId())) {
                removed++;
            }
        }
        return removed;
    }
}
