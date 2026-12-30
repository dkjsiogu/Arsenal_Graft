package com.arsenalgraft.magic;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.ActiveSkillComponent;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.EffectComponent;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.component.impl.RegenComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;
import static com.arsenalgraft.magic.ProtocolGrammar.Delivery;
import static com.arsenalgraft.magic.ProtocolGrammar.Verb;

/** Deterministically derives protocol vocabulary from installed organ contracts. */
public final class ProtocolGrantResolver {
    private ProtocolGrantResolver() {}

    public record OrganGrant(String templateId, UUID slotId, BodyRoute route) {
        public ResourceLocation templateResourceId() { return ResourceLocation.tryParse(templateId); }
    }

    public static final class GrantedCapabilities {
        private final Map<Delivery, OrganGrant> deliveries;
        private final Map<Verb, OrganGrant> verbs;
        private final Map<Coupling, OrganGrant> couplings;

        private GrantedCapabilities(Map<Delivery, OrganGrant> deliveries,
                                    Map<Verb, OrganGrant> verbs,
                                    Map<Coupling, OrganGrant> couplings) {
            this.deliveries = Map.copyOf(deliveries);
            this.verbs = Map.copyOf(verbs);
            this.couplings = Map.copyOf(couplings);
        }

        public Set<Delivery> deliveries() { return deliveries.keySet(); }
        public Set<Verb> verbs() { return verbs.keySet(); }
        public Set<Coupling> couplings() { return couplings.keySet(); }
        public Map<Delivery, OrganGrant> deliveryGrants() { return deliveries; }
        public Map<Verb, OrganGrant> verbGrants() { return verbs; }
        public Map<Coupling, OrganGrant> couplingGrants() { return couplings; }
        public boolean has(Delivery delivery) { return deliveries.containsKey(delivery); }
        public boolean has(Verb verb) { return verbs.containsKey(verb); }
        public boolean has(Coupling coupling) { return couplings.containsKey(coupling); }
        public boolean isUnlocked(Delivery delivery) { return has(delivery); }
        public boolean isUnlocked(Verb verb) { return has(verb); }
        public boolean isUnlocked(Coupling coupling) { return has(coupling); }
        public OrganGrant sourceOf(Delivery delivery) { return deliveries.get(delivery); }
        public OrganGrant sourceOf(Verb verb) { return verbs.get(verb); }
        public OrganGrant sourceOf(Coupling coupling) { return couplings.get(coupling); }
        public OrganGrant grantFor(Delivery delivery) { return sourceOf(delivery); }
        public OrganGrant grantFor(Verb verb) { return sourceOf(verb); }
        public OrganGrant grantFor(Coupling coupling) { return sourceOf(coupling); }
        public boolean canCast(BodyProtocol protocol) {
            return protocol != null && has(protocol.delivery()) && has(protocol.verb());
        }
    }

    public static GrantedCapabilities resolve(Player player) {
        if (player == null) return resolve(List.of());
        return resolve(ModificationRegistry.getPlayerModifications(player));
    }

    public static GrantedCapabilities resolve(Collection<InstalledModification> modifications) {
        List<InstalledModification> sorted = new ArrayList<>();
        if (modifications != null) for (InstalledModification modification : modifications) {
            if (modification != null && modification.isActive()) sorted.add(modification);
        }
        sorted.sort(Comparator.comparing((InstalledModification mod) -> mod.getTemplateId().toString())
                .thenComparing(mod -> mod.getSlotId().toString()));
        EnumMap<Delivery, OrganGrant> deliveries = new EnumMap<>(Delivery.class);
        EnumMap<Verb, OrganGrant> verbs = new EnumMap<>(Verb.class);
        EnumMap<Coupling, OrganGrant> couplings = new EnumMap<>(Coupling.class);
        for (InstalledModification modification : sorted) derive(modification, deliveries, verbs, couplings);
        return new GrantedCapabilities(deliveries, verbs, couplings);
    }

    public static GrantedCapabilities resolveInstalled(Collection<InstalledModification> modifications) {
        return resolve(modifications);
    }

    /** Resolves a catalog snapshot without mutating the global template registry. */
    public static GrantedCapabilities resolveTemplates(Collection<ModificationTemplate> templates) {
        List<ModificationTemplate> sorted = new ArrayList<>();
        if (templates != null) for (ModificationTemplate template : templates) {
            if (template != null) sorted.add(template);
        }
        sorted.sort(Comparator.comparing(template -> template.getId().toString()));
        EnumMap<Delivery, OrganGrant> deliveries = new EnumMap<>(Delivery.class);
        EnumMap<Verb, OrganGrant> verbs = new EnumMap<>(Verb.class);
        EnumMap<Coupling, OrganGrant> couplings = new EnumMap<>(Coupling.class);
        for (ModificationTemplate template : sorted) {
            derive(new InstalledModification(template), template, deliveries, verbs, couplings);
        }
        return new GrantedCapabilities(deliveries, verbs, couplings);
    }

