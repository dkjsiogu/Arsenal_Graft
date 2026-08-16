package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.OrganBehavior;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 回声咽喉:施法成功时把法术签名吞下,延迟一段时间后以较低威力重放一次——"喉咙记住念咒"。
 *
 * <p>两半合成一个行为,与回响腔同属「回声家族」但走独立通道:</p>
 *
 * <ul>
 *   <li><b>吞入(事件半)</b>:见 {@link EchoThroatCastReactor}(CAST / REACTOR,priority 115)。
 *       它读的是回响腔回声后的签名——所以"回响腔喂大咽喉的记忆",两个回声器官叠加而非互斥。
 *       条件:事件幅度 &gt; 0(施法真的成功,失败的 0 幅度不会吞下上一次残留的签名)
 *       + 完整契约签名匹配 + 奥压低于呛喉阈值(被奥压淹没时喉咙记不住咒文)。</li>
 *   <li><b>重放(tick 半)</b>:挂在 SENSE,priority 24,排在奥术回响膜(22)之后、规则桥(100)之前。
 *       每玩家一条待回响记录,按游戏时间戳判断是否到期(规则语言没有计时原语,这是必须写 Java 的原因);
 *       到期后把吞下的签名以 40% 威力加回 spell_signature,并向奥压注入等量回声压力。</li>
 * </ul>
 *
 * <p>代价:吞入时消耗 0.5 奥压(喉咙用力握紧咒文),重放时奥压 +重放量(与回响腔的
 * {@code recordSpellSignatureEchoes} 同口径)。回声越多奥压越高,奥压越高喉咙越呛——自带自平衡。</p>
 *
 * <p>不注册:本类独立存在,注册位置见设计交付(BodyEventOrgans 注册事件半 + BodyOrgans 注册 tick 半)。</p>
 */
public final class EchoThroatBehavior implements OrganBehavior {

    /** 黑板写入源,回显在信号诊断里。 */
    public static final String SOURCE = "echo_throat";

    /** 延迟长度:吞入后多少 tick 重放(1.5s @ 20tps)。 */
    public static final long DELAY_TICKS = 30L;

    /** 一次能吞下的签名上限——喉咙只能记住一句,防止回声指数膨胀。 */
    public static final double SWALLOW_CAP = 8.0D;

    /** 重放威力比例:以 40% 威力重念。 */
    public static final double REPLAY_RATIO = 0.4D;

    /** 呛喉阈值:奥压 ≥ 此值时喉咙被淹没,记不住咒文。 */
    public static final double GRIP_THRESHOLD = 5.0D;

    /** 吞入时的握紧代价(奥压消耗)。 */
    public static final double GRIP_COST = 0.5D;

    /** 过期宽限:重放时刻远超到期时间(如登出再登录)时丢弃,不重放旧咒文。 */
    public static final long STALE_GRACE_TICKS = 60L;

