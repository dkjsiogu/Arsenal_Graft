package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualState;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 生存链抽查:在干净锚点验证软数值三段合同——无祭坛启动被拒、裸祭坛按衰减曲线运行、
 * 补满外设后恢复历史平衡值。{@code -Darsenalgraft.riftSurvivalShot=true} 激活,结束自动退出。
 * 场景用命令搭建(每 5 tick 一条,见 memory 踩坑清单);断言读客户端同步态(每 10 tick 同步)。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftSurvivalAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.riftSurvivalShot");
    // 祭坛锚点(远离 devworld 常用验收区,避免残留结构污染)
    private static final int AX = 200;
    private static final int AY = 96;
    private static final int AZ = 200;
    private static int ticks = -1;
    private static boolean done = false;
    private static boolean bareChecked = false;
    private static boolean rejectionChecked = false;
    private static int bareReadyTick = -1;

    private RiftSurvivalAutoShot() {}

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
        if (ticks > 1800) {
            fail(mc, "阶段超时：bareChecked=" + bareChecked
                    + ", phase=" + ClientRiftRitualState.current().phase());
            return;
        }

        // —— 场景搭建:玩家站在祭坛 -Z 侧 16 格处(findAltar 半径内)——
        // devworld 跨运行持久化:先把锚区清成空气(清掉上一轮残留的祭坛/外设),再铺地板。
        // tp 后留足区块加载余量再做世界编辑(过早会静默漏格,见 memory 踩坑清单)。
        if (ticks == 30) send(mc, String.format("tp @s %d %d %d", AX, AY, AZ - 16));
        if (ticks == 55) send(mc, "gamemode creative @s");
        if (ticks == 70) send(mc, String.format("fill %d %d %d %d %d %d minecraft:air",
                AX - 5, AY - 1, AZ - 5, AX + 5, AY + 3, AZ + 5));
        if (ticks == 78) send(mc, String.format("fill %d %d %d %d %d %d minecraft:stone",
                AX - 3, AY - 1, AZ - 19, AX + 5, AY - 1, AZ + 5));
        if (ticks == 86) send(mc, String.format("fill %d %d %d %d %d %d minecraft:stone",
                AX - 2, AY - 1, AZ - 2, AX + 2, AY - 1, AZ + 2));

        // —— 阶段 1:无祭坛启动必须被拒 ——
        if (ticks == 95) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
        }
        if (ticks == 125 && !rejectionChecked) {
            RiftRitualState state = ClientRiftRitualState.current();
            if (state.phase() != RiftRitualPhase.INACTIVE) {
                fail(mc, "no-altar start was not rejected, phase=" + state.phase());
                return;
            }
            rejectionChecked = true;
            AutoShotSupport.check("riftSurvivalShot", "no_altar_rejected", true, "无祭坛保持 INACTIVE");
            ArsenalGraft.LOGGER.info("[riftSurvivalShot] verified no-altar start rejection");
        }

        // —— 阶段 2:裸祭坛,软数值衰减 ——
        if (ticks == 130) send(mc, String.format("setblock %d %d %d arsenalgraft:rift_mechanical_altar", AX, AY, AZ));
        if (ticks == 140) {
            PacketDistributor.sendToServer(new RiftRitualActionPacket(
                    RiftRitualActionPacket.Action.START_MECHANICAL));
        }
        // 客户端 tick 不能作为服务端预热完成的时钟，等待实际同步的 RUNNING。
        if (ticks >= 235 && !bareChecked) {
            RiftRitualState state = ClientRiftRitualState.current();
            if (state.phase() == RiftRitualPhase.PRIMING || state.phase() == RiftRitualPhase.INACTIVE) return;
            if (state.phase() != RiftRitualPhase.RUNNING) {
                fail(mc, "bare altar ritual not RUNNING, phase=" + state.phase());
                return;
            }
            if (state.structure().connectedNodes() != 0) {
                fail(mc, "expected bare structure, nodes=" + state.structure().connectedNodes());
                return;
            }
            if (state.extractionRate() > 0.25F) {
                fail(mc, "bare extraction not dampened: " + state.extractionRate());
                return;
            }
            if (state.backlashThreat() < 4) {
                fail(mc, "bare threat not amplified: " + state.backlashThreat());
                return;
            }
            bareChecked = true;
            bareReadyTick = ticks;
            AutoShotSupport.check("riftSurvivalShot", "bare_altar_tuning", true,
                    "nodes=0, extraction=" + state.extractionRate() + ", threat=" + state.backlashThreat());
            grab(mc, "rift_survival_bare");
            ArsenalGraft.LOGGER.info("[riftSurvivalShot] verified bare-altar soft tuning extraction={} threat={}",
                    state.extractionRate(), state.backlashThreat());
        }

        // —— 阶段 3:补满外设(位点=RiftRitualStructureScanner OFFSETS),数值恢复现状 ——
        if (!bareChecked) return;
        int fullTicks = ticks - bareReadyTick;
        if (fullTicks == 50) send(mc, sb(2, 0, "rift_vessel"));
        if (fullTicks == 55) send(mc, sb(1, 0, "rift_pipeline_node"));
        if (fullTicks == 60) send(mc, sb(-1, 0, "rift_pipeline_node"));
        if (fullTicks == 65) send(mc, sb(0, 1, "rift_pipeline_node"));
        if (fullTicks == 70) send(mc, sb(0, -1, "rift_pipeline_node"));
        if (fullTicks == 35) send(mc, sb(2, 2, "rift_boundary_pylon"));
        if (fullTicks == 40) send(mc, sb(2, -2, "rift_boundary_pylon"));
        if (fullTicks == 45) send(mc, sb(-2, 2, "rift_boundary_pylon"));
        if (fullTicks == 10) send(mc, sb(-2, -2, "rift_boundary_pylon"));
        if (fullTicks == 15) send(mc, sb(0, 3, "rift_host_deployment_node"));
        if (fullTicks == 20) send(mc, sb(0, -3, "rift_host_deployment_node"));
        if (fullTicks == 25) send(mc, String.format("setblock %d %d %d arsenalgraft:rift_maintenance_table",
                AX - 3, AY, AZ + 1));
        if (fullTicks == 30) send(mc, sb(4, 0, "rift_stabilizer_node"));

        if (fullTicks >= 125) {
            RiftRitualState state = ClientRiftRitualState.current();
            // 断言软数值合同(节点计数与系数),不断言 footprint——仪式的方块抽取会真实
            // 侵蚀祭坛地基("产出=维度所失"),completeStronghold 的地基要求在运行中会
            // 被玩法本身破坏,那是镇守维护玩法,不是本验证的对象。
            if (state.structure().connectedNodes() != 13) {
                if (fullTicks < 300) return;
                fail(mc, "expected 13 peripheral nodes, got " + state.structure().connectedNodes());
                return;
            }
            if (state.structure().extractionMultiplier() < 0.999F
                    || state.structure().threatMultiplier() > 1.001F) {
                fail(mc, "full-structure multipliers not restored: extraction="
                        + state.structure().extractionMultiplier()
                        + " threat=" + state.structure().threatMultiplier());
                return;
            }
            if (state.extractionRate() < 0.38F) {
                fail(mc, "full extraction not restored: " + state.extractionRate());
                return;
            }
            if (state.backlashThreat() > 6) {
                fail(mc, "full threat not restored: " + state.backlashThreat());
                return;
            }
            grab(mc, "rift_survival_full");
            ArsenalGraft.LOGGER.info("[riftSurvivalShot] verified full-structure restoration extraction={} threat={}",
                    state.extractionRate(), state.backlashThreat());
            ArsenalGraft.LOGGER.info("[riftSurvivalShot] all survival-tuning checks passed");
            AutoShotSupport.check("riftSurvivalShot", "full_structure_tuning", true,
                    "nodes=13, extraction=" + state.extractionRate() + ", threat=" + state.backlashThreat());
            done = true;
            AutoShotSupport.complete(mc, "riftSurvivalShot", "命令搭建场地的生存结构门槛：无祭坛拒绝、裸祭坛衰减、13节点恢复");
            mc.execute(mc::stop);
        }
    }

    private static String sb(int dx, int dz, String block) {
        return String.format("setblock %d %d %d arsenalgraft:%s", AX + dx, AY, AZ + dz, block);
    }

    private static void send(Minecraft mc, String command) {
        AutoShotSupport.sendCommand(mc, command);
    }

    private static void fail(Minecraft mc, String reason) {
        AutoShotSupport.fail(mc, "riftSurvivalShot", reason, () -> {
            done = true;
            mc.execute(mc::stop);
        });
    }

    private static void grab(Minecraft mc, String name) {
        AutoShotSupport.grab(mc, "riftSurvivalShot", name);
    }
}
