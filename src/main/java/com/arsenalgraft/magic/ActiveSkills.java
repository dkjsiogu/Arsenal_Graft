package com.arsenalgraft.magic;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.ActiveSkillComponent;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Unified server/client-facing registry for native skills, arts, and spellbook choices. */
public final class ActiveSkills {
    private ActiveSkills() {}

    public record Entry(InstalledModification modification, String key, ResourceLocation templateId,
                        BodyRoute route, Component name, int cooldown, int maxCooldown, boolean ready,
                        ActiveSkillComponent activeSkill, ArcaneArtComponent arcaneArt) {
        public int level() { return modification.getLevel(); }
        public boolean isActiveSkill() { return activeSkill != null; }
    }

    public record Choice(String key, String channel, Component name, Entry entry, int bookSlot, int spellIndex) {
        public ActiveSkillComponent activeSkill() { return entry == null ? null : entry.activeSkill(); }
        public ArcaneArtComponent arcaneArt() { return entry == null ? null : entry.arcaneArt(); }
    }

    public static List<Entry> entries(Player player) {
        if (player == null) return List.of();
        List<Entry> result = new ArrayList<>();
        for (InstalledModification mod : ModificationRegistry.getPlayerModifications(player)) {
            if (!mod.isActive()) continue;
            ActiveSkillComponent skill = mod.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent value ? value : null;
            ArcaneArtComponent art = mod.getComponent(ArcaneArtComponent.TYPE) instanceof ArcaneArtComponent value ? value : null;
            if (skill == null && art == null) continue;
            if (skill != null && !skill.isActive()) skill = null;
            if (art != null && !art.isActive()) art = null;
            if (skill == null && art == null) continue;
            int cooldown = skill != null ? skill.cooldown() : art.cooldown();
            int max = skill != null ? skill.maxCooldown() : art.recovery();
            BodyRoute route = skill != null ? skill.kind().route() : mod.getTemplate() == null
                    ? BodyRoute.MAGIC : mod.getTemplate().getBodyProfile().route();
            Component name = skill != null ? Component.translatable(skill.kind().translationKey())
                    : Component.translatable(art.kind().translationKey());
            result.add(new Entry(mod, skill != null ? "active:" + mod.getSlotId() : "art:" + mod.getSlotId(),
                    mod.getTemplateId(), route, name, cooldown, max, cooldown <= 0, skill, art));
        }
        result.sort(Comparator.comparingInt((Entry e) -> e.route().ordinal())
                .thenComparing(e -> e.templateId().toString())
                .thenComparing(Entry::key));
        return List.copyOf(result);
    }

    public static List<Choice> choices(Player player) {
        if (player == null) return List.of();
        List<Choice> result = new ArrayList<>();
        for (Entry entry : entries(player)) result.add(new Choice(entry.key(), entry.arcaneArt() == null ? "active" : "art",
                entry.name(), entry, -1, -1));
        var books = VoidAspectAccess.findFirst(player).orElse(null);
        if (books != null) for (int slot : VoidAspectAccess.availableBookSlots(books.inventory())) {
            var spells = SpellBridge.getActiveSpells(books.inventory().getItem(slot));
            for (int i = 0; i < spells.size(); i++) {
                var id = spells.get(i).spellId();
                result.add(new Choice("book:" + slot + ":" + i, "book:" + slot,
                        Component.translatable("spell." + id.getNamespace() + "." + id.getPath()), null, slot, i));
            }
        }
        return List.copyOf(result);
    }

    public static Choice slotChoice(Player player, int slot) {
        if (player == null) return null;
        int clamped = Math.max(0, Math.min(3, slot));
        List<Choice> all = choices(player);
        String key = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getQuickSkillSlot(clamped);
        Choice resolved = all.stream().filter(choice -> choice.key().equals(key)).findFirst().orElse(null);
        if (clamped == 0 && resolved == null) return all.isEmpty() ? null : all.getFirst();
        return resolved;
    }

    public static boolean bindSlot(Player player, int slot, String key) {
        if (player == null || slot < 0 || slot >= 4) return false;
        String value = key == null ? "" : key;
        if (!value.isEmpty() && choices(player).stream().noneMatch(choice -> choice.key().equals(value))) return false;
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        int old = data.findQuickSkillSlot(value);
        if (!value.isEmpty() && old >= 0 && old != slot) {
            String displaced = data.getQuickSkillSlot(slot);
            data.setQuickSkillSlot(old, displaced);
        }
        data.setQuickSkillSlot(slot, value);
        return true;
    }

    public static boolean autoAssignIfRoom(Player player, InstalledModification mod) {
        if (player == null || mod == null) return false;
        boolean active = mod.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent
                || mod.getComponent(ArcaneArtComponent.TYPE) instanceof ArcaneArtComponent;
        if (!active) return false;
        String key = mod.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent
                ? "active:" + mod.getSlotId() : "art:" + mod.getSlotId();
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.findQuickSkillSlot(key) >= 0) return false;
        for (int slot = 0; slot < 4; slot++) if (data.getQuickSkillSlot(slot).isEmpty()) {
            data.setQuickSkillSlot(slot, key);
            return true;
        }
        return false;
    }

    public static boolean hasNativeSelected(Player player) {
        Choice choice = slotChoice(player, 0);
        return choice != null && choice.entry() != null;
    }

    public static boolean castSlot(net.minecraft.server.level.ServerPlayer player, int slot) {
        Choice choice = slotChoice(player, slot);
        if (choice == null && slot == 1 && choices(player).size() <= 1
                && player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getQuickSkillSlot(1).isEmpty()) {
            choice = slotChoice(player, 0);
        }
        return choice != null && ActiveSkillRuntime.castChoice(player, choice);
    }
}
