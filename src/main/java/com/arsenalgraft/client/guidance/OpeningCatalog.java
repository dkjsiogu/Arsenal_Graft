package com.arsenalgraft.client.guidance;

import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.progression.OpeningJourney;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 从同步模板、背包、仓库、已装器官和可升级实例构建首章目录。排序不指定流派或模板。 */
public final class OpeningCatalog {
    private static final Set<BodySignal> SUPPLIES = EnumSet.of(BodySignal.CAPACITOR_CHARGE,
            BodySignal.STEAM_CHARGE, BodySignal.AETHER_POWER, BodySignal.STORED_IMPACT,
            BodySignal.HYDRAULIC_PRESSURE);

    private OpeningCatalog() {}

    public static Component tryIt(TemplateSummary template) {
        if (template.id().getNamespace().equals("arsenalgraft")) {
            String action = switch (template.id().getPath()) {
                case "reinforced_arm" -> "hydraulic_winch";
                case "mountain_compress" -> "mountain";
                case "inertial_control" -> "flight";
                case "copper_whisker_array" -> "preview";
                case "high_density_musculature" -> "predator_lunge";
                case "hex_core_prismatic_eye" -> "phase_step";
                case "hunter_ear" -> "seismic_ping";
                case "kinetic_reservoir" -> "vent_slam";
                case "grudge_spine" -> "grudge_roar";
                case "territory_pleura" -> "amber_shell";
                case "return_compass_heart" -> "return_tether";
                default -> "";
            };
            if (!action.isEmpty()) return Component.translatable("opening.arsenalgraft.try_" + action);
        }
        var types = template.componentTypes();
        String key = types.contains("arcane_art") ? "cast"
                : types.contains("heterograft") || types.contains("inventory") ? "configure"
                : types.contains("auto_attack") ? "target"
                : types.contains("ranged_weapon") ? "power"
                : "inspect";
        return Component.translatable("opening.arsenalgraft.try_" + key);
    }

    public static Component providers(BodySignal signal) {
        String names = ClientModificationCatalog.all().stream()
                .filter(t -> t.hasRequiredMods() && t.bodyProfile().outputs().contains(signal))
                .filter(t -> com.arsenalgraft.api.GraftTier.requiredFor(t.id(), t.bodyProfile().stage(), 1)
                        == com.arsenalgraft.api.GraftTier.BASIC)
                .sorted(Comparator.comparing(t -> t.id().toString()))
                .map(TemplateSummary::name).limit(3).collect(Collectors.joining(" / "));
        return names.isBlank() ? Component.translatable(signal.translationKey())
                : Component.translatable("opening.arsenalgraft.provider", Component.translatable(signal.translationKey()), names);
    }

    public static BodySignal missingSupport(TemplateSummary template, Set<BodySignal> supplied) {
        for (BodySignal resource : SUPPLIES) {
            boolean required = template.tags().contains("needs_" + resource.id());
            if (required && !supplied.contains(resource)) return resource;
        }
        if (template.componentTypes().contains("ranged_weapon")
                || template.bodyProfile().role() == BodyOrganRole.CONVERTER) {
            return template.bodyProfile().listens().stream().filter(SUPPLIES::contains)
                    .filter(s -> !supplied.contains(s)).findFirst().orElse(null);
        }
        return null;
    }

    public record Choice(TemplateSummary template, String upgrade, List<OpeningPlan.Material> costs,
                         String blocked, BodySignal supply, boolean linked) {
        public boolean ready() { return blocked.isEmpty() && missing() == 0; }
        public int missing() { return (int) costs.stream().filter(m -> !m.enough()).count(); }
        public boolean matches(ResourceLocation id, String instance) {
            return template.id().equals(id) && java.util.Objects.equals(upgrade, instance);
        }
    }

    public static boolean included(TemplateSummary template, OpeningJourney.Offer offer) {
        var stage = template.bodyProfile().stage();
        return offer == null ? stage == BodyStage.EARLY && OpeningJourney.eligible(template.id(), stage)
                : OpeningJourney.accepts(offer, template.id(), template.bodyProfile());
    }

    public static List<Choice> list(LocalPlayer player, OpeningJourney.Offer offer, BodyRoute route) {
        var body = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var upgrades = ClientConquestState.snapshot().getCompound("UpgradeOffers");
        var supplied = EnumSet.noneOf(BodySignal.class);
        for (var installed : body.getAllModifications()) {
            var def = ClientModificationCatalog.get(installed.getTemplateId());
            if (installed.isActive() && def != null) supplied.addAll(def.bodyProfile().outputs());
        }
        List<Choice> choices = new ArrayList<>();
        for (var template : ClientModificationCatalog.all()) {
            if (!included(template, offer) || !template.hasRequiredMods()
                    || route != null && template.bodyProfile().route() != route) continue;
            var costs = OpeningPlan.materials(template, offer, player);
            var profile = template.bodyProfile();
            BodySignal supply = missingSupport(template, supplied);
            boolean linked = profile.listens().stream().anyMatch(supplied::contains);
            if (offer == OpeningJourney.Offer.REINVEST) {
                for (var instance : body.getAllModifications()) {
                    if (!instance.getTemplateId().equals(template.id()) || instance.getLevel() != 1) continue;
                    var next = upgrades.getCompound(instance.getId());
                    if (next.getBoolean("Available") && next.getInt("Level") == 2
                            && next.getString("Chip").equals("arsenalgraft:graft")) {
                        choices.add(new Choice(template, instance.getId(), costs, "", supply, linked));
                    }
                }
            }
            if (offer != null && !OpeningJourney.canPrototype(template.id(), profile.stage())) continue;
            String blocked = "";
            if (body.getInstallCountByTemplate(template.id()) >= template.maxInstallCount()) blocked = "limit";
            else if (body.slotUsage(template.slot()) >= body.effectiveSlotCapacity(template.slot())
                    || body.getInstalledCount() >= body.getMaxModifications()) blocked = "slot";
            choices.add(new Choice(template, null, costs, blocked, supply, linked));
        }
        return arrange(choices);
    }

    static List<Choice> arrange(List<Choice> choices) {
        choices.sort(Comparator.comparingInt((Choice row) -> row.blocked.isEmpty() ? 0 : 1)
                .thenComparingInt(row -> row.upgrade == null ? 1 : 0)
                .thenComparingInt(row -> row.missing() == 0 ? 0 : 1)
                .thenComparingInt(row -> row.template.componentTypes().contains("genetic")
                        || row.template.componentTypes().contains("arcane_art")
                        || row.template.componentTypes().contains("heterograft")
                        || row.template.tags().contains("multihit") ? 0 : 1)
                .thenComparingInt(row -> row.supply == null ? 0 : 1)
                .thenComparingInt(row -> row.template.bodyProfile().role() == BodyOrganRole.ACTUATOR ? 0 : 1)
                .thenComparingInt(Choice::missing)
                .thenComparingInt(row -> row.linked ? 0 : 1)
                .thenComparing(row -> row.template.id().toString()));
        var shown = EnumSet.noneOf(BodyRoute.class);
        var leads = new java.util.HashSet<Choice>();
        for (Choice row : choices) {
            if (row.upgrade == null && row.blocked.isEmpty() && shown.add(row.template.bodyProfile().route())) {
                leads.add(row);
            }
        }
        choices.sort(Comparator.comparingInt((Choice row) -> row.upgrade != null ? 0 : row.ready() ? 1
                        : row.blocked.isEmpty() ? 2 : 3)
                .thenComparingInt(row -> leads.contains(row) ? 0 : 1));
        return List.copyOf(choices);
    }
}
