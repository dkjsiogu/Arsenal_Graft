package com.arsenalgraft.client.guidance;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.api.MaterialSubstitutes;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ConquestStorageScreen;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** 取材清单只读取目录、随身材料和库存。玩家自行标记一项，收集时仅在缺料发生变化后提示。 */
public record OpeningPlan(ResourceLocation id, OpeningJourney.Offer offer) {
    private static OpeningPlan tracked;
    private static List<Material> previous = List.of();
    private static int initialCount;

    public record Material(ResourceLocation id, long have, long need) {
        public boolean enough() { return have >= need; }
        public String name() {
            Component group = MaterialSubstitutes.groupName(id);
            return group == null ? ConquestStorageScreen.name(id) : group.getString();
        }
        public Component hint() { return Component.translatable(MaterialSources.keyFor(id)); }
    }

    public static List<Material> materials(TemplateSummary template, OpeningJourney.Offer offer, LocalPlayer player) {
        var cost = offer == null ? new OpeningJourney.Cost(template.requirements(), template.chipCost())
                : OpeningJourney.cost(offer, template.requirements());
        List<Material> lines = new ArrayList<>();
        if (cost.chips() > 0) {
            long chips = 0;
            for (GraftTier tier : GraftTier.values()) {
                chips += ClientConquestState.countExactWithInventory(tier.item(), player);
            }
            lines.add(new Material(ResourceLocation.fromNamespaceAndPath("arsenalgraft", GraftTier.BASIC.itemName()),
                    chips, cost.chips()));
        }
        MaterialPayment.sum(cost.materials()).forEach((id, count) ->
                lines.add(new Material(id, ClientConquestState.countWithSubstitutes(id, player), count)));
        return List.copyOf(lines);
    }

    public static OpeningPlan tracked() { return tracked; }

    public static void reset() {
        tracked = null;
        previous = List.of();
    }

    public void toggle(LocalPlayer player) {
        if (equals(tracked)) {
            reset();
            return;
        }
        tracked = this;
        initialCount = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .getInstallCountByTemplate(id);
        previous = materials(ClientModificationCatalog.get(id), offer, player);
    }

    public static Component summary() {
        if (tracked == null) return Component.empty();
        String title = ClientModificationCatalog.displayName(tracked.id());
        return previous.stream().filter(row -> !row.enough()).findFirst()
                .map(row -> (Component) Component.translatable("opening.arsenalgraft.tracking", title, row.name(), row.have(), row.need()))
                .orElseGet(() -> Component.translatable("opening.arsenalgraft.collected", title));
    }

    public static void tick(LocalPlayer player, OpeningJourney state) {
        if (tracked == null || player.tickCount % 10 != 0) return;
        var template = ClientModificationCatalog.get(tracked.id);
        var body = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (template == null || (tracked.offer == null && body.getInstallCountByTemplate(tracked.id) > initialCount)
                || (tracked.offer == OpeningJourney.Offer.PROTOTYPE && !state.prototype().isEmpty())
                || (tracked.offer == OpeningJourney.Offer.REINVEST && state.graduated())
                || (tracked.offer == OpeningJourney.Offer.SUPPORT && !state.support().isEmpty())
                || (tracked.offer == OpeningJourney.Offer.S2 && state.s2Graduated())) {
            reset();
            return;
        }
        var now = materials(template, tracked.offer, player);
        boolean newlyReady = now.stream().allMatch(Material::enough) && previous.stream().anyMatch(row -> !row.enough());
        previous = now;
        var battle = ClientConquestState.snapshot().getCompound("Battle");
        if (newlyReady && (battle.isEmpty() || battle.getBoolean("Done"))) {
            player.displayClientMessage(summary(), true);
        }
    }
}
