package com.arsenalgraft.client;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.SkillComponent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ClientSkillLoadouts {

    private ClientSkillLoadouts() {}

    public static List<ResourceLocation> collectAvailableSkills(LocalPlayer player) {
        Set<ResourceLocation> unique = new HashSet<>();
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skill && skill.isActive()) {
                    unique.addAll(skill.getGrantedSkills());
                }
            }
        }

        List<ResourceLocation> skills = new ArrayList<>(unique);
        skills.sort(Comparator.comparing(ResourceLocation::toString));
        return skills;
    }

    public static List<ResourceLocation> resolveLoadout(LocalPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return resolveLoadout(data, collectAvailableSkills(player));
    }

    public static List<ResourceLocation> resolveLoadout(PlayerModificationData data, List<ResourceLocation> available) {
        List<ResourceLocation> result = new ArrayList<>(PlayerModificationData.SKILL_LOADOUT_SIZE);
        Set<ResourceLocation> used = new HashSet<>();

        for (int slot = 0; slot < PlayerModificationData.SKILL_LOADOUT_SIZE; slot++) {
            ResourceLocation bound = data.getSkillLoadout(slot);
            if (bound != null && available.contains(bound) && used.add(bound)) {
                result.add(bound);
            } else {
                result.add(null);
            }
        }

        for (int slot = 0; slot < result.size(); slot++) {
            if (result.get(slot) != null) {
                continue;
            }
            for (ResourceLocation skill : available) {
                if (used.add(skill)) {
                    result.set(slot, skill);
                    break;
                }
            }
        }

        return Collections.unmodifiableList(result);
    }

    @Nullable
    public static SkillComponent findSkillComponent(LocalPlayer player, ResourceLocation skillId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skill && skill.isActive() && skill.hasSkill(skillId)) {
                    return skill;
                }
            }
        }
        return null;
    }

    public static String displayName(ResourceLocation skillId) {
        String key = "skill." + skillId.getNamespace() + "." + skillId.getPath();
        String translated = Component.translatable(key).getString();
        return translated.equals(key) ? skillId.getPath() : translated;
    }
}