    private static void derive(InstalledModification modification,
                               Map<Delivery, OrganGrant> deliveries,
                               Map<Verb, OrganGrant> verbs,
                               Map<Coupling, OrganGrant> couplings) {
        derive(modification, modification.getTemplate(), deliveries, verbs, couplings);
    }

    private static void derive(InstalledModification modification, ModificationTemplate template,
                               Map<Delivery, OrganGrant> deliveries,
                               Map<Verb, OrganGrant> verbs,
                               Map<Coupling, OrganGrant> couplings) {
        ResourceLocation id = modification.getTemplateId();
        String path = id == null ? "" : id.getPath().toLowerCase(Locale.ROOT);
        ModificationBodyProfile body = template == null ? ModificationBodyProfile.EMPTY : template.getBodyProfile();
        Set<String> tags = new HashSet<>();
        if (template != null) for (String tag : template.getTags()) if (tag != null) tags.add(tag.toLowerCase(Locale.ROOT));
        Set<String> components = new HashSet<>();
        for (Map.Entry<String, IModificationComponent> entry : modification.getComponents().entrySet()) {
            components.add(entry.getKey().toLowerCase(Locale.ROOT));
            if (entry.getValue() != null) components.add(entry.getValue().getComponentType().toLowerCase(Locale.ROOT));
        }
        OrganGrant grant = new OrganGrant(id == null ? "" : id.toString(), modification.getSlotId(), body.route());
        BodyOrganRole role = body.role();
        boolean sensing = role == BodyOrganRole.SENSOR || tags.stream().anyMatch(tag -> tag.contains("sens"))
                || body.listens().contains(BodySignal.TARGET_LOCK) || body.outputs().contains(BodySignal.VIBRATION_MAP);
        boolean kinetic = body.route() == BodyRoute.MECHANICAL || body.route() == BodyRoute.FLESH
                || tags.contains("kinetic") || tags.contains("melee") || tags.contains("multihit");
        boolean mobility = tags.contains("mobility") || path.contains("sprint") || path.contains("lunge")
                || path.contains("phase") || path.contains("wing") || path.contains("tether");
        boolean area = tags.contains("aoe") || tags.contains("area") || tags.contains("control")
                || tags.contains("multihit") || role == BodyOrganRole.ACTUATOR;
        boolean ranged = components.contains(RangedWeaponComponent.TYPE) || tags.contains("ranged") || tags.contains("beam");
        boolean autoAttack = components.contains(AutoAttackComponent.TYPE);
        boolean inventory = components.contains(InventoryComponent.TYPE);
        boolean regeneration = components.contains(RegenComponent.TYPE);

        add(deliveries, Delivery.SELF, grant);
        if (area || kinetic || autoAttack) add(deliveries, Delivery.CONE, grant);
        if (sensing || ranged || components.contains(MagicTargetingComponent.TYPE)
                || components.contains(HexCoreComponent.TYPE) || path.equals("antigravity_pendulum")) {
            add(deliveries, Delivery.AIM_POINT, grant);
        }
        if (ranged || kinetic || area || autoAttack || inventory || components.contains(ActiveSkillComponent.TYPE)) add(deliveries, Delivery.RAY_LINE, grant);
        if (mobility || tags.contains("memorial") || tags.contains("iron_link")
                || body.outputs().contains(BodySignal.ENVIRONMENT_ANCHOR)
                || path.equals("return_compass_heart") || role == BodyOrganRole.GOVERNOR) {
            add(deliveries, Delivery.ANCHOR, grant);
        }

        if (path.equals("territory_pleura") || path.contains("cryo") || tags.contains("status") || tags.contains("control")
                || tags.contains("defensive") || components.contains(EffectComponent.TYPE)) add(verbs, Verb.STASIS_SHELL, grant);
        if (path.equals("reinforced_arm") || path.contains("hydraulic") || tags.contains("mechanical")
                || body.outputs().contains(BodySignal.HYDRAULIC_PRESSURE)) add(verbs, Verb.WINCH_PULL, grant);
        if (kinetic || tags.contains("burst") || ranged || tags.contains("antitank")
                || path.contains("shatter") || path.contains("vent")) add(verbs, Verb.KINETIC_BLAST, grant);
        if (mobility || components.contains(GeneticComponent.TYPE) || path.contains("predator")
                || path.contains("phase_step")) add(verbs, Verb.LUNGE_STEP, grant);
        if (sensing || components.contains(MagicTargetingComponent.TYPE) || path.contains("stethoscope")
                || path.contains("hunter_ear") || tags.contains("sensing")) add(verbs, Verb.SONAR_PING, grant);
        if (body.route() == BodyRoute.FLESH || tags.contains("flesh") || tags.contains("retaliation")
                || path.contains("blood") || path.contains("grudge")) add(verbs, Verb.BLOOD_ROAR, grant);
        if (path.equals("return_compass_heart") || tags.contains("memorial") || tags.contains("iron_link")
                || path.contains("return")) add(verbs, Verb.TETHER_RECALL, grant);
        if (tags.contains("control") || tags.contains("area") || path.contains("gravit")
                || path.contains("gravity") || components.contains(ArcaneArtComponent.TYPE)) add(verbs, Verb.GRAVITY_WELL, grant);

        if (kinetic || tags.contains("burst") || body.outputs().contains(BodySignal.STORED_IMPACT)) add(couplings, Coupling.OVERPRESSURE, grant);
        if (path.equals("antigravity_pendulum") || tags.contains("antigravity") || tags.contains("mobility")) add(couplings, Coupling.ANTIGRAVITY, grant);
        if (path.contains("echo") || path.contains("chrono") || tags.contains("echo")
                || body.outputs().contains(BodySignal.ECHO_TRACE) || body.listens().contains(BodySignal.ECHO_TRACE)) {
            add(couplings, Coupling.ECHO_REPLAY, grant);
        }
        if (path.contains("thunderstrike") || path.contains("chain_arc") || path.contains("lightning")
                || tags.contains("multihit") || ranged) add(couplings, Coupling.CHAIN_ARC, grant);
        if (path.equals("venom_drip_gland") || tags.contains("status") || path.contains("venom")) add(couplings, Coupling.VENOM_MIST, grant);
        if (tags.contains("flesh") || tags.contains("sustain") || path.contains("blood") || path.contains("devour") || regeneration) add(couplings, Coupling.VAMPIRIC_SIPHON, grant);
        if (path.equals("cooling_module") || path.contains("cooling") || path.contains("vent") || path.contains("cryo")
                || role == BodyOrganRole.GOVERNOR
                || body.governors().containsKey(com.arsenalgraft.body.BodyPressure.HEAT)) add(couplings, Coupling.COOLING_VENT, grant);
        if (path.equals("piercing_needle") || tags.contains("antitank") || tags.contains("ranged")
                || tags.contains("kinetic") || path.contains("pierc")) add(couplings, Coupling.PHASE_PIERCE, grant);

        if (modification.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent skill) {
            switch (skill.kind()) {
                case HYDRAULIC_WINCH -> { add(deliveries, Delivery.AIM_POINT, grant); add(verbs, Verb.WINCH_PULL, grant); }
                case PREDATOR_LUNGE -> { add(deliveries, Delivery.SELF, grant); add(verbs, Verb.LUNGE_STEP, grant); }
                case PHASE_STEP -> { add(deliveries, Delivery.AIM_POINT, grant); add(verbs, Verb.LUNGE_STEP, grant); }
                case SEISMIC_PING -> { add(deliveries, Delivery.SELF, grant); add(verbs, Verb.SONAR_PING, grant); }
                case VENT_SLAM -> { add(deliveries, Delivery.CONE, grant); add(verbs, Verb.KINETIC_BLAST, grant); }
                case GRUDGE_ROAR -> { add(deliveries, Delivery.SELF, grant); add(verbs, Verb.BLOOD_ROAR, grant); }
                case AMBER_SHELL -> { add(deliveries, Delivery.AIM_POINT, grant); add(verbs, Verb.STASIS_SHELL, grant); }
                case RETURN_TETHER -> { add(deliveries, Delivery.ANCHOR, grant); add(verbs, Verb.TETHER_RECALL, grant); }
                case PHASE_SIDESTEP -> { add(deliveries, Delivery.SELF, grant); add(verbs, Verb.LUNGE_STEP, grant); add(couplings, Coupling.PHASE_PIERCE, grant); }
            }
        }
    }

    private static <E extends Enum<E>> void add(Map<E, OrganGrant> map, E token, OrganGrant source) {
        map.putIfAbsent(token, source);
    }
}
