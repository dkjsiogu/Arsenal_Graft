package com.arsenalgraft.magic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;
import static com.arsenalgraft.magic.ProtocolGrammar.Delivery;
import static com.arsenalgraft.magic.ProtocolGrammar.Verb;

/** A persisted delivery/verb/coupling blueprint assembled from installed organs. */
public record BodyProtocol(String id, String customName, Delivery delivery, Verb verb, List<Coupling> couplings) {
    public static final int MAX_PROTOCOLS = 8;
    public static final int MAX_COUPLINGS = 2;

    public BodyProtocol {
        id = id == null ? "" : id.trim();
        customName = customName == null ? "" : customName.trim();
        delivery = Objects.requireNonNull(delivery, "delivery");
        verb = Objects.requireNonNull(verb, "verb");
        LinkedHashSet<Coupling> unique = new LinkedHashSet<>();
        if (couplings != null) for (Coupling coupling : couplings) if (coupling != null && unique.size() < MAX_COUPLINGS) unique.add(coupling);
        couplings = List.copyOf(unique);
    }

    public BodyProtocol(String id, Delivery delivery, Verb verb, List<Coupling> couplings) {
        this(id, "", delivery, verb, couplings);
    }

    public Component displayName() {
        if (!customName.isBlank()) return Component.literal(customName);
        return Component.translatable(delivery.translationKey()).append(" · ")
                .append(Component.translatable(verb.translationKey()));
    }

    public String displayNameKey() {
        return customName.isBlank() ? delivery.translationKey() + " · " + verb.translationKey() : "";
    }

    public boolean hasCoupling(Coupling coupling) { return couplings.contains(coupling); }

    public Availability availability(ProtocolGrantResolver.GrantedCapabilities capabilities) {
        if (capabilities == null || !capabilities.has(delivery) || !capabilities.has(verb)) {
            return Availability.offline();
        }
        List<Coupling> active = couplings.stream().filter(capabilities::has).toList();
        List<Coupling> missing = couplings.stream().filter(coupling -> !capabilities.has(coupling)).toList();
        return missing.isEmpty() ? Availability.online(active) : Availability.degraded(active, missing);
    }

    public Availability availability(net.minecraft.world.entity.player.Player player) {
        return availability(ProtocolGrantResolver.resolve(player));
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id);
        tag.putString("CustomName", customName);
        tag.putString("Delivery", delivery.id());
        tag.putString("Verb", verb.id());
        ListTag list = new ListTag();
        for (Coupling coupling : couplings) list.add(StringTag.valueOf(coupling.id()));
        tag.put("Couplings", list);
        return tag;
    }

    public CompoundTag serializeNBT() { return toNbt(); }

    public static BodyProtocol fromNbt(CompoundTag tag) {
        if (tag == null) return null;
        try {
            List<Coupling> couplings = new ArrayList<>();
            ListTag list = tag.getList("Couplings", 8);
            for (int i = 0; i < list.size() && couplings.size() < MAX_COUPLINGS; i++) {
                couplings.add(Coupling.fromId(list.getString(i)));
            }
            return new BodyProtocol(tag.getString("Id"), tag.getString("CustomName"),
                    Delivery.fromId(tag.getString("Delivery")), Verb.fromId(tag.getString("Verb")), couplings);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static BodyProtocol deserializeNBT(CompoundTag tag) { return fromNbt(tag); }

    public enum Status { ONLINE, DEGRADED, OFFLINE }

    public record Availability(Status status, List<Coupling> activeCouplings, List<Coupling> missingCouplings) {
        public static final Status ONLINE = Status.ONLINE;
        public static final Status DEGRADED = Status.DEGRADED;
        public static final Status OFFLINE = Status.OFFLINE;
        public Availability {
            status = status == null ? Status.OFFLINE : status;
            activeCouplings = activeCouplings == null ? List.of() : List.copyOf(activeCouplings);
            missingCouplings = missingCouplings == null ? List.of() : List.copyOf(missingCouplings);
        }

        public static Availability online() { return new Availability(Status.ONLINE, List.of(), List.of()); }
        public static Availability online(List<Coupling> active) { return new Availability(Status.ONLINE, active, List.of()); }
        public static Availability degraded(List<Coupling> active, List<Coupling> missing) {
            return new Availability(Status.DEGRADED, active, missing);
        }
        public static Availability offline() { return new Availability(Status.OFFLINE, List.of(), List.of()); }
        public boolean castable() { return status != Status.OFFLINE; }
        public boolean isCastable() { return castable(); }
    }
}
