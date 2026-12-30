package com.arsenalgraft.magic;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.component.impl.ActiveSkillComponent;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Optional;
import java.util.ArrayList;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;
import static com.arsenalgraft.magic.ProtocolGrammar.Delivery;
import static com.arsenalgraft.magic.ProtocolGrammar.Verb;

/** Legacy defaults and small, deterministic starter recommendations. */
public final class ProtocolCatalog {
    private ProtocolCatalog() {}

    public static BodyProtocol defaultFor(ActiveSkillComponent.Kind kind, String id) {
        if (kind == null) return null;
        return switch (kind) {
            case HYDRAULIC_WINCH -> new BodyProtocol(id, Delivery.AIM_POINT, Verb.WINCH_PULL, List.of(Coupling.OVERPRESSURE));
            case PREDATOR_LUNGE -> new BodyProtocol(id, Delivery.SELF, Verb.LUNGE_STEP, List.of(Coupling.VAMPIRIC_SIPHON));
            case PHASE_STEP -> new BodyProtocol(id, Delivery.AIM_POINT, Verb.LUNGE_STEP, List.of(Coupling.PHASE_PIERCE));
            case SEISMIC_PING -> new BodyProtocol(id, Delivery.SELF, Verb.SONAR_PING, List.of());
            case VENT_SLAM -> new BodyProtocol(id, Delivery.CONE, Verb.KINETIC_BLAST, List.of(Coupling.OVERPRESSURE));
            case GRUDGE_ROAR -> new BodyProtocol(id, Delivery.SELF, Verb.BLOOD_ROAR, List.of(Coupling.VAMPIRIC_SIPHON));
            case AMBER_SHELL -> new BodyProtocol(id, Delivery.AIM_POINT, Verb.STASIS_SHELL, List.of(Coupling.ANTIGRAVITY));
            case RETURN_TETHER -> new BodyProtocol(id, Delivery.ANCHOR, Verb.TETHER_RECALL, List.of());
            case PHASE_SIDESTEP -> new BodyProtocol(id, Delivery.SELF, Verb.LUNGE_STEP, List.of(Coupling.PHASE_PIERCE));
        };
    }

    public static BodyProtocol defaultFor(InstalledModification modification, ActiveSkillComponent skill) {
        return skill == null || modification == null ? null
                : defaultFor(skill.kind(), "active:" + modification.getSlotId());
    }

    public static BodyProtocol defaultFor(InstalledModification modification) {
        if (modification == null || !(modification.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent skill)) return null;
        return defaultFor(modification, skill);
    }

    public static List<BodyProtocol> defaults(Player player) {
        if (player == null) return List.of();
        List<BodyProtocol> result = new ArrayList<>();
        for (InstalledModification modification : ModificationRegistry.getPlayerModifications(player)) {
            BodyProtocol protocol = defaultFor(modification);
            if (protocol != null) result.add(protocol);
        }
        return List.copyOf(result);
    }

    public static List<BodyProtocol> defaultProtocols(Player player) { return defaults(player); }

    public static BodyProtocol recommendStarter(Player player) {
        if (player == null) return null;
        ProtocolGrantResolver.GrantedCapabilities grants = ProtocolGrantResolver.resolve(player);
        var data = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (grants.has(Delivery.AIM_POINT) && grants.has(Verb.STASIS_SHELL)) {
            BodyProtocol value = new BodyProtocol("proto:p0", Delivery.AIM_POINT, Verb.STASIS_SHELL, List.of());
            if (data.getCustomProtocols().stream().noneMatch(p -> p.delivery() == value.delivery() && p.verb() == value.verb())) return value;
        }
        if (grants.has(Delivery.AIM_POINT) && grants.has(Verb.SONAR_PING)) {
            BodyProtocol value = new BodyProtocol("proto:p0", Delivery.AIM_POINT, Verb.SONAR_PING, List.of());
            if (data.getCustomProtocols().stream().noneMatch(p -> p.delivery() == value.delivery() && p.verb() == value.verb())) return value;
        }
        if (grants.has(Delivery.RAY_LINE) && grants.has(Verb.LUNGE_STEP) && grants.has(Coupling.ANTIGRAVITY)) {
            BodyProtocol value = new BodyProtocol("proto:p0", Delivery.RAY_LINE, Verb.LUNGE_STEP, List.of(Coupling.ANTIGRAVITY));
            if (data.getCustomProtocols().stream().noneMatch(p -> p.delivery() == value.delivery() && p.verb() == value.verb())) return value;
        }
        if (grants.has(Delivery.CONE) && grants.has(Verb.KINETIC_BLAST) && grants.has(Coupling.CHAIN_ARC)) {
            BodyProtocol value = new BodyProtocol("proto:p0", Delivery.CONE, Verb.KINETIC_BLAST, List.of(Coupling.CHAIN_ARC));
            if (data.getCustomProtocols().stream().noneMatch(p -> p.delivery() == value.delivery() && p.verb() == value.verb())) return value;
        }
        return null;
    }

    public static Optional<BodyProtocol> recommendStarterOptional(Player player) {
        return Optional.ofNullable(recommendStarter(player));
    }
}