    /** 每玩家待回响记录;事件半写入、tick 半读取。包可见供 {@link EchoThroatCastReactor} 访问。 */
    static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("echo_throat", EchoThroatBehavior::cleanupPlayer);
    }

    /** 玩家登出/重生时清掉待回响记录,避免跨会话残留旧咒文。 */
    public static void cleanupPlayer(UUID playerId) {
        PENDING.remove(playerId);
    }

    /** 一条待回响记录:吞下的签名 + 到期游戏时间 + 目标。 */
    public record Pending(double payload, long expiresAt, @Nullable String subject) {
    }

    // ==================== tick 半:延迟重放 ====================
    // 事件半(吞入)在 EchoThroatCastReactor;本类只做延迟重放。

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        // 22 = ArcaneEchoMembraneBehavior,24 排在它之后;规则桥在 100,重放先于 overlimit_echo 读签名。
        return 24;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        if (context.player() == null) {
            return false;
        }
        // 契约激活或仍有待回响记录都要进 tick:后者用于卸载/登出后的清理,防止陈旧回响复活。
        return matchesContract(context.profiles()) || PENDING.containsKey(context.player().getUUID());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        if (context.player() == null) {
            return;
        }
        UUID playerId = context.player().getUUID();
        Pending pending = PENDING.get(playerId);
        if (pending == null) {
            return;
        }
        if (!matchesContract(context.profiles())) {
            // 器官已被卸载:丢弃未回响的咒文,不让它跨会话复活。
            PENDING.remove(playerId);
            return;
        }
        if (isStale(context.gameTime(), pending.expiresAt())) {
            // 登出/长时间离线后的陈旧记录:过期太久不重放。
            PENDING.remove(playerId);
            return;
        }
        if (!shouldReplay(context.gameTime(), pending.expiresAt())) {
            return;
        }
        PENDING.remove(playerId);
        replayInto(context.network(), pending);
    }

    // ==================== 纯函数(单测直测) ====================

    /** 契约门槛:完整签名唯一匹配回声咽喉模板,共享信号门槛会让回响腔/回响膜/超限回响误激活。 */
    public static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.route() == BodyRoute.MAGIC
                    && profile.role() == BodyOrganRole.RESERVOIR
                    && profile.stage() == BodyStage.MID
                    && profile.listens().size() == 2
                    && profile.listens().contains(BodySignal.SPELL_SIGNATURE)
                    && profile.listens().contains(BodySignal.ARCANE_PRESSURE)
                    && profile.outputs().size() == 1
                    && profile.outputs().contains(BodySignal.SPELL_SIGNATURE)) {
                return true;
            }
        }
        return false;
    }

    /** 呛喉判定:奥压低于阈值且非负才吞得下。 */
    public static boolean canGrip(double arcanePressure) {
        return arcanePressure >= 0.0D && arcanePressure < GRIP_THRESHOLD;
    }

    /** 吞入量:签名截到 [0, SWALLOW_CAP]。 */
    public static double swallowPayload(double signature) {
        return Math.max(0.0D, Math.min(SWALLOW_CAP, signature));
    }

    /** 重放量:吞入量按 REPLAY_RATIO 衰减。 */
    public static double replayAmount(double swallowed) {
        return Math.max(0.0D, swallowed * REPLAY_RATIO);
    }

    /** 是否已到重放时刻。 */
    public static boolean shouldReplay(long now, long expiresAt) {
        return now >= expiresAt;
    }

    /** 是否过期太久(登出宽限),丢弃而非重放。 */
    public static boolean isStale(long now, long expiresAt) {
        return now >= expiresAt + STALE_GRACE_TICKS;
    }

    /** 把待回响写进黑板:签名加回重放量(累加,不覆盖新施法的签名),奥压加等量回声压力。 */
    public static void replayInto(@Nonnull BodySignalNetwork network, @Nonnull Pending pending) {
        double echo = replayAmount(pending.payload());
        if (echo <= 0.0D) {
            return;
        }
        double current = network.read(BodySignal.SPELL_SIGNATURE)
                .map(BodySignalValue::strength).orElse(0.0D);
        network.setState(BodySignal.SPELL_SIGNATURE, current + echo, SOURCE, pending.subject());
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, echo, SOURCE, pending.subject());
    }

    /** 消耗奥压(与规则效果 consume_signal 同口径:保留原 source/subject,扣光即清除)。 */
    public static void consumePressure(@Nonnull BodySignalNetwork network, double amount) {
        if (amount <= 0.0D) {
            return;
        }
        BodySignalValue current = network.read(BodySignal.ARCANE_PRESSURE).orElse(null);
        if (current == null) {
            return;
        }
        double remaining = current.strength() - amount;
        if (remaining <= 0.0D) {
            network.clear(BodySignal.ARCANE_PRESSURE);
            return;
        }
        network.setDecayingState(BodySignal.ARCANE_PRESSURE, remaining,
                current.source(), current.subject());
    }
}
