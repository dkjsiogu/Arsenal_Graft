package com.arsenalgraft.client.chrono;

import com.arsenalgraft.chrono.AetherPhaseSubjectiveTime;
import com.arsenalgraft.chrono.AetherPhaseTimeField;
import com.arsenalgraft.network.SyncAetherPhaseFieldPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 以太相时间缓滞领域——客户端状态层。
 *
 * <p>只负责三件事:接收服务端广播的领域状态、撒环境粒子、以及回答
 * 「本地玩家现在处在哪个时间参考系」。世界内的视觉由
 * {@link AetherPhaseFieldRenderer} 画,镜头与屏幕效果由
 * {@link AetherPhaseViewEffects} / {@link AetherPhaseScreenOverlay} 负责。</p>
 *
 * <p>关键在于参考系:同一个领域,主人看到的是世界变慢,被罩住的人看到的是世界加速。
 * 换算见 {@link AetherPhaseSubjectiveTime}。</p>
 */
@EventBusSubscriber(modid = "arsenalgraft", value = Dist.CLIENT)
public final class AetherPhaseClientField {

    public static final double DEFAULT_RADIUS = 8.0;

    /** 超过这么多 tick 没收到该领域的同步包就判定为已失效。 */
    private static final long STALE_TICKS = 40L;

    /**
     * 验收用的参考系强制覆盖:{@code -Darsenalgraft.aetherPhaseForceFrame=subject|observer}。
     *
     * <p>SUBJECT 视角天然需要"别人的领域罩住自己",单人存档里做不出来。这个开关让
     * 两个参考系都能在 runClient 里截图验收与调参。默认空值 = 不干预正常解析,
     * 生产环境不会触发。</p>
     */
    private static final String FORCE_FRAME =
            System.getProperty("arsenalgraft.aetherPhaseForceFrame", "").trim().toLowerCase();

    private static final Map<Integer, FieldEntry> FIELDS = new ConcurrentHashMap<>();

    private AetherPhaseClientField() {
    }

    /** 本地玩家所处的时间参考系。 */
    public enum Frame {
        /** 不在任何领域内。 */
        NONE,
        /** 自己是领域主人:世界相对自己变慢。 */
        OBSERVER,
        /** 被别人的领域罩住:世界相对自己加速。 */
        SUBJECT
    }

    /**
     * 本地玩家的时间参考系快照。
     *
     * @param frame     参考系
     * @param timeScale 本地玩家自己的时间倍率 (0,1];OBSERVER 恒为 1
     * @param intensity 观感强度 0..1,已按参考系换算
     * @param center    领域中心(世界坐标);NONE 时为 null
     * @param radius    领域半径
     */
    public record LocalFrame(Frame frame, double timeScale, double intensity,
                             @Nullable Vec3 center, double radius) {

        public static final LocalFrame NONE = new LocalFrame(Frame.NONE, 1.0, 0.0, null, 0.0);

        public boolean active() {
            return frame != Frame.NONE && intensity > 0.001;
        }
    }

    /** 接收服务端同步的时间场状态。 */
    public static void accept(SyncAetherPhaseFieldPacket packet) {
        FIELDS.put(packet.playerId(), new FieldEntry(
                new Vec3(packet.x(), packet.y(), packet.z()),
                packet.radius(), packet.strength(), packet.playerId()));
    }

    public static void clear() {
        FIELDS.clear();
    }

    public static boolean isEmpty() {
        return FIELDS.isEmpty();
    }

    public static Iterable<FieldEntry> fields() {
        return FIELDS.values();
    }

