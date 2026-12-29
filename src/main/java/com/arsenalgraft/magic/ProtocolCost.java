package com.arsenalgraft.magic;

import java.util.Collection;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;

/** Deterministic server/client cost calculation for a protocol cast. */
public record ProtocolCost(int cooldownTicks, float fuelAmount) {
    public int cooldown() { return cooldownTicks; }
    public float fuel() { return fuelAmount; }

    public static ProtocolCost compute(BodyProtocol protocol, int level, Collection<Coupling> activeCouplings) {
        if (protocol == null) return new ProtocolCost(0, 0.0F);
        int safeLevel = Math.max(1, level);
        int couplingWeight = 0;
        boolean cooling = false;
        if (activeCouplings != null) for (Coupling coupling : activeCouplings) {
            if (coupling == null) continue;
            couplingWeight += coupling.costWeight();
            cooling |= coupling == Coupling.COOLING_VENT;
        }
        int cooldown = 40 + protocol.verb().tier() * 25 + protocol.delivery().costWeight() * 12
                + couplingWeight * 8 - (safeLevel - 1) * 5;
        if (cooling) cooldown = Math.round(cooldown * 0.78F);
        cooldown = Math.max(30, Math.min(240, cooldown));
        float fuel = 4.0F + protocol.verb().tier() * 2.0F + protocol.delivery().costWeight() + couplingWeight;
        return new ProtocolCost(cooldown, fuel);
    }

    public static ProtocolCost compute(BodyProtocol protocol, int level) {
        return compute(protocol, level, protocol == null ? java.util.List.of() : protocol.couplings());
    }
}
