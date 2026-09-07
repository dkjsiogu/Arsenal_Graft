package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.panel.WorkshopPanel;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 工坊 GUI 的实机验收:躯体左 / 库右 / 引导贴右外侧,外加<b>真发一次点击</b>。
 *
 * <p>截图只能验静态版面。"点身体部位 → 右边只剩装得进那儿的改造"这条联动,
 * 截图永远拍不到——它要的是点击前后的<b>差异</b>。所以这里在两张截图之间
 * 往屏幕真投一次 {@code mouseClicked},坐标取自面板上一帧渲染出来的命中框
 * (不是脚本自己再算一遍,那样只能验证"我算得和我算得一样"),
 * 然后把筛选前后的条目数打进日志。</p>
 *
 * <p>启用：{@code -Darsenalgraft.workshopGuiShot=true}。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class WorkshopGuiShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.workshopGuiShot");
    /** 用来验证点击筛选的部位:CHEST 上肯定有改造,筛完不会是空网格。 */
    private static final SlotType PROBE_SLOT = SlotType.CHEST;
    /** 装几件不同槽位的改造,让躯体图上能看到"哪儿满了哪儿空着"。 */
    private static final String[] GRANTS = {
            "arsenalgraft:reinforced_arm", "arsenalgraft:neural_interface",
            "arsenalgraft:ironhide_plating", "arsenalgraft:aether_phase_engine",
            "arsenalgraft:thermal_boiler_core"};
    /** 第一条 grant 的 tick。玩家实体要先就位,太早发会被丢。 */
    private static final int GRANT_START = 20;
    /** 命令间隔:同一 tick 连发多条会被丢,只有第一条生效。 */
    private static final int GRANT_STEP = 5;
    private static final int OPEN_TICK = GRANT_START + GRANTS.length * GRANT_STEP + 20;

    private static int ticks = -1;
    private static boolean done = false;
    private static int countBeforeClick = -1;
    private static boolean clickedInstalled = false;
    private static java.util.UUID removedId;
    private static java.util.concurrent.CompletableFuture<String> uninstallCheck;

    /** 匹配不到任何改造的搜索词,用来清空网格。 */
    private static final String NO_MATCH_QUERY = "zzqx";

    private WorkshopGuiShot() {}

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
        if (ticks == 0) AutoShotSupport.configureGuiScale(mc);
        if (ticks == GRANT_START - 8) {
            // 先关掉命令反馈,避免聊天栏刷屏污染 GUI 截图;再清空旧改造,防止 maxInstallCount 拒绝。
            mc.player.connection.sendCommand("gamerule sendCommandFeedback false");
            mc.player.connection.sendCommand("gamerule commandBlockOutput false");
            mc.player.connection.sendCommand("arsenal clear "
                    + mc.player.getGameProfile().getName());
            ArsenalGraft.LOGGER.info("[workshopGuiShot] cleared old grafts + muted feedback");
        }
        // 一 tick 一条:多条挤在同一 tick 里只有第一条会到服务端,后面几件悄悄没装上。
        int slot = (ticks - GRANT_START) / GRANT_STEP;
        if (ticks >= GRANT_START && (ticks - GRANT_START) % GRANT_STEP == 0 && slot < GRANTS.length) {
            mc.player.connection.sendCommand(
                    "arsenal grant " + mc.player.getGameProfile().getName() + " " + GRANTS[slot]);
        }
        if (ticks == OPEN_TICK) {
            mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.WORKSHOP));
            ArsenalGraft.LOGGER.info("[workshopGuiShot] opened workshop tab");
        }
        if (ticks == OPEN_TICK + 30) {
            grab(mc, "workshop_gui");
        }
        if (ticks == OPEN_TICK + 35) {
            clickBodySlot(mc);
        }
        if (ticks == OPEN_TICK + 50) {
            reportFilter(mc);
            grab(mc, "workshop_gui_slot_filter");
        }
        if (ticks == OPEN_TICK + 55) {
            clearSlotFilter(mc);
        }
        if (ticks == OPEN_TICK + 60) {
            clickGridCell(mc);
        }
        if (ticks == OPEN_TICK + 65) {
            focusSearch(mc);
        }
        if (ticks > OPEN_TICK + 65 && ticks <= OPEN_TICK + 65 + NO_MATCH_QUERY.length()) {
            typeSearchChar(mc, ticks - OPEN_TICK - 66);
        }
        if (ticks == OPEN_TICK + 80) {
            reportDetail(mc);
            grab(mc, "workshop_gui_detail");
        }
        if (ticks == OPEN_TICK + 85) {
            WorkshopPanel panel = workshopPanel(mc);
            if (panel == null) return;
            removedId = java.util.UUID.fromString(panel.selectedInstalledIdForValidation());
            int[] at = panel.uninstallCenterForValidation();
            AutoShotSupport.check("workshopGuiShot", "uninstall_click", mc.screen.mouseClicked(at[0], at[1], 0),
                    "点击实际渲染的卸载按钮");
        }
        if (ticks == OPEN_TICK + 100) {
            uninstallCheck = AutoShotSupport.runOnServer(mc, player -> {
                boolean removed = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                        .getModification(removedId) == null;
                AutoShotSupport.check("workshopGuiShot", "server_uninstall", removed, "服务端实例已消失");
                return removed ? null : "点击卸载后服务端仍有实例";
            });
        }
        if (uninstallCheck != null && uninstallCheck.isDone()) {
            String error = uninstallCheck.join(); uninstallCheck = null;
            if (error != null) { fail(mc, error); return; }
            boolean removed = mc.player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .getModification(removedId) == null;
            AutoShotSupport.check("workshopGuiShot", "client_uninstall", removed, "客户端同步实例已消失");
            AutoShotSupport.complete(mc, "workshopGuiShot", "真实筛选、取消筛选、搜索、详情保留与按钮卸载的服务端／客户端闭环");
            done = true; mc.execute(mc::stop);
        }
        if (ticks > 400) {
            fail(mc, "timed out at tick " + ticks);
        }
    }

    /**
     * 再点一次同一个部位 = 取消筛选。
     *
     * <p>不取消的话玩家会被困在某个部位里出不来;顺带也是为了下一步——
     * 已装的改造未必都在 CHEST 上,得先放开筛选才找得到可点的已装格子。</p>
     */
    private static void clearSlotFilter(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null) {
            return;
        }
        int[] at = panel.slotDotCenterForValidation(PROBE_SLOT);
        if (at == null || mc.screen == null) {
            fail(mc, "取消筛选缺少真实命中框");
            return;
        }
        mc.screen.mouseClicked(at[0], at[1], 0);
        SlotType filter = panel.librarySlotFilterForValidation();
        AutoShotSupport.check("workshopGuiShot", "clear_filter", filter == null, "re-click -> " + filter);
    }

    /**
     * 点一个格子,优先点<b>已装</b>的那件。
     *
     * <p>为什么挑已装的:重写后库里点格子只设模板 id、不设已装实例 id,
     * "停用"和"卸载"两个按钮在工坊里从来点不亮——整条卸载路径丢了,而按钮还摆在那儿。
     * 这一步就是钉它:选中已装改造之后,卸载按钮必须真的可点。</p>
     */
    private static void clickGridCell(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null) {
            return;
        }
        int[] at = panel.installedCellCenterForValidation();
        clickedInstalled = at != null;
        if (at == null) {
            at = panel.firstCellCenterForValidation();
        }
        if (at == null) {
            fail(mc, "grid has no installed cell to click");
            return;
        }
        boolean consumed = mc.screen != null && mc.screen.mouseClicked(at[0], at[1], 0);
        AutoShotSupport.check("workshopGuiShot", "installed_cell", clickedInstalled && consumed, "真实选中已安装条目");
        ArsenalGraft.LOGGER.info("[workshopGuiShot] clicked grid cell at {},{} installed={} consumed={}",
                at[0], at[1], clickedInstalled, consumed);
    }

    /**
     * 把鼠标挪出网格——用<b>搜索</b>清空网格,而不是移动光标。
     *
     * <p>本来想 {@code glfwSetCursorPos} 把光标挪到面板外:无头窗口没有输入焦点,
     * GLFW 不会派发这次移动,MC 的 MouseHandler 收不到,光标照旧停在屏幕正中的那个格子上,
     * 悬停 tooltip 一直挂着把详情卡片挡得严严实实。</p>
     *
     * <p>改成往搜索框里敲一串匹配不到任何东西的字:网格清空 → 光标下没有格子 →
     * 没有 tooltip,详情卡片露出来(选中项存的是模板 id,不随可见列表变)。
     * 顺带把搜索框聚焦、输入、空结果这三条也验了。</p>
     */
    private static void focusSearch(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null || mc.screen == null) {
            return;
        }
        int[] at = panel.searchBoxCenterForValidation();
        mc.screen.mouseClicked(at[0], at[1], 0);
        AutoShotSupport.check("workshopGuiShot", "search_focus", panel.searchFocusedForValidation(), "点击真实搜索框");
    }

    private static void typeSearchChar(Minecraft mc, int index) {
        if (mc.screen != null && index >= 0 && index < NO_MATCH_QUERY.length()) {
            mc.screen.charTyped(NO_MATCH_QUERY.charAt(index), 0);
        }
    }

    private static void reportDetail(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null) {
            return;
        }
        String name = panel.selectedNameForValidation();
        boolean uninstall = panel.uninstallEnabledForValidation();
        int visible = panel.libraryVisibleCountForValidation();
        // 点的是已装件时,卸载按钮必须亮;点的是没装的,它本来就该灰着。
        // 选中项不该被搜索清空——它存的是模板 id,不是可见列表里的下标。
        boolean ok = !name.isEmpty() && visible == 0 && (!clickedInstalled || uninstall);
        AutoShotSupport.check("workshopGuiShot", "detail_retained", ok, "selected=" + name + " visible=" + visible + " uninstall=" + uninstall);
        ArsenalGraft.LOGGER.info(
                "[workshopGuiShot] {} detail selected='{}' installedClick={} uninstallEnabled={} visibleAfterSearch={}",
                ok ? "PASS" : "FAIL", name, clickedInstalled, uninstall, visible);
    }

    private static void clickBodySlot(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null) {
            fail(mc, "no workshop panel to click");
            return;
        }
        countBeforeClick = panel.libraryVisibleCountForValidation();
        int[] at = panel.slotDotCenterForValidation(PROBE_SLOT);
        if (at == null) {
            fail(mc, PROBE_SLOT + " has no rendered slot dots");
            return;
        }
        boolean consumed = mc.screen != null && mc.screen.mouseClicked(at[0], at[1], 0);
        ArsenalGraft.LOGGER.info("[workshopGuiShot] clicked {} dots at {},{} consumed={} before={}",
                PROBE_SLOT, at[0], at[1], consumed, countBeforeClick);
    }

    private static void reportFilter(Minecraft mc) {
        WorkshopPanel panel = workshopPanel(mc);
        if (panel == null) {
            return;
        }
        SlotType filter = panel.librarySlotFilterForValidation();
        int after = panel.libraryVisibleCountForValidation();
        boolean ok = filter == PROBE_SLOT && after > 0 && after < countBeforeClick;
        AutoShotSupport.check("workshopGuiShot", "slot_filter", ok, "entries " + countBeforeClick + " -> " + after);
        ArsenalGraft.LOGGER.info("[workshopGuiShot] {} slot filter={} entries {} -> {}",
                ok ? "PASS" : "FAIL", filter, countBeforeClick, after);
    }

    private static WorkshopPanel workshopPanel(Minecraft mc) {
        if (mc.screen instanceof ArsenalTerminalScreen terminal
                && terminal.activePanel() instanceof WorkshopPanel panel) {
            return panel;
        }
        fail(mc, "未显示工坊面板");
        return null;
    }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        AutoShotSupport.fail(mc, "workshopGuiShot", reason, () -> mc.execute(mc::stop));
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[workshopGuiShot] {}", msg.getString()));
    }
}