    /**
     * 解析本地玩家当前的时间参考系。
     *
     * <p>取距离最近的领域。若本地玩家就是该领域的主人 → OBSERVER(自己不受减速,
     * 强度按场心最慢倍率算,表示"我让世界慢了多少");否则按本地玩家所在位置算出
     * 自己的时间倍率 → SUBJECT。</p>
     */
    public static LocalFrame localFrame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || FIELDS.isEmpty()) {
            return LocalFrame.NONE;
        }
        Vec3 eye = mc.player.getEyePosition();
        FieldEntry nearest = null;
        double bestSq = Double.MAX_VALUE;
        for (FieldEntry f : FIELDS.values()) {
            double d = f.center.distanceToSqr(eye);
            if (d < bestSq) {
                bestSq = d;
                nearest = f;
            }
        }
        if (nearest == null) {
            return LocalFrame.NONE;
        }
        double ownScale = nearest.field().scaleAt(
                nearest.center.x, nearest.center.y, nearest.center.z, eye.x, eye.y, eye.z);
        if (!FORCE_FRAME.isEmpty()) {
            return forcedFrame(nearest, ownScale);
        }
        if (nearest.playerId == mc.player.getId()) {
            // 主人自己不受减速(服务端 timeScaleFor 对 owner 返回 1.0),
            // 强度取场心最慢倍率——表示"我把世界压到了多慢"。
            double intensity = AetherPhaseSubjectiveTime.observerIntensity(nearest.strength);
            return new LocalFrame(Frame.OBSERVER, 1.0, intensity, nearest.center, nearest.radius);
        }
        if (ownScale >= 1.0) {
            return LocalFrame.NONE;
        }
        double intensity = AetherPhaseSubjectiveTime.subjectIntensity(ownScale);
        return new LocalFrame(Frame.SUBJECT, ownScale, intensity, nearest.center, nearest.radius);
    }

    /**
     * 验收覆盖:把本地玩家强制解释成指定参考系。
     *
     * <p>SUBJECT 分支刻意仍用真实的 {@code ownScale}(而不是写死一个强度),
     * 这样截图里看到的就是玩家真实站位下该有的效果,走近走远仍会变化——
     * 覆盖的只是"这个领域是谁的",不是效果本身。</p>
     */
    private static LocalFrame forcedFrame(FieldEntry nearest, double ownScale) {
        if ("observer".equals(FORCE_FRAME)) {
            return new LocalFrame(Frame.OBSERVER, 1.0,
                    AetherPhaseSubjectiveTime.observerIntensity(nearest.strength),
                    nearest.center, nearest.radius);
        }
        if ("subject".equals(FORCE_FRAME)) {
            // 场外时给一个刚好可见的下限,免得截图里什么都没有。
            double scale = ownScale >= 1.0 ? 0.5 : ownScale;
            return new LocalFrame(Frame.SUBJECT, scale,
                    AetherPhaseSubjectiveTime.subjectIntensity(scale),
                    nearest.center, nearest.radius);
        }
        return LocalFrame.NONE;
    }

    /**
     * 某个实体在本地玩家眼中的时间倍率(渲染用)。
     *
     * <p>纯客户端估算:用同步过来的领域参数跑一遍与服务端相同的 {@code scaleAt}。
     * 领域主人不受减速。</p>
     */
    public static double renderScaleFor(Entity entity) {
        if (entity == null || FIELDS.isEmpty()) {
            return 1.0;
        }
        double best = 1.0;
        for (FieldEntry f : FIELDS.values()) {
            if (entity.getId() == f.playerId) {
                continue;
            }
            best = Math.min(best, f.field().scaleAt(f.center.x, f.center.y, f.center.z,
                    entity.getX(), entity.getY(), entity.getZ()));
        }
        return best;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            clear();
            return;
        }
        if (FIELDS.isEmpty()) {
            return;
        }
        long gameTime = mc.level.getGameTime();
        for (FieldEntry field : FIELDS.values()) {
            if (gameTime - field.lastSeen > STALE_TICKS) {
                FIELDS.remove(field.playerId, field);
                continue;
            }
            spawnDust(mc.level, field.center, field.radius);
        }
    }

    /**
     * 环境粒子:向心飘落的时间尘埃。
     *
     * <p>速度按参考系反转——主人看到尘埃几乎静止(时间凝滞),被罩住的人看到尘埃
     * 飞速掠过(世界在加速)。同一批粒子,两种读法。</p>
     */
    private static void spawnDust(ClientLevel level, Vec3 center, double radius) {
        LocalFrame local = localFrame();
        double speedFactor = switch (local.frame()) {
            case SUBJECT -> AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale());
            case OBSERVER -> 0.25;
            case NONE -> 1.0;
        };
        var random = level.random;
        for (int i = 0; i < 3; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(random.nextDouble()) * radius;
            double x = center.x + Math.cos(angle) * dist;
            double z = center.z + Math.sin(angle) * dist;
            double y = center.y + (random.nextDouble() - 0.5) * 2.0;
            double speed = (0.01 + (1.0 - dist / radius) * 0.03) * speedFactor;
            level.addParticle(ParticleTypes.END_ROD, x, y, z,
                    -Math.cos(angle) * speed, 0.0, -Math.sin(angle) * speed);
        }
    }

    /** 一个已同步到客户端的领域。 */
    public static final class FieldEntry {
        final Vec3 center;
        final double radius;
        final double strength;
        final int playerId;
        final long lastSeen;

        private final AetherPhaseTimeField field;

        FieldEntry(Vec3 center, double radius, double strength, int playerId) {
            this.center = center;
            this.radius = radius;
            this.strength = strength;
            this.playerId = playerId;
            this.field = new AetherPhaseTimeField(radius, strength);
            this.lastSeen = Minecraft.getInstance().level != null
                    ? Minecraft.getInstance().level.getGameTime() : 0L;
        }

        public Vec3 center() {
            return center;
        }

        public double radius() {
            return radius;
        }

        public double strength() {
            return strength;
        }

        public int playerId() {
            return playerId;
        }

        /** 与服务端同一份场强数学,客户端据此自行推算各点倍率,无需逐实体同步。 */
        public AetherPhaseTimeField field() {
            return field;
        }
    }
}
