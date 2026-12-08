package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;

/**
 * Framework base for one route's MINE manifestation. A route levels a mountain its own way; this
 * base owns everything they share (contract gate, radius scaling, batched demolition) so a new
 * route only fills in three things:
 *
 * <ol>
 *   <li>{@link #currencySignal()} — the route intensity currency. It gates the organ (only bodies
 *       whose installed profile outputs this signal manifest) and scales the crater radius.</li>
 *   <li>{@link #demolitionMode()} — {@code DROP} (loot piles at the crater) or {@code CONSUME}
 *       (loot discarded; you mint your own result in {@link #onManifested}).</li>
 *   <li>{@link #onManifested} — what the route gains (currency) and pays (cost), plus any item it
 *       mints. Called on the server thread once the whole volume is levelled.</li>
 * </ol>
 *
 * Register the subclass in {@code BodyEventOrgans.bootstrap()}. See {@code MechanicalSmashMineOrgan}
 * for the smallest worked example.
 */
public abstract class RouteMineManifestOrgan implements BodyEventOrgan {

    /** Route intensity currency: gates this organ and scales the radius. */
    protected abstract BodySignal currencySignal();

    /** How loot is handled: DROP at the crater, or CONSUME (mint your own result). */
    protected abstract TerrainDemolisher.Mode demolitionMode();

    /**
     * Called after the sphere is fully levelled. Emit the route's currency gain and cost here, and
     * mint any item (e.g. the magic compressed structure).
     *
     * @param blocks number of solid blocks actually removed.
     * @param radius the sphere radius used.
     */
    protected abstract void onManifested(ServerPlayer player, int blocks, int radius, BodySignalNetwork network);

    /** Override to change the crater size band. */
    protected int baseRadius() {
        return (int) MineTuning.baseRadius();
    }

    protected int maxRadius() {
        return (int) MineTuning.maxRadius();
    }

    @Nonnull
    @Override
    public final BodyEventType eventType() {
        return BodyEventType.MINE;
    }

    @Nonnull
    @Override
    public final BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    /**
     * 门槛:装了对应器官 <b>且玩家明确表达了意图</b>(潜行)。
     *
     * <p>原实现只检查 {@code hasActiveSignalOutput}——那是<b>契约声明</b>
     * ("你身上有没有器官宣称产出这个信号"),不是运行时意图。后果是:只要装了
     * arcane_extractor 之类的器官,<b>每一次左键破坏方块</b>都会引爆一个球形拆除并铸出
     * 压缩体,零代价零冷却。实机上表现为"挖什么都掉相位压缩体",基础挖矿彻底不能玩。</p>
     *
     * <p>潜行是 Minecraft 里表达"我是故意的"的标准修饰键,也让能力保持可发现:
     * 普通挖矿完全不受影响,想用显现时按住潜行即可。</p>
     */
    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        return player != null && event.origin() != null
                && player.isShiftKeyDown()
                && PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), currencySignal());
    }

    @Override
    public final void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        ServerPlayer player = context.player();
        BlockPos origin = event.origin();
        if (player == null || origin == null) {
            return;
        }
        BodySignalValue current = context.network().read(currencySignal()).orElse(null);
        double currency = current == null ? 0.0 : current.strength();
        int radius = baseRadius() + Math.min(maxRadius() - baseRadius(),
                (int) (currency / MineTuning.currencyPerRadius()));
        // 货币要真的被扣:原实现只拿它缩放半径,从不消耗,所以"货币"名不副实——
        // 半径能一路涨到上限而代价恒为零。按半径超出基础的部分收费,想炸大就得先攒。
        double cost = (radius - baseRadius()) * MineTuning.currencyPerRadius();
        if (current != null && cost > 0) {
            double remaining = currency - cost;
            if (remaining <= 0) {
                context.network().clear(currencySignal());
            } else {
                context.network().setDecayingState(currencySignal(), remaining, current.source(), current.subject());
            }
        }
        TerrainDemolisher.demolishSphere(player.serverLevel(), player, origin, radius, demolitionMode(),
                (finisher, blocks) -> {
                    if (blocks > 0) {
                        onManifested(finisher, blocks, radius, PlayerBodySignalRuntime.network(finisher));
                        var route = switch (currencySignal()) {
                            case KINETIC_OUTPUT -> com.arsenalgraft.network.MiningManifestPacket.Route.MECHANICAL;
                            case BIOMASS -> com.arsenalgraft.network.MiningManifestPacket.Route.FLESH;
                            case PHASE_CHARGE -> com.arsenalgraft.network.MiningManifestPacket.Route.MAGIC;
                            default -> null;
                        };
                        if (route != null) {
                            var packet = new com.arsenalgraft.network.MiningManifestPacket(origin, radius, route, finisher.getId());
                            for (ServerPlayer viewer : finisher.serverLevel().players()) {
                                if (viewer.distanceToSqr(origin.getX(), origin.getY(), origin.getZ()) < 96 * 96) {
                                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer, packet);
                                }
                            }
                        }
                    }
                });
    }
}
