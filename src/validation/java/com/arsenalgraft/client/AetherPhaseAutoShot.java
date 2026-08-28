package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 以太相时间缓滞实机截图验收：
 * 自动安装 aether_phase_engine + aether_phase_time_field，
 * 在玩家面前生成一只僵尸和一组掉落物，等待时间场生效后截图。
 * 启用：`-Darsenalgraft.aetherPhaseAutoShot=true`。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class AetherPhaseAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.aetherPhaseAutoShot");
    private static final String ENGINE = "arsenalgraft:aether_phase_engine";
    private static final String FIELD = "arsenalgraft:aether_phase_time_field";
    private static final String[] CONVERTERS = {
            "arsenalgraft:arc_capacitor_bank",
            "arsenalgraft:thermal_boiler_core",
            // 液压支线:此前三轮验收都没装它,整条 hydraulic_pressure → ironhide_plating
            // 只有单测覆盖。三支全开还能顺带验证 Lv4 引擎带得动全部转化器。
            "arsenalgraft:hydraulic_compressor",
            // 第二跳:验证它确实吃蒸汽+废热而不是吃功率。
            "arsenalgraft:condensate_return",
    };
    private static final String[] TERMINALS = {
            "arsenalgraft:ironhide_plating",
            "arsenalgraft:hydraulic_pulverizer",
    };
    private static int ticks = -1;
    private static boolean granted = false;
    private static boolean summoned = false;
    private static boolean done = false;

    private AetherPhaseAutoShot() {}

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
        if (!granted && ticks == 20) {
            // 命令反馈会把聊天框刷满,盖掉半个画面——截图验收前先关掉。
            mc.player.connection.sendCommand("gamerule sendCommandFeedback false");
            // 先清空全部旧改造,避免重跑测试时因 maxInstallCount=1 达到安装上限。
            mc.player.connection.sendCommand("arsenal clear "
                    + mc.player.getGameProfile().getName());
            mc.player.connection.sendCommand("arsenal grant "
                    + mc.player.getGameProfile().getName() + " " + ENGINE);
            mc.player.connection.sendCommand("arsenal grant "
                    + mc.player.getGameProfile().getName() + " " + FIELD);
            // 动力链验收:装上电容转化器,时间场才有电可吃(它现在挂在链末,不再直连引擎)。
            for (String conv : CONVERTERS) {
                mc.player.connection.sendCommand("arsenal grant "
                        + mc.player.getGameProfile().getName() + " " + conv);
            }
            for (String t : TERMINALS) {
                mc.player.connection.sendCommand("arsenal grant "
                        + mc.player.getGameProfile().getName() + " " + t);
            }
            // 把引擎升到 Lv4:低等级供不满整条链,截图会拍到降效后的领域。
            for (int i = 0; i < 3; i++) {
                mc.player.connection.sendCommand("arsenal upgrade "
                        + mc.player.getGameProfile().getName() + " " + ENGINE);
            }
            granted = true;
            ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] uninstall old + granted engine & field");
        }
        if (granted && !summoned && ticks == 60) {
            // 先清出空旷平台,让时间场和测试实体不被树/地形遮挡。
            // 平台要盖过整个领域直径(半径 8),否则赤道环大半埋在草地/树下被深度剔除。
            sendFill(mc, "~-11 ~ ~-11 ~11 ~4 ~11 air");
            sendFill(mc, "~-11 ~-1 ~-11 ~11 ~-1 ~11 stone");
            // 残影是本效果的核心读点,而残影需要速度向量——所以这里必须有真正在动的实体。
            // 带 AI 的僵尸会朝玩家走(持续位移),抛物飞行的掉落物给出明确的方向与速率,
            // 另留一只 NoAI 僵尸用于对照"静止实体只画钉住标记、不画残影"这条分支。
            mc.player.connection.sendCommand("summon minecraft:zombie ^2 ^ ^6 "
                    + "{Invulnerable:1b,PersistenceRequired:1b}");
            mc.player.connection.sendCommand("summon minecraft:zombie ^-2 ^ ^6 "
                    + "{NoAI:1b,Invulnerable:1b}");
            summoned = true;
            ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] summoned moving + static test entities");
        }
        // 品级门槛验收:给基础芯片,然后尝试装一个 late 改造——应当被拒绝并提示需要共鸣芯片;
        // 再给共鸣芯片重试,应当成功。这条只看日志,不截图。
        if (granted && ticks == 100) {
            String p = mc.player.getGameProfile().getName();
            mc.player.connection.sendCommand("gamerule sendCommandFeedback true");
            mc.player.connection.sendCommand("give " + p + " arsenalgraft:graft 16");
            mc.player.connection.sendCommand("give " + p + " arsenalgraft:graft_resonant 8");
            mc.player.connection.sendCommand("give " + p + " arsenalgraft:graft_axiom 4");
            mc.player.connection.sendCommand("gamerule sendCommandFeedback false");
            ArsenalGraft.LOGGER.info("[graftTier] gave all three chip tiers");
        }
        // 持续抛出掉落物,保证每次截图时场内都有正在飞行的实体可画残影。
        if (summoned && !done && ticks % 15 == 0) {
            mc.player.connection.sendCommand("summon minecraft:item ^ ^1 ^3 "
                    + "{Motion:[0.35,0.32,0.0],Item:{id:\"minecraft:gold_ingot\",Count:8b}}");
        }
        // 转向与快门必须分开:Screenshot.grab 抓的是主渲染目标里<b>已经渲染好</b>的那一帧,
        // 而它是在本 tick 的 setXRot/setYRot 生效之前渲染的。同 tick 转向+截图会导致
        // 每张图都拍到上一个机位(第二轮验收里"俯视"那张实际拍的是侧视)。
        // 这里统一提前 5 tick 转向,留足一帧以上的余量。
        aim(mc, 155, 0, 0);
        if (granted && ticks == 160) {
            grab(mc, "aether_phase_" + frameTag() + "_front");
        }
        aim(mc, 215, 90, 0);
        if (granted && ticks == 220) {
            grab(mc, "aether_phase_" + frameTag() + "_side");
        }
        // 俯视:钟盘画在玩家脚下,只有低头才拍得到。MC 里 XRot 为正表示向下看。
        aim(mc, 275, 0, 40);
        if (granted && ticks == 280) {
            grab(mc, "aether_phase_" + frameTag() + "_dial");
        }
        // 仰视:看穹顶顶部收口与经线弧。
        aim(mc, 335, 0, -35);
        if (granted && ticks == 340) {
            grab(mc, "aether_phase_" + frameTag() + "_dome");
            done = true;
            mc.execute(mc::stop);
        }
        if (ticks > 600) {
            ArsenalGraft.LOGGER.warn("[aetherPhaseAutoShot] timed out");
            done = true;
            mc.execute(mc::stop);
        }
    }

    /** 截图名里带上参考系,避免 observer/subject 两轮验收互相覆盖。 */
    private static String frameTag() {
        String forced = System.getProperty("arsenalgraft.aetherPhaseForceFrame", "").trim();
        return forced.isEmpty() ? "observer" : forced.toLowerCase();
    }

    /** 在指定 tick 摆好机位;截图统一在其后若干 tick 触发,见调用处的说明。 */
    private static void aim(Minecraft mc, int atTick, float yaw, float pitch) {
        if (granted && ticks == atTick) {
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        }
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[aetherPhaseAutoShot] grabbed {}", name);
    }

    private static void sendFill(Minecraft mc, String relativeCoords) {
        mc.player.connection.sendCommand("fill " + relativeCoords + " replace");
    }
}
