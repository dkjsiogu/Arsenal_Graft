package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.guidance.ArsenalGuidanceToast;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 单人体验缺陷（欠账 B4）的实机复核：失败提示重复堆叠、重开后入门引导回退、
 * 治疗光点第一人称近处遮挡。
 *
 * <p>三条都要「当场有牙」：每条断言都能被对应的一处人为改坏判红（见本轮证据目录的
 * mutation 运行）。判定口径分别是——连点两次同一个缺料报价只收一条多行报告；
 * 引导推进到第 N 个目标后真实保存重开仍停在第 N 个、且第一句引导不退回第 0 个；
 * 治疗帧相对受伤前那一帧在视野中部新增的亮像素占比。</p>
 *
 * <p>存档 {@code r7-experience} 由本场景自建、随后真实保存并重开；跑前必须移走，
 * 否则上一轮的库存与已装改造会让「空背包缺料」与「引导停在第 N 个」两个前提失真。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ExperienceDefectsAutoShot {
    private static final String PREFIX = "r7Shot";
    private static final String WORLD = "r7-experience";
    /** 报价里既有材料缺口也有芯片缺口，缺料报告因此是多行块——连点才会堆叠。 */
    private static final ResourceLocation TEMPLATE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "ironhide_plating");
    private static final ResourceLocation HEALING_ORGAN =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "cellular_reconstruction");
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.r7Shot");
    private static final int LIMIT = 12000;
    /** 重开后连续采样多少 tick，抓「引导闪回第 0 个目标」这种一拍即过的读数。 */
    private static final int REPLAY_WINDOW_TICKS = 200;
    /**
     * 治疗取样几次。光点绕玩家撒成一圈，某一拍只有朝向镜头的那几个在画面里，
     * 所以单帧会漏；每次治疗都是新的圈相位，取多次的最大值才是「最糊的那一拍」。
     */
    private static final int HEAL_SAMPLES = 8;
    /** 取样时的俯角：把脚下那一圈光点都收进视野。 */
    private static final float HEAL_PITCH = 55.0F;
    /**
     * 治疗光点最多允许盖住视野采样区的百分比。
     *
     * <p>口径是「可辨亮度」的面积：治疗帧相对受伤前那一帧、RGB 合计升高超过 24
     * （约合每通道 +8）的像素占采样区比例，取 8 次治疗相位里最大的那一拍。
     * 光点在镜头前 0.36 格、投影成一块几百像素见方的光斑，糊住视野时这个比例会跳到
     * 0.3％ 以上；没有光点时同一口径只剩贴图动画级别的噪声（实测 ≤0.03％）。</p>
     */
    private static final double COVERED_PERCENT = 0.1;
    /** 判定「这一像素被光点盖住了」的最小增亮幅度：RGB 合计 +24，约合每通道 +8。 */
    private static final int VISIBLE_DELTA = 24;
    /** 采样区：画面中部，避开地平线以上的天空与四周 HUD；测量时 HUD 另已被隐藏。 */
    private static final int REGION_X0 = 25;
    private static final int REGION_X1 = 75;
    private static final int REGION_Y0 = 30;
    private static final int REGION_Y1 = 80;
    private static final String REFERENCE_FRAME = "r71_before_healing";

    private static final List<String> RECEIVED = new ArrayList<>();

    private static int ticks;
    private static int phase;
    private static int next;
    private static int deadline;
    private static int enterTick = -1;
    private static int windowTicks;
    private static int minAfterReopen = Integer.MAX_VALUE;
    private static int healBursts;
    private static int lastHealth = -1;
    private static long brightBefore = -1;
    private static long brightDuring = -1;
    private static double floodedPercent = -1;
    private static long coveredPixels = -1;
    private static int peakDelta = -1;
    private static String firstTitleAfterReopen = "";
    private static String reopenToastTitle = "";
    private static final List<String> FLOOD_READINGS = new ArrayList<>();
    private static final List<String> HEAL_FRAMES = new ArrayList<>();
    private static int objectiveBefore = -1;
    private static int toastShotAt = -1;
    private static boolean toastShotDone;
    private static boolean requested;
    private static boolean reopening;
    private static boolean sampling;
    private static boolean revertedToFirstChip;
    private static boolean sawReopenToast;
    private static boolean done;
    private static boolean pendingServer;

    private ExperienceDefectsAutoShot() {}

    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (ENABLED && !done) {
            RECEIVED.add(event.getMessage().getString());
        }
    }

    /**
     * 采样在 tick 的头尾各做一次：引导的就绪与整表重算都发生在同一 tick 的别处，
     * 只取一个时点会漏掉「重开首帧闪回第 0 个目标」这一拍。
     */
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        if (ENABLED && !done && sampling) sampleGuidance();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > LIMIT) throw new IllegalStateException("体验缺陷验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                RECEIVED.clear();
                lastHealth = -1;
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "存档 " + WORLD + " 未能重开"));
                    return;
                }
                if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true;
                    AutoShotSupport.configureGuiScale(mc);
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (pendingServer) return;
            if (sampling) {
                sampleGuidance();
                if (toastShotAt > 0 && !toastShotDone && ticks >= toastShotAt) {
                    toastShotDone = true;
                    AutoShotSupport.grab(mc, PREFIX, "r72_reopen_toast");
                }
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> enterWorld(mc);
                case 1 -> secondRefusalClick(mc);
                case 2 -> collectRefusal(mc);
                case 3 -> waitForObjectiveTwo(mc);
                case 4 -> saveAndReopen(mc);
                case 5 -> sampleAfterReopen(mc);
                case 6 -> prepareHealingShot(mc);
                case 7 -> referenceFrameAndDamage(mc);
                case 8 -> awaitHealBurst(mc);
                case 9 -> healingFrame(mc);
                case 10 -> finish(mc);
                default -> throw new IllegalStateException("非法阶段 " + phase);
            }
        } catch (RuntimeException failure) {
            fail(mc, String.valueOf(failure.getMessage()));
        }
    }

    private static void enterWorld(Minecraft mc) {
        if (enterTick < 0) {
            enterTick = ticks;
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(6);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            AutoShotSupport.sendCommand(mc, "gamemode survival");
        }
        if (ticks - enterTick > 400) throw new IllegalStateException("进世界 400 tick 仍未切到生存");
        if (mc.player.isCreative()) return;
        AutoShotSupport.check(PREFIX, "r70_survival_empty_handed",
                !mc.player.isCreative() && emptySlots(mc) == mc.player.getInventory().getContainerSize(),
                "缺料前提成立：生存模式，背包空槽 " + emptySlots(mc) + "／"
                        + mc.player.getInventory().getContainerSize());
        AutoShotSupport.check(PREFIX, "r70_first_person_camera",
                mc.options.getCameraType().isFirstPerson(),
                "全程第一人称机位：" + mc.options.getCameraType());
        mc.gui.getChat().clearMessages(true);
        RECEIVED.clear();
        PacketDistributor.sendToServer(ModificationActionPacket.install(TEMPLATE));
        next = ticks + 10;
        phase = 1;
    }

    private static void secondRefusalClick(Minecraft mc) {
        PacketDistributor.sendToServer(ModificationActionPacket.install(TEMPLATE));
        next = ticks + 40;
        phase = 2;
    }

    private static void collectRefusal(Minecraft mc) {
        checkRefusalNotStacked();
        AutoShotSupport.grab(mc, PREFIX, "r73_refusal_chat");
        AutoShotSupport.sendCommand(mc, "arsenal grant " + mc.player.getGameProfile().getName()
                + " " + HEALING_ORGAN);
        deadline = ticks + 2400;
        next = ticks + 40;
        phase = 3;
    }

    private static void waitForObjectiveTwo(Minecraft mc) {
        if (!GuidedObjectives.ready()) {
            if (ticks > deadline) throw new IllegalStateException("授予治疗改造后引导仍未就绪");
            return;
        }
        objectiveBefore = GuidedObjectives.currentObjective();
        if (objectiveBefore != 2) {
            if (ticks > deadline) throw new IllegalStateException(
                    "引导没有推进到第 2 个目标，实际 " + objectiveBefore);
            return;
        }
        AutoShotSupport.check(PREFIX, "r72_objective_before_save_names_step",
                GuidedObjectives.currentTitle().equals(objectiveTitle(2)),
                "存档前引导停在第 " + objectiveBefore + " 个目标：" + GuidedObjectives.currentTitle());
        AutoShotSupport.grab(mc, PREFIX, "r72_objective_before_save");
        AutoShotSupport.check(PREFIX, "r72_objective_before_save", objectiveBefore == 2,
                "已装 1 件改造，引导推进到第 " + objectiveBefore + " 个目标（不是第 0 个）");
        reopening = true;
        next = ticks + 40;
        phase = 4;
    }

    private static void saveAndReopen(Minecraft mc) {
        phase = 5;
        windowTicks = 0;
        minAfterReopen = Integer.MAX_VALUE;
        sampling = true;
        mc.level.disconnect();
        mc.disconnect(new TitleScreen());
    }

    private static void sampleAfterReopen(Minecraft mc) {
        windowTicks++;
        if (windowTicks < REPLAY_WINDOW_TICKS) return;
        sampling = false;
        checkReopenKeepsObjective(mc);
        deadline = ticks + 900;
        phase = 6;
    }

    private static void prepareHealingShot(Minecraft mc) {
        if (mc.player.getHealth() < mc.player.getMaxHealth()) {
            if (ticks > deadline) throw new IllegalStateException("重开后生命未回满");
            return;
        }
        AutoShotSupport.check(PREFIX, "r71_healing_organ_present",
                healingOrganInstalled(mc),
                "治疗类改造在位且启用，才谈得上「治疗光点」：" + HEALING_ORGAN.getPath());
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.hideGui = true;
        mc.options.particles().set(ParticleStatus.ALL);
        mc.player.setXRot(HEAL_PITCH);
        AutoShotSupport.check(PREFIX, "r71_particle_effects_enabled",
                mc.options.particles().get() == ParticleStatus.ALL,
                "粒子设置拉满（本机 options.txt 是 MINIMAL，会让整个像素量测空跑）："
                        + mc.options.particles().get());
        healBursts = 0;
        FLOOD_READINGS.clear();
        HEAL_FRAMES.clear();
        next = ticks + 30;
        phase = 7;
    }

    private static void referenceFrameAndDamage(Minecraft mc) {
        AutoShotSupport.grab(mc, PREFIX, REFERENCE_FRAME);
        damage(mc);
    }

    private static void awaitHealBurst(Minecraft mc) {
        int health = Math.round(mc.player.getHealth());
        if (health > lastHealth) {
            healBursts++;
            next = ticks + 2;
            phase = 9;
            return;
        }
        lastHealth = health;
        if (ticks > deadline) throw new IllegalStateException(
                "受伤后未见治疗，生命停在 " + health + "／" + mc.player.getMaxHealth());
    }

    private static void healingFrame(Minecraft mc) {
        String frame = "r71_during_healing_" + healBursts;
        AutoShotSupport.grab(mc, PREFIX, frame);
        HEAL_FRAMES.add(frame);
        if (healBursts < HEAL_SAMPLES) {
            damage(mc);
            return;
        }
        phase = 10;
        next = ticks + 60;
    }

    private static void finish(Minecraft mc) {
        for (String frame : HEAL_FRAMES) {
            measureFrame(mc, frame);
        }
        checkHealingFrames(mc);
        AutoShotSupport.complete(mc, PREFIX,
                "连点两次同一缺料报价只收一条多行报告、真实保存重开后引导仍停在第 " + objectiveBefore
                        + " 个目标、第一人称近处没有治疗光点糊住视野；截图逐张另看");
        done = true;
        mc.execute(mc::stop);
    }

    /** 连点两次同一个报价：缺料报告只该来一条，而且它本身是多行块。 */
    private static void checkRefusalNotStacked() {
        String header = text("message.arsenalgraft.missing_template_requirements");
        List<String> reports = RECEIVED.stream().filter(line -> line.contains(header)).toList();
        AutoShotSupport.check(PREFIX, "r73_refusal_first_report_arrives",
                reports.size() >= 1, "第一次缺料失败给出可读理由，聊天收到 " + reports.size() + " 条");
        AutoShotSupport.check(PREFIX, "r73_refusal_is_multiline_block",
                reports.size() >= 1 && reports.get(0).split("\n").length >= 3,
                "这条理由是多行块（标题＋逐条明细），连点才会堆叠："
                        + (reports.isEmpty() ? "无" : reports.get(0).replace("\n", " | ")));
        AutoShotSupport.check(PREFIX, "r73_second_identical_refusal_not_stacked",
                reports.size() == 1,
                "材料没有任何变化时连点两次，同一段提示只出现一次，实际收到 " + reports.size()
                        + " 条（重复 " + Math.max(0, reports.size() - 1) + " 条）");
    }

    /** 重开后引导必须停在保存前的第 N 个目标，且采样期内一次都没有闪回第 0 个。 */
    private static void checkReopenKeepsObjective(Minecraft mc) {
        AutoShotSupport.check(PREFIX, "r72_objective_after_reopen_stays",
                GuidedObjectives.currentObjective() == objectiveBefore,
                "重开后引导仍停在第 " + GuidedObjectives.currentObjective() + " 个目标（保存前第 "
                        + objectiveBefore + " 个）：" + GuidedObjectives.currentTitle());
        AutoShotSupport.check(PREFIX, "r72_no_revert_to_first_chip",
                !revertedToFirstChip && minAfterReopen == objectiveBefore,
                "重开后连续采样 " + windowTicks + " tick（头尾各一次读数），引导最低只到第 " + minAfterReopen
                        + " 个目标，从未回退到第 0 个「" + objectiveTitle(0) + "」");
        AutoShotSupport.check(PREFIX, "r72_reopen_toast_names_step",
                sawReopenToast && reopenToastTitle.equals(objectiveTitle(objectiveBefore)),
                "重开后的第一句引导点名第 " + objectiveBefore + " 个目标，实际："
                        + (sawReopenToast ? reopenToastTitle : "（采样期内没有出现引导提示）"));
        AutoShotSupport.check(PREFIX, "r72_reopen_title_names_step",
                GuidedObjectives.currentTitle().equals(objectiveTitle(objectiveBefore)),
                "重开首帧的下一步是：" + firstTitleAfterReopen);
        AutoShotSupport.grab(mc, PREFIX, "r72_objective_after_reopen");
    }

    /** 治疗光点是否在第一人称近处糊住视野：取各次治疗帧里最糊的那一拍与参考帧比。 */
    private static void checkHealingFrames(Minecraft mc) {
        AutoShotSupport.check(PREFIX, "r71_healing_actually_fired_first_person",
                healBursts >= 1 && mc.options.getCameraType().isFirstPerson(),
                "第一人称下真实治疗已发生 " + healBursts + " 次且量测时 GUI 已隐藏，像素断言不是空跑");
        AutoShotSupport.check(PREFIX, "r71_near_light_samples_cover_ring",
                FLOOD_READINGS.size() == HEAL_SAMPLES,
                "光点绕玩家成圈，单帧会漏；已取 " + FLOOD_READINGS.size() + "／" + HEAL_SAMPLES
                        + " 次治疗的相位，判定取其中最糊的一拍");
        AutoShotSupport.check(PREFIX, "r71_near_light_area_not_flooded",
                floodedPercent >= 0 && floodedPercent <= COVERED_PERCENT,
                "治疗帧相对受伤前那一帧，视野中部（横向 " + REGION_X0 + "–" + REGION_X1
                        + "％、纵向 " + REGION_Y0 + "–" + REGION_Y1 + "％）被治疗光点盖住的面积最多 "
                        + String.format(Locale.ROOT, "%.4f", floodedPercent) + "％"
                        + "（最糊那帧可辨增亮 " + coveredPixels + " 像素、峰值增亮 " + peakDelta
                        + "／765、亮像素 " + brightBefore + "→" + brightDuring
                        + "，上限 " + COVERED_PERCENT + "％）：近处光点没有糊住视野；逐帧读数 "
                        + FLOOD_READINGS);
    }

    private static void measureFrame(Minecraft mc, String frame) {
        Path reference = framePath(mc, REFERENCE_FRAME);
        Path sample = framePath(mc, frame);
        if (!Files.isRegularFile(reference) || !Files.isRegularFile(sample)) {
            FLOOD_READINGS.add(frame + "=未落盘");
            return;
        }
        try {
            double[] reading = coveredReading(reference, sample);
            double percent = reading[0];
            FLOOD_READINGS.add(frame + "=" + String.format(Locale.ROOT, "%.4f", percent) + "％");
            if (percent > floodedPercent) {
                floodedPercent = percent;
                coveredPixels = (long) reading[1];
                peakDelta = (int) reading[2];
                brightBefore = (long) reading[3];
                brightDuring = (long) reading[4];
            }
        } catch (Exception failure) {
            FLOOD_READINGS.add(frame + "=读帧失败");
        }
    }

    /** 采样引导状态：目标序号、标题、以及屏幕上那条引导提示点名的是不是第 0 个目标。 */
    private static void sampleGuidance() {
        if (!GuidedObjectives.ready()) return;
        int index = GuidedObjectives.currentObjective();
        minAfterReopen = Math.min(minAfterReopen, index);
        if (index == 0) revertedToFirstChip = true;
        if (firstTitleAfterReopen.isEmpty()) firstTitleAfterReopen = GuidedObjectives.currentTitle();
        ArsenalGuidanceToast toast = Minecraft.getInstance().getToasts()
                .getToast(ArsenalGuidanceToast.class, Toast.NO_TOKEN);
        if (toast == null) return;
        sawReopenToast = true;
        if (toastShotAt < 0) toastShotAt = ticks + 40;
        if (reopenToastTitle.isEmpty()) reopenToastTitle = toast.title().getString();
        if (reopenToastTitle.equals(objectiveTitle(0))) revertedToFirstChip = true;
    }

    /**
     * 两帧之间「被光点盖住」的面积比。
     *
     * <p>量测期间相机停在同一机位、玩家不动、GUI 已隐藏，所以地形像素在两帧里逐点相同；
     * 差分只会留下治疗本身带来的增亮。参考帧取受伤前，治疗帧取每次生命回升后 2 tick
     * （原版粒子存活 60 tick 量级，此时刚生成）。判定只数「变亮且幅度可辨」的像素：
     * 一个贴在镜头前 0.36 格的发光点投影成几百像素见方的光斑，峰值增亮约 30／通道。</p>
     */
    private static double[] coveredReading(Path reference, Path healing) throws Exception {
        BufferedImage before = ImageIO.read(reference.toFile());
        BufferedImage during = ImageIO.read(healing.toFile());
        if (before == null || during == null || before.getWidth() != during.getWidth()
                || before.getHeight() != during.getHeight()) {
            return new double[] {-1, 0, 0, 0, 0};
        }
        int x0 = before.getWidth() * REGION_X0 / 100;
        int x1 = before.getWidth() * REGION_X1 / 100;
        int y0 = before.getHeight() * REGION_Y0 / 100;
        int y1 = before.getHeight() * REGION_Y1 / 100;
        long covered = 0;
        long brightInReference = 0;
        long brightInHealing = 0;
        int peak = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (bright(before, x, y)) brightInReference++;
                if (bright(during, x, y)) brightInHealing++;
                int delta = delta(before, x, y, during, x, y);
                if (delta > VISIBLE_DELTA) covered++;
                peak = Math.max(peak, delta);
            }
        }
        double area = (double) (x1 - x0) * (y1 - y0);
        return new double[] {100.0 * covered / area, covered, peak, brightInReference, brightInHealing};
    }

    private static int delta(BufferedImage before, int x, int y, BufferedImage during, int u, int v) {
        int a = before.getRGB(x, y);
        int b = during.getRGB(u, v);
        return ((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)
                + ((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)
                + (b & 0xFF) - (a & 0xFF);
    }

    private static boolean bright(BufferedImage image, int x, int y) {
        int rgb = image.getRGB(x, y);
        return ((rgb >> 16) & 0xFF) >= 200 && ((rgb >> 8) & 0xFF) >= 200 && (rgb & 0xFF) >= 200;
    }

    private static Path framePath(Minecraft mc, String name) {
        return mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
    }

    private static boolean healingOrganInstalled(Minecraft mc) {
        for (var modification : mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .getAllModifications()) {
            if (modification.isActive() && HEALING_ORGAN.equals(modification.getTemplateId())) {
                return true;
            }
        }
        return false;
    }

    private static int emptySlots(Minecraft mc) {
        int empty = 0;
        for (int slot = 0; slot < mc.player.getInventory().getContainerSize(); slot++) {
            if (mc.player.getInventory().getItem(slot).isEmpty()) empty++;
        }
        return empty;
    }

    private static void damage(Minecraft mc) {
        pendingServer = true;
        AutoShotSupport.runOnServer(mc, player -> {
            GeneticComponent organ = GeneticRuntime.component(player, GeneticComponent.Kind.RECONSTRUCTION);
            if (organ == null) return "治疗改造未生效，无法触发病灶";
            player.setHealth(Math.max(1.0F, player.getMaxHealth() * 0.35F));
            return null;
        }).whenComplete((result, failure) -> mc.execute(() -> {
            pendingServer = false;
            if (failure != null || result != null) {
                fail(mc, failure != null ? String.valueOf(failure) : result);
                return;
            }
            lastHealth = Math.round(mc.player.getHealth());
            deadline = ticks + 600;
            phase = 8;
        }));
    }

    private static String objectiveTitle(int index) {
        return Component.translatable("objective.arsenalgraft." + index + ".title").getString();
    }

    private static String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private static void fail(Minecraft mc, String reason) {
        AutoShotSupport.fail(mc, PREFIX, reason, () -> {
            done = true;
            mc.execute(mc::stop);
        });
    }
}
