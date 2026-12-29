package com.arsenalgraft.magic;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** 现有施法入口在身体术式与真实法术书之间选择，不创建第二套改造库存。 */
public final class ArcaneArts {
    private ArcaneArts() {}

    public record Entry(InstalledModification modification, ArcaneArtComponent art) {
        public int level() { return modification.getLevel(); }
        public float damage() {
            var template = modification.getTemplate();
            double growth = template != null && template.getLevelable() != null
                    ? template.getLevelable().growth() : 1.0D;
            return (float) (art.damage() * Math.pow(growth, level() - 1));
        }
        public String key() { return "art:" + modification.getSlotId(); }
        public Component name() {
            return Component.translatable(art.kind().translationKey());
        }
    }

    public record Choice(String key, String channel, Component name, Entry entry, int bookSlot, int spellIndex) {}

    public static List<Entry> entries(Player player) {
        return ModificationRegistry.getPlayerModifications(player).stream()
                .filter(mod -> mod.isActive() && mod.getComponent(ArcaneArtComponent.TYPE)
                        instanceof ArcaneArtComponent art && art.isActive())
                .map(mod -> new Entry(mod, (ArcaneArtComponent) mod.getComponent(ArcaneArtComponent.TYPE)))
                .sorted(Comparator.comparing((Entry entry) -> entry.art().kind()).thenComparing(Entry::key)).toList();
    }

    public static Entry installed(Player player, ArcaneArtComponent component) {
        return ModificationRegistry.getPlayerModifications(player).stream()
                .filter(mod -> mod.getComponent(ArcaneArtComponent.TYPE) == component)
                .map(mod -> new Entry(mod, component)).findFirst().orElse(null);
    }

    public static Entry find(Player player, UUID source) {
        return entries(player).stream().filter(entry -> entry.modification().getSlotId().equals(source)).findFirst().orElse(null);
    }

    public static List<Choice> choices(Player player) {
        List<Choice> choices = new ArrayList<>();
        for (Entry entry : entries(player)) choices.add(new Choice(entry.key(), "art", entry.name(), entry, -1, -1));
        var books = VoidAspectAccess.findFirst(player).orElse(null);
        if (books != null) for (int slot : VoidAspectAccess.availableBookSlots(books.inventory())) {
            var spells = SpellBridge.getActiveSpells(books.inventory().getItem(slot));
            for (int i = 0; i < spells.size(); i++) {
                var id = spells.get(i).spellId();
                choices.add(new Choice("book:" + slot + ":" + i, "book:" + slot,
                        Component.translatable("spell." + id.getNamespace() + "." + id.getPath()), null, slot, i));
            }
        }
        return List.copyOf(choices);
    }

    public static Choice selected(Player player) {
        var choices = choices(player);
        String key = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getSelectedSpellFocus();
        return choices.stream().filter(choice -> choice.key().equals(key)).findFirst()
                .orElse(choices.isEmpty() ? null : choices.getFirst());
    }

    public static boolean nativeSelected(Player player) {
        if (ActiveSkills.hasNativeSelected(player)) return true;
        if (entries(player).isEmpty()) return false;
        Choice selected = selected(player);
        return selected != null && selected.entry() != null;
    }

    public static void followBookSelection(Player player) {
        var books = VoidAspectAccess.findFirst(player).orElse(null);
        if (books == null) return;
        int slot = VoidAspectAccess.selectedBookSlot(books);
        int spell = books.aspect().getSpellIndexForSlot(slot);
        select(player, "book:" + slot + ":" + spell);
    }

    public static boolean select(Player player, String key) {
        var choice = choices(player).stream().filter(value -> value.key().equals(key)).findFirst().orElse(null);
        if (choice == null) return false;
        if (choice.entry() == null) {
            var books = VoidAspectAccess.findFirst(player).orElse(null);
            if (books == null || !VoidAspectAccess.selectSpell(books, choice.bookSlot(), choice.spellIndex())) return false;
        }
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).setSelectedSpellFocus(key);
        return true;
    }

    public static boolean change(Player player, int delta, boolean channel) {
        if (!ActiveSkills.entries(player).isEmpty()
                || !player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getCustomProtocols().isEmpty()) {
            var unified = ActiveSkills.choices(player);
            var currentKey = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getQuickSkillSlot(0);
            var current = unified.stream().filter(choice -> choice.key().equals(currentKey)).findFirst()
                    .orElse(unified.isEmpty() ? null : unified.getFirst());
            if (current == null || delta == 0) return false;
            int index = unified.indexOf(current);
            for (int i = 1; i <= unified.size(); i++) {
                var next = unified.get(Math.floorMod(index + Integer.signum(delta) * i, unified.size()));
                if (!channel || !next.channel().equals(current.channel()) || i == unified.size()) {
                    if (next.entry() == null) select(player, next.key());
                    return ActiveSkills.bindSlot(player, 0, next.key());
                }
            }
            return false;
        }
        var choices = choices(player);
        Choice current = selected(player);
        if (current == null || delta == 0) return false;
        int index = choices.indexOf(current);
        for (int i = 1; i <= choices.size(); i++) {
            var next = choices.get(Math.floorMod(index + Integer.signum(delta) * i, choices.size()));
            if (!channel || !next.channel().equals(current.channel()) || i == choices.size()) return select(player, next.key());
        }
        return false;
    }
}
