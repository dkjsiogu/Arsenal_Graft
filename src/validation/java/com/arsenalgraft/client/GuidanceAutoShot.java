package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.GuidanceSidebar;
import com.arsenalgraft.client.gui.OpeningJourneyScreen;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.client.guidance.ArsenalGuidanceToast;
import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.integration.spell.IronsManaBarCompat;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 单人入门引导与信息闭环的实机验收：空背包新世界进世界后多久出现第一个模组指引、
 * 终端引导面板是否给出「下一步＋采集指引」、缺料被拒时是否给出可读理由，
 * 以及「材料齐全时不误报」的负向对照。
 *
 * <p>存档 {@code guidance-world} 由本场景自建（创造开局后立刻切生存），跑前必须移走，
 * 否则上一轮的库存会让「空背包」这个前提失效。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class GuidanceAutoShot {
    private static final String PREFIX = "guidanceShot";
    private static final String WORLD = "guidance-world";
    /** 4 铁锭 + 2 基础芯片，报价里既有材料缺口也有芯片缺口，正好覆盖两类理由。 */
    private static final ResourceLocation TEMPLATE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "ironhide_plating");
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.guidanceShot");
    private static final int LIMIT = 12000;

    private static final List<String> RECEIVED = new ArrayList<>();

    private static int ticks;
    private static int phase;
    private static int next;
    private static int deadline;
    private static int enterTick = -1;
    private static int guidanceTick = -1;
    private static boolean requested;
    private static boolean done;
    private static String missingReason = "";

    private GuidanceAutoShot() {}

    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (ENABLED && !done) {
            RECEIVED.add(event.getMessage().getString());
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (ticks > LIMIT) throw new IllegalStateException("引导验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                RECEIVED.clear();
                enterTick = -1;
                guidanceTick = -1;
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) {
                    if (Boolean.getBoolean("arsenalgraft.openingChinese") &&
                            !"zh_cn".equals(mc.getLanguageManager().getSelected())) {
                        mc.getLanguageManager().setSelected("zh_cn");
                        mc.options.languageCode = "zh_cn";
                        mc.reloadResourcePacks();
                        return;
                    }
                    requested = true;
                    AutoShotSupport.configureGuiScale(mc);
                    AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (enterTick < 0) {
                enterTick = ticks;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(6);
                AutoShotSupport.sendCommand(mc, "gamemode survival");
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    // 读数取"玩家真能看见指引"的那一刻：引导就绪、且画面已经交回玩家。
                    if (!GuidedObjectives.ready() || mc.screen != null) {
                        if (ticks - enterTick > 600) throw new IllegalStateException("进世界 600 tick 仍未出现模组引导");
                        return;
                    }
                    guidanceTick = ticks;
                    int latency = guidanceTick - enterTick;
                    AutoShotSupport.check(PREFIX, "first_guidance_latency_ticks", latency >= 0 && latency <= 600,
                            "空背包新世界进世界后 " + latency + " tick 出现第一个模组指引（"
                                    + String.format(java.util.Locale.ROOT, "%.2f", latency / 20.0) + " 秒）");
                    AutoShotSupport.check(PREFIX, "first_objective_is_opening_step",
                            GuidedObjectives.currentObjective() == 0,
                            "首个指引指向开局第一步，实际为 " + GuidedObjectives.currentObjective()
                                    + "：" + GuidedObjectives.currentTitle());
                    // toast 用真实时间滑入（600ms），10 tick 时还只露出一条边，等它完全展开再截。
                    next = ticks + 40;
                    phase = 1;
                }
                case 1 -> {
                    AutoShotSupport.check(PREFIX, "opening_toast_queued",
                            mc.getToasts().getToast(ArsenalGuidanceToast.class, Toast.NO_TOKEN) != null,
                            "开局第一个目标以 toast 推给玩家，而不是等他做完才弹：" + GuidedObjectives.currentTitle());
                    AutoShotSupport.check(PREFIX, "mana_bar_clears_vitals",
                            !IronsManaBarCompat.overlapsVitals(),
                            "Iron's 法力条不再压住自绘饥饿段（已让位=" + IronsManaBarCompat.relocated() + "）");
                    Component opening = Component.translatable("toast.arsenalgraft.opening.body");
                    int innerW = ArsenalGuidanceToast.WIDTH - ArsenalGuidanceToast.PADDING * 2;
                    int bodyLines = Math.max(mc.font.split(opening, innerW).size(),
                            mc.font.split(Component.translatable("toast.arsenalgraft.opening.next"), innerW).size());
                    AutoShotSupport.check(PREFIX, "opening_toast_body_fits",
                            bodyLines <= ArsenalGuidanceToast.bodyLineCapacity(),
                            "开局提示正文 " + bodyLines + " 行／画得下 " + ArsenalGuidanceToast.bodyLineCapacity()
                                    + " 行（宽 " + mc.font.width(opening) + "px，每行 " + innerW + "px），"
                                    + "不会被截在半句话上：" + opening.getString());
                    AutoShotSupport.grab(mc, PREFIX, "guidance_opening_toast");
                    mc.setScreen(null);
                    KeyMapping.click(ArsenalKeyBindings.OPEN_MODIFICATIONS.getKey());
                    next = ticks + 10;
                    phase = 2;
                }
                case 2 -> {
                    if (!(mc.screen instanceof ArsenalTerminalScreen terminal)) {
                        if (ticks - next > 100) throw new IllegalStateException("J 键没有打开改造终端");
                        return;
                    }
                    checkSidebar(mc, terminal);
                    AutoShotSupport.grab(mc, PREFIX, "guidance_terminal_sidebar");
                    click(mc, "opening.arsenalgraft.title");
                    next = ticks + 10;
                    phase = 21;
                }
                case 21 -> {
                    AutoShotSupport.check(PREFIX, "opening_recipe_book", mc.screen instanceof OpeningJourneyScreen,
                            "S1 opens via the terminal header");
                    AutoShotSupport.grab(mc, PREFIX, "guidance_s1_recipes");
                    click(mc, "opening.arsenalgraft.page.start");
                    next = ticks + 8;
                    phase = 22;
                }
                case 22 -> {
                    AutoShotSupport.grab(mc, PREFIX, "guidance_s1_start");
                    click(mc, "opening.arsenalgraft.page.field");
                    next = ticks + 8;
                    phase = 23;
                }
                case 23 -> {
                    AutoShotSupport.grab(mc, PREFIX, "guidance_s1_field");
                    click(mc, "opening.arsenalgraft.page.return");
                    next = ticks + 8;
                    phase = 24;
                }
                case 24 -> {
                    AutoShotSupport.grab(mc, PREFIX, "guidance_s1_reinvest");
                    mc.setScreen(null);
                    // 清空聊天再提交，截图上就只剩这一条理由，旧文案对照看得干净。
                    mc.gui.getChat().clearMessages(true);
                    RECEIVED.clear();
                    PacketDistributor.sendToServer(ModificationActionPacket.install(TEMPLATE));
                    next = ticks + 25;
                    phase = 3;
                }
                case 3 -> {
                    missingReason = RECEIVED.isEmpty() ? "" : RECEIVED.get(RECEIVED.size() - 1);
                    checkMissingReason();
                    AutoShotSupport.grab(mc, PREFIX, "guidance_missing_reason");
                    AutoShotSupport.sendCommand(mc, "give " + mc.player.getGameProfile().getName()
                            + " minecraft:iron_ingot 4");
                    next = ticks + 5;
                    phase = 4;
                }
                case 4 -> {
                    AutoShotSupport.sendCommand(mc, "give " + mc.player.getGameProfile().getName()
                            + " arsenalgraft:graft 2");
                    next = ticks + 6;
                    phase = 45;
                }
                case 45 -> {
                    AutoShotSupport.sendCommand(mc, "setblock ~1 ~ ~ arsenalgraft:clinical_surgical_table");
                    next = ticks + 20;
                    phase = 5;
                }
                case 5 -> {
                    mc.gui.getChat().clearMessages(true);
                    RECEIVED.clear();
                    PacketDistributor.sendToServer(ModificationActionPacket.install(TEMPLATE));
                    next = ticks + 25;
                    phase = 6;
                }
                case 6 -> {
                    String header = text("message.arsenalgraft.missing_template_requirements");
                    AutoShotSupport.check(PREFIX, "negative_no_false_positive",
                            RECEIVED.stream().noneMatch(line -> line.contains(header)),
                            "材料齐全时不再报缺料，本轮收到 " + RECEIVED.size() + " 条系统消息");
                    AutoShotSupport.check(PREFIX, "negative_install_succeeded",
                            RECEIVED.stream().anyMatch(line -> line.contains(
                                    text("message.arsenalgraft.modification_installed", text("modification.arsenalgraft.ironhide_plating")))),
                            "材料齐全时制造成功，聊天给出安装成功回执");
                    // 原版聊天 200 tick 后自动淡出，这张必须在回执还在屏幕上时截。
                    AutoShotSupport.grab(mc, PREFIX, "guidance_negative_control");
                    deadline = ticks + 200;
                    next = ticks + 20;
                    phase = 7;
                }
                case 7 -> {
                    if (installed(mc) < 1 && ticks < deadline) return;
                    AutoShotSupport.check(PREFIX, "modification_installed", installed(mc) >= 1,
                            "服务端同步后已装改造数 " + installed(mc));
                    AutoShotSupport.complete(mc, PREFIX,
                            "空背包新世界首个引导延迟读数、终端引导面板下一步＋采集指引、"
                                    + "缺料可读理由、材料齐全不误报；截图逐张另看");
                    done = true;
                    mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("非法阶段 " + phase);
            }
        } catch (RuntimeException failure) {
            AutoShotSupport.fail(mc, PREFIX, String.valueOf(failure.getMessage()), () -> {
                done = true;
                mc.execute(mc::stop);
            });
        }
    }

    /** 终端引导面板必须真的画得下（不是两侧塞不下就整块不画），且内容含下一步与三样基础材料。 */
    private static void checkSidebar(Minecraft mc, ArsenalTerminalScreen terminal) {
        int x = GuidanceSidebar.x(terminal.leftPos(), terminal.rightEdge(), terminal.width);
        AutoShotSupport.check(PREFIX, "sidebar_fits_on_screen", x != GuidanceSidebar.NO_ROOM,
                "引导面板在 " + terminal.width + "×" + terminal.height + " 上能摆下，左缘 " + x
                        + "，宽 " + GuidanceSidebar.WIDTH);
        List<String> steps = GuidedObjectives.currentSteps().stream().map(Component::getString).toList();
        AutoShotSupport.check(PREFIX, "sidebar_shows_next_step",
                steps.contains(GuidedObjectives.currentTitle()),
                "引导面板给出下一步：" + GuidedObjectives.currentTitle());
        List<String> missing = MaterialSources.OPENING_KEYS.stream().map(GuidanceAutoShot::text)
                .filter(key -> !steps.contains(key)).toList();
        AutoShotSupport.check(PREFIX, "sidebar_shows_gathering_hints", missing.isEmpty(),
                "采集指引四条（铜／煤／铁／基础芯片）齐全" + (missing.isEmpty() ? "" : "，缺 " + missing));
        var shown = GuidanceSidebar.layout(mc.font, RiftPanelLayout.TERMINAL_H);
        AutoShotSupport.check(PREFIX, "sidebar_content_fits", shown.fits() && shown.hints(),
                "引导面板高 " + shown.height() + "，一屏 " + RiftPanelLayout.TERMINAL_H + "；凑料这一步采集指引默认展开 " + shown.hints()
                        + "，正文展开 " + shown.body());
        GuidanceSidebar.toggle(GuidanceSidebar.Section.BODY, shown);
        var toggled = GuidanceSidebar.layout(mc.font, RiftPanelLayout.TERMINAL_H);
        AutoShotSupport.check(PREFIX, "sidebar_body_toggled", toggled.body() != shown.body() && toggled.fits(),
                "切换正文的可见性 " + shown.body() + " → " + toggled.body());
        if (!toggled.body()) GuidanceSidebar.toggle(GuidanceSidebar.Section.BODY, toggled);
        var body = GuidanceSidebar.layout(mc.font, RiftPanelLayout.TERMINAL_H);
        GuidanceSidebar.toggle(GuidanceSidebar.Section.HINTS, body);
        var switched = GuidanceSidebar.layout(mc.font, RiftPanelLayout.TERMINAL_H);
        AutoShotSupport.check(PREFIX, "sidebar_hints_toggled", switched.hints() != body.hints() && switched.fits(),
                "切换采集指引的可见性 " + body.hints() + " → " + switched.hints());
        if (!switched.hints()) GuidanceSidebar.toggle(GuidanceSidebar.Section.HINTS, switched);
        var restored = GuidanceSidebar.layout(mc.font, RiftPanelLayout.TERMINAL_H);
        AutoShotSupport.check(PREFIX, "sidebar_sections_toggle", body.body() && body.fits() && restored.equals(shown),
                "点开正文后正文可见且放得下（采集指引展开 " + body.hints() + "），再点采集指引回到初始排版 " + restored.equals(shown));
    }

    private static void click(Minecraft mc, String key) {
        String label = Component.translatable(key).getString();
        var button = mc.screen.children().stream()
                .filter(net.minecraft.client.gui.components.Button.class::isInstance)
                .map(net.minecraft.client.gui.components.Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().getString().startsWith(label))
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing button " + label));
        if (!mc.screen.mouseClicked(button.getX() + 3, button.getY() + 3, 0))
            throw new IllegalStateException("Button ignored " + label);
    }

    /** 可读理由必须点名缺什么、要多少、现在多少、这类材料从哪来。 */
    private static void checkMissingReason() {
        String header = text("message.arsenalgraft.missing_template_requirements");
        String iron = Component.translatable(Items.IRON_INGOT.getDescriptionId()).getString();
        AutoShotSupport.check(PREFIX, "missing_reason_header",
                missingReason.contains(header), "缺料理由以可读标题开头：" + firstLine(missingReason));
        AutoShotSupport.check(PREFIX, "missing_reason_names_item_and_counts",
                missingReason.contains(iron) && missingReason.contains("4") && missingReason.contains("0"),
                "点名叫缺哪一样、要多少、现在多少：" + missingReason.replace("\n", " | "));
        AutoShotSupport.check(PREFIX, "missing_reason_names_source",
                missingReason.contains(text(MaterialSources.IRON_KEY))
                        && missingReason.contains(text(MaterialSources.BASIC_CHIP_KEY)),
                "缺的每一样都给了产地：" + text(MaterialSources.IRON_KEY) + "／" + text(MaterialSources.BASIC_CHIP_KEY));
        AutoShotSupport.check(PREFIX, "missing_reason_has_detail_lines",
                missingReason.split("\n").length >= 2,
                "不再是一句含糊话，实际 " + missingReason.split("\n").length + " 行");
    }

    private static int installed(Minecraft mc) {
        return mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getInstalledCount();
    }

    private static String firstLine(String value) {
        int cut = value.indexOf('\n');
        return cut < 0 ? value : value.substring(0, cut);
    }

    private static String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }
}
