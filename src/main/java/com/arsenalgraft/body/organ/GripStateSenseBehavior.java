package com.arsenalgraft.body.organ;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.HeterograftComponent;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import java.util.Collection;

/**
 * SENSE：握持状态生产者。
 *
 * <p>把玩家真实的握持量（主/副手物品 + 异质移植臂占用）写成 {@code grip_state}，
 * 契约门槛是任一激活 profile 声明输出该信号。此前 grip_state 全库零写入，
 * mechanical_arm / heterograft_combat / heterograft_six_arms 声明的监听因此落空。</p>
 *
 * <p>当前该信号只被数据契约层消费（SignalIcons 有图标、模板声明监听），机械臂战斗
 * 实际走 {@code MechanicalArmWeaponCache} / {@code MultiWeaponAttackHandler} 不读它——
 * 若未来让战斗控制器真正消费握持量，从这里接入。</p>
 */
public final class GripStateSenseBehavior implements OrganBehavior {

    private static final String SOURCE = "player_grip";

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 5;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛:任一激活 profile 声明输出 grip_state。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.GRIP_STATE);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        record(context.network(), occupiedGrips(context.player()));
    }

    /** 无握持清态,有握持写强度;与 host 侧同约定(0 表示空手)。 */
    static void record(@Nonnull BodySignalNetwork network, int grips) {
        if (grips <= 0) {
            network.clear(BodySignal.GRIP_STATE);
            return;
        }
        network.setState(BodySignal.GRIP_STATE, grips, SOURCE, null);
    }

    /** 统计当前实际握持的"手/臂"数量：主副手非空 + 异质移植臂持有的物品。 */
    static int occupiedGrips(@Nonnull Player player) {
        int grips = 0;
        if (!player.getMainHandItem().isEmpty()) {
            grips++;
        }
        if (!player.getOffhandItem().isEmpty()) {
            grips++;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof HeterograftComponent hetero) {
                    grips += hetero.getAllHeldItems().size();
                }
            }
        }
        return grips;
    }
}
