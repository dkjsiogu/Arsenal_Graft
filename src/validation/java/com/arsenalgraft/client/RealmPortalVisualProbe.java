package com.arsenalgraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

/** 只读实际多世界渲染状态，截图和服务器断言不能代替这一项。 */
final class RealmPortalVisualProbe {
    private static int visibleTicks;
    private static boolean markerRendered;
    private static String renderDetail = "目标世界尚未绘制";
    private static ResourceKey<Level> watched;
    private static net.minecraft.core.BlockPos watchedMarker;
    private static ResourceKey<Level> landscape;
    private static net.minecraft.core.BlockPos landscapeMarker;
    private static boolean landscapeRendered;
    private static int landscapeTicks;
    private RealmPortalVisualProbe() {}

    static boolean dismissIntro(Minecraft mc) {
        if (mc.screen == null || !mc.screen.getClass().getName().equals(
                "qouteall.imm_ptl.core.miscellaneous.IPortalInitialScreen")) return false;
        AutoShotSupport.configureGuiScale(mc);
        String label = net.minecraft.network.chat.Component.translatable("iportal.initial_screen.i_know").getString();
        for (var child : mc.screen.children())
            if (child instanceof net.minecraft.client.gui.components.Button button && button.active
                    && button.getMessage().getString().equals(label)) { button.onPress(); return true; }
        return false;
    }

    static boolean ready(ResourceKey<Level> key) {
        return ready(key, RealmLifecycleScenario.PORTAL_MARKER, net.minecraft.world.level.block.Blocks.SEA_LANTERN);
    }

    static boolean ready(ResourceKey<Level> key, net.minecraft.core.BlockPos marker, net.minecraft.world.level.block.Block block) {
        if (!key.equals(watched) || !marker.equals(watchedMarker)) {
            watched = key; watchedMarker = marker; markerRendered = false; visibleTicks = 0;
        }
        var world = ClientWorldLoader.getOptionalWorld(key);
        boolean visible = world != null && ClientWorldLoader.WORLD_RENDERER_MAP.containsKey(key)
                && world.getBlockState(marker).is(block)
                && !RenderStates.lastPortalRenderInfos.isEmpty() && markerRendered;
        visibleTicks = visible ? visibleTicks + 1 : 0;
        return visibleTicks >= 20;
    }

    static String detail() { return renderDetail; }

    static boolean landscapeReady(ResourceKey<Level> key, net.minecraft.core.BlockPos marker) {
        if (!key.equals(landscape) || !marker.equals(landscapeMarker)) {
            landscape = key; landscapeMarker = marker; landscapeRendered = false; landscapeTicks = 0;
        }
        var mc = Minecraft.getInstance();
        boolean visible = mc.level != null && mc.level.dimension().equals(key)
                && !mc.level.getBlockState(marker).isAir() && landscapeRendered;
        landscapeTicks = visible ? landscapeTicks + 1 : 0;
        return landscapeTicks >= 20;
    }

    static void rendered(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) return;
        boolean portal = qouteall.imm_ptl.core.render.context_management.PortalRendering.isRendering();
        var mc = Minecraft.getInstance();
        var world = portal ? watched : landscape;
        if (mc.level == null || world == null || !mc.level.dimension().equals(world)) return;
        var renderer = (qouteall.imm_ptl.core.ducks.IEWorldRenderer) mc.levelRenderer;
        var storage = renderer.ip_getBuiltChunkStorage();
        var marker = portal ? watchedMarker : landscapeMarker;
        var section = storage instanceof qouteall.imm_ptl.core.render.ImmPtlViewArea area
                ? area.rawGet(marker.getX() >> 4, marker.getY() >> 4, marker.getZ() >> 4) : null;
        var visible = renderer.portal_getChunkInfoList();
        boolean drawn = section != null && visible.contains(section) && !section.getCompiled().hasNoRenderableLayers();
        if (portal) markerRendered = drawn;
        else { landscapeRendered = drawn; return; }
        renderDetail = "camera=" + event.getCamera().getPosition() + ", visible=" + visible.size()
                + ", markerSection=" + (section == null ? "none" : section.getOrigin()
                + ", visible=" + visible.contains(section) + ", empty=" + section.getCompiled().hasNoRenderableLayers()
                + ", dirty=" + section.isDirty());
    }

    static boolean released(ResourceKey<Level> key) {
        return ClientWorldLoader.getOptionalWorld(key) == null && !ClientWorldLoader.WORLD_RENDERER_MAP.containsKey(key)
                && !Minecraft.getInstance().getConnection().levels().contains(key);
    }
}
