package com.arsenalgraft.realm;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.world.entity.player.Player;

import java.util.EnumMap;
import java.util.Map;

/**
 * 界门框的流派配比：把业主身上**所有**已启用的改造按机械／魔法／血肉三侧折算成三个权重，
 * 再带上一个改造度，一起打包进一个 int 由门同步到客户端。
 *
 * <p>权重是比例而不是胜负：身上七成机械三成魔法，门框就读成一台长出符环的钢架，而不是二选一。
 * 异质与混合侧的改造（{@code heterograft} 与 {@code survival} 之外）按各三分之一平摊，避免默认倒向任何一侧。
 * 门框随身体实时改变——服务端开门时算一次，之后每两秒重算一次。</p>
 */
public final class GateStyle {
    /** 改造度封顶：装到这么多件，门框的纹样与能量就算答满。 */
    private static final int GRAFT_CEILING = 6;
    private static final int NEUTRAL = 0;

    private GateStyle() {}

    public static int of(Player player) {
        return player == null ? NEUTRAL : of(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA));
    }

    public static int of(PlayerModificationData data) {
        Map<RiftRitualRoute, Double> counts = new EnumMap<>(RiftRitualRoute.class);
        int grafts = 0;
        for (var installed : data.getAllModifications()) {
            var template = installed.getTemplate();
            if (template == null || !installed.isActive()) continue;
            tally(template.getBodyProfile().route(), counts);
            grafts++;
        }
        return of(counts, grafts);
    }

    /** 纯计算入口：配比只由这三侧的数量与总件数决定，方便按任意体质组合离线核算。 */
    public static int of(Map<RiftRitualRoute, Double> counts, int grafts) {
        double mechanical = Math.max(0d, counts.getOrDefault(RiftRitualRoute.MECHANICAL, 0d));
        double magic = Math.max(0d, counts.getOrDefault(RiftRitualRoute.MAGIC, 0d));
        double flesh = Math.max(0d, counts.getOrDefault(RiftRitualRoute.FLESH, 0d));
        double total = mechanical + magic + flesh;
        if (total <= 0d) return pack(0, 0, 0, grafts);
        int mechanicalWeight = (int) Math.round(mechanical / total * 255d);
        int magicWeight = (int) Math.round(magic / total * 255d);
        if (mechanicalWeight + magicWeight > 255) mechanicalWeight -= mechanicalWeight + magicWeight - 255;
        int fleshWeight = Math.max(0, 255 - mechanicalWeight - magicWeight);
        return pack(mechanicalWeight, magicWeight, fleshWeight, grafts);
    }

    public static int pack(int mechanical, int magic, int flesh, int grafts) {
        return clamp(mechanical) | clamp(magic) << 8 | clamp(flesh) << 16 | Math.min(255, Math.max(0, grafts)) << 24;
    }

    public static int mechanicalWeight(int style) {
        return style & 0xFF;
    }

    public static int magicWeight(int style) {
        return style >> 8 & 0xFF;
    }

    public static int fleshWeight(int style) {
        return style >> 16 & 0xFF;
    }

    public static int grafts(int style) {
        return style >>> 24 & 0xFF;
    }

    /** 改造度：件数折算到 0-255，门框用它决定纹样与能量的答满程度。 */
    public static int degree(int style) {
        return Math.min(255, grafts(style) * 255 / GRAFT_CEILING);
    }

    private static void tally(BodyRoute route, Map<RiftRitualRoute, Double> counts) {
        switch (route) {
            case MECHANICAL -> counts.merge(RiftRitualRoute.MECHANICAL, 1d, Double::sum);
            case MAGIC -> counts.merge(RiftRitualRoute.MAGIC, 1d, Double::sum);
            case FLESH, SURVIVAL, HETEROGRAFT -> counts.merge(RiftRitualRoute.FLESH, 1d, Double::sum);
            default -> {
                counts.merge(RiftRitualRoute.MECHANICAL, 1d / 3d, Double::sum);
                counts.merge(RiftRitualRoute.MAGIC, 1d / 3d, Double::sum);
                counts.merge(RiftRitualRoute.FLESH, 1d / 3d, Double::sum);
            }
        }
    }

    private static int clamp(int weight) {
        return Math.min(255, Math.max(0, weight));
    }
}
