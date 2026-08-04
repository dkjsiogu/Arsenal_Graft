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

    /** 按槽位 ID 移除一个已装改造(宿主不执行组件的 onUninstall 副作用)。 */
    public boolean uninstallModification(@Nonnull java.util.UUID slotId) {
        return data.uninstallModification(slotId);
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
        return hostProfile;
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
        return BodyLoadAnalyzer.summarize(activeProfiles(), hostProfile);
    }

    @Nonnull
    public BodySignalNetwork refreshLoadSignals(@Nonnull BodySignalNetwork network) {
        return PlayerBodySignalRuntime.refreshInstalledLoad(network, activeProfiles(), hostProfile);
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
