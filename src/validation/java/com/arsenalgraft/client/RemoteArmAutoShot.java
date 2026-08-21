package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.renderer.MechanicalArmLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 远程玩家改造数据同步验收:旁观客户端生成带机械臂的 bot,断言
 * SyncTrackedModificationDataPacket 已把 bot 的改造数据送到本地快照存储,
 * 且机械臂渲染路径能从远程玩家解析出武器列表,最后三角度截图供人工确认。
 *
 * <p>注意不能开 MechanicalArmDebug:debug 会用样本武器替代真实武器列表,
 * 把数据同步路径整个掩盖掉。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RemoteArmAutoShot {

    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.remoteArmShot");
    private static final String PREFIX = "remoteArmShot";
    private static int ticks = -1;
    private static boolean done = false;
    private static boolean dataPass = false;
    private static boolean renderPass = false;

    private RemoteArmAutoShot() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        ticks++;
        try {
            if (mc.screen != null) {
                mc.setScreen(null);
            }
            switch (ticks) {
                case 10 -> {
                    mc.options.hideGui = true;
                    mc.options.gamma().set(1.0);
                    mc.options.fov().set(55);
                    AutoShotSupport.sendCommand(mc, "time set noon");
                    // 在自己 +2 格生成六臂 bot(真实 ServerPlayer + 完整机械臂负载)。
                    AutoShotSupport.sendCommand(mc, "duel bot spawn mech_six");
                }
                case 100 -> {
                    verifyData(mc);
                    frameBot(mc, 4.0, 0);
                }
                case 115 -> AutoShotSupport.grab(mc, PREFIX, "remote_arm_front");
                case 125 -> frameBot(mc, 4.0, 90);
                case 140 -> AutoShotSupport.grab(mc, PREFIX, "remote_arm_side");
                case 150 -> frameBot(mc, 4.0, 180);
                case 165 -> {
                    AutoShotSupport.grab(mc, PREFIX, "remote_arm_back");
                    summarizeAndFinish(mc);
                }
                case 400 -> {
                    // 兜底:前面任何一步没走完也不要挂死。
                    summarizeAndFinish(mc);
                }
                default -> { }
            }
        } catch (RuntimeException e) {
            ArsenalGraft.LOGGER.error("[{}] FAILED: {}", PREFIX, e.toString());
            summarizeAndFinish(mc);
        }
    }

    /** 数据断言:远程快照里必须能解析出 bot 的已安装改造与机械臂武器。 */
    private static void verifyData(Minecraft mc) {
        AbstractClientPlayer bot = nearestBot(mc);
        if (bot == null) {
            ArsenalGraft.LOGGER.error("[{}] FAILED: 视野内没有找到 bot 玩家", PREFIX);
            return;
        }
        int installed = RemotePlayerModifications.view(bot).getInstalledCount();
        dataPass = installed > 0;
        ArsenalGraft.LOGGER.info("[{}] bot={} 改造数据断言: 快照安装数={} (期望 >0) → {}",
                PREFIX, bot.getName().getString(), installed, dataPass ? "PASS" : "FAIL");

        List<ItemStack> weapons = MechanicalArmLayer.cachedWeaponList(bot);
        renderPass = !weapons.isEmpty();
        ArsenalGraft.LOGGER.info("[{}] 渲染路径断言: 远程玩家武器列表={} 件 (期望 >0) → {}",
                PREFIX, weapons.size(), renderPass ? "PASS" : "FAIL");
    }

    /** 传送到 bot 周围指定方位,面朝 bot,保证截图能看清机械臂与持械。 */
    private static void frameBot(Minecraft mc, double distance, float aroundYaw) {
        AbstractClientPlayer bot = nearestBot(mc);
        if (bot == null) {
            return;
        }
        double rad = Math.toRadians(aroundYaw);
        double dx = -Math.sin(rad) * distance;
        double dz = Math.cos(rad) * distance;
        double px = bot.getX() + dx;
        double pz = bot.getZ() + dz;
        double toBotX = bot.getX() - px;
        double toBotZ = bot.getZ() - pz;
        float yaw = (float) Math.toDegrees(Math.atan2(-toBotX, toBotZ));
        AutoShotSupport.sendCommand(mc, String.format(
                "tp @s %.2f %.2f %.2f %.1f 5", px, bot.getY() + 0.5, pz, yaw));
    }

    private static AbstractClientPlayer nearestBot(Minecraft mc) {
        AbstractClientPlayer best = null;
        double bestSqr = Double.MAX_VALUE;
        List<AbstractClientPlayer> players = new ArrayList<>(mc.level.players());
        for (AbstractClientPlayer candidate : players) {
            if (candidate == mc.player) {
                continue;
            }
            double sqr = candidate.distanceToSqr(mc.player);
            if (sqr < bestSqr) {
                bestSqr = sqr;
                best = candidate;
            }
        }
        return best;
    }

    private static synchronized void summarizeAndFinish(Minecraft mc) {
        if (done) {
            return;
        }
        done = true;
        ArsenalGraft.LOGGER.info("[{}] 汇总: 数据同步={} 渲染武器={} —— {}",
                PREFIX, dataPass ? "PASS" : "FAIL", renderPass ? "PASS" : "FAIL",
                dataPass && renderPass ? "验收通过" : "验收失败");
        mc.options.hideGui = false;
        mc.options.gamma().set(1.0);
        mc.options.fov().set(70);
        mc.execute(mc::stop);
    }
}
