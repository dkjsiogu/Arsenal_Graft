package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 只观察原版网格任务及上传结果，不强制刷新区块或添加测试几何。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestMeshProbe {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestSystemsShot")
            || Boolean.getBoolean("arsenalgraft.conquestInvasionShot");
    private static final Map<Long, Capture> QUEUED = new HashMap<>();
    private static Field viewArea;
    private static Field visibleSections;
    private static Field occlusionGraph, fullUpdateTask, needsFullUpdate, needsFrustumUpdate;
    private static Method sectionAt;
    private record Capture(long fingerprint, SectionRenderDispatcher.CompiledSection previous) {}

    private ConquestMeshProbe() {}

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        if (ENABLED && ConquestSpatialAudit.ENABLED) ConquestSpatialAudit.rendered();
    }

    @SubscribeEvent
    public static void queued(AddSectionGeometryEvent event) {
        if (!ENABLED) return;
        BlockPos origin = event.getSectionOrigin();
        if (ConquestInvasionAutoShot.observing()) {
            var view = ConquestInvasionScenario.view;
            if (view == null || !view.terminal().bounds().intersects(origin.getX(), origin.getY(), origin.getZ(),
                    origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16)) return;
        } else if (!ConquestSystemsAutoShot.observingLayouts()) return;
        else if (ConquestSpatialAudit.ENABLED) {
            if (!ConquestSpatialAudit.includes(origin)) return;
        } else if (origin.getX() < -64 || origin.getX() > 80 || origin.getZ() < -64 || origin.getZ() > 80
                || origin.getY() < 128 || origin.getY() > 240) return;
        try {
            var section = section(Minecraft.getInstance(), origin);
            if (section != null && section.getOrigin().equals(origin))
                QUEUED.put(SectionPos.asLong(origin), new Capture(fingerprint(event.getLevel(), origin), section.getCompiled()));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("无法观察区块编译", error);
        }
    }

    static long fingerprint(Level level, BlockPos origin) {
        var chunk = level.getChunk(origin);
        var section = chunk.getSection(chunk.getSectionIndex(origin.getY()));
        long hash = 0xcbf29ce484222325L;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            hash ^= Block.getId(section.getBlockState(x, y, z));
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    static long ready(Minecraft mc, Map<Long, Long> expected, Set<Long> empty) throws ReflectiveOperationException {
        return ready(mc, expected, empty, false);
    }

    /** 已上传的非可见区段可以等待原版延后刷新；当前绘制的区段仍必须完成刷新。 */
    static long readyForView(Minecraft mc, Map<Long, Long> expected) throws ReflectiveOperationException {
        return ready(mc, expected, Set.of(), true);
    }

    private static long ready(Minecraft mc, Map<Long, Long> expected, Set<Long> empty, boolean deferInvisible) throws ReflectiveOperationException {
        initialize();
        var visible = (java.util.Collection<?>) visibleSections.get(mc.levelRenderer);
        long count = 0;
        for (var entry : expected.entrySet()) {
            BlockPos origin = SectionPos.of(entry.getKey()).origin();
            var section = section(mc, origin);
            if (section == null || !section.getOrigin().equals(origin)) continue;
            var compiled = section.getCompiled();
            if (empty.contains(entry.getKey())) {
                // 原版不会为已剔除的空区段重编缓存；实际绘制列表不能再使用旧网格。
                if (!visible.contains(section) || compiled.hasNoRenderableLayers()) count++;
                continue;
            }
            Capture capture = QUEUED.get(entry.getKey());
            if (capture != null && capture.fingerprint == entry.getValue()
                    && compiled != capture.previous && compiled != SectionRenderDispatcher.CompiledSection.UNCOMPILED
                    && (!section.isDirty() || deferInvisible && !visible.contains(section)
                    && fingerprint(mc.level, origin) == entry.getValue())) count++;
        }
        return count;
    }

    /** 当前绘制列表中，目标区段已有实际可绘制网格的数量。 */
    static long visible(Minecraft mc, Set<Long> expected) throws ReflectiveOperationException {
        return visibleSections(mc, expected).size();
    }

    static Set<Long> visibleSections(Minecraft mc, Set<Long> expected) throws ReflectiveOperationException {
        initialize();
        var visible = (java.util.Collection<?>) visibleSections.get(mc.levelRenderer);
        var result = new HashSet<Long>();
        for (long key : expected) {
            var section = section(mc, SectionPos.of(key).origin());
            if (section != null && visible.contains(section) && !section.getCompiled().hasNoRenderableLayers()) result.add(key);
        }
        return Set.copyOf(result);
    }

    /** 返回原版当前要绘制的目标区段，包含尚未编译完成的区段。 */
    static Set<Long> drawing(Minecraft mc, Set<Long> expected) throws ReflectiveOperationException {
        initialize();
        var result = new HashSet<Long>();
        for (Object value : (java.util.Collection<?>) visibleSections.get(mc.levelRenderer)) {
            var section = (SectionRenderDispatcher.RenderSection) value;
            long key = SectionPos.asLong(section.getOrigin());
            if (expected.contains(key)) result.add(key);
        }
        return Set.copyOf(result);
    }

    /** 流动熔岩可持续提交后台任务；预警取景只要求当前绘制的地形已有网格。 */
    static boolean terrainCompiled(Minecraft mc) throws ReflectiveOperationException {
        initialize();
        var visible = (java.util.Collection<?>) visibleSections.get(mc.levelRenderer);
        if (visible.isEmpty()) return false;
        for (Object value : visible) {
            var section = (SectionRenderDispatcher.RenderSection) value;
            if (section.getCompiled() == SectionRenderDispatcher.CompiledSection.UNCOMPILED) return false;
        }
        return true;
    }

    /** 等待可见性后台任务及新视锥应用；不消费标记或主动刷新原版状态。 */
    static boolean viewSettled(Minecraft mc) throws ReflectiveOperationException {
        initialize();
        Object graph = occlusionGraph.get(mc.levelRenderer);
        var task = (java.util.concurrent.Future<?>) fullUpdateTask.get(graph);
        return !needsFullUpdate.getBoolean(graph) && (task == null || task.isDone())
                && !((java.util.concurrent.atomic.AtomicBoolean) needsFrustumUpdate.get(graph)).get();
    }

    /** 只读列出未通过上传检查的区段，保留方块与编译身份的证据。 */
    static String pending(Minecraft mc, Map<Long, Long> expected) throws ReflectiveOperationException {
        initialize();
        var visible = (java.util.Collection<?>) visibleSections.get(mc.levelRenderer);
        var details = new StringBuilder();
        for (var entry : expected.entrySet()) {
            if (ready(mc, Map.of(entry.getKey(), entry.getValue()), Set.of()) == 1) continue;
            BlockPos origin = SectionPos.of(entry.getKey()).origin();
            var section = section(mc, origin);
            Capture capture = QUEUED.get(entry.getKey());
            details.append(" [origin=").append(origin).append(" expected=").append(Long.toHexString(entry.getValue()))
                    .append(" current=").append(Long.toHexString(fingerprint(mc.level, origin)))
                    .append(" captured=").append(capture == null ? "none" : Long.toHexString(capture.fingerprint));
            if (section == null) details.append(" section=none");
            else details.append(" actualOrigin=").append(section.getOrigin())
                    .append(" uncompiled=").append(section.getCompiled() == SectionRenderDispatcher.CompiledSection.UNCOMPILED)
                    .append(" samePrevious=").append(capture != null && section.getCompiled() == capture.previous)
                    .append(" noLayers=").append(section.getCompiled().hasNoRenderableLayers())
                    .append(" dirty=").append(section.isDirty()).append(" visible=").append(visible.contains(section));
            details.append(']');
        }
        return details.toString();
    }

    private static SectionRenderDispatcher.RenderSection section(Minecraft mc, BlockPos origin) throws ReflectiveOperationException {
        initialize();
        ViewArea area = (ViewArea) viewArea.get(mc.levelRenderer);
        return area == null ? null : (SectionRenderDispatcher.RenderSection) sectionAt.invoke(area, origin);
    }

    private static void initialize() throws ReflectiveOperationException {
        if (viewArea == null) {
            viewArea = LevelRenderer.class.getDeclaredField("viewArea"); viewArea.setAccessible(true);
            visibleSections = LevelRenderer.class.getDeclaredField("visibleSections"); visibleSections.setAccessible(true);
            occlusionGraph = LevelRenderer.class.getDeclaredField("sectionOcclusionGraph"); occlusionGraph.setAccessible(true);
            fullUpdateTask = SectionOcclusionGraph.class.getDeclaredField("fullUpdateTask"); fullUpdateTask.setAccessible(true);
            needsFullUpdate = SectionOcclusionGraph.class.getDeclaredField("needsFullUpdate"); needsFullUpdate.setAccessible(true);
            needsFrustumUpdate = SectionOcclusionGraph.class.getDeclaredField("needsFrustumUpdate"); needsFrustumUpdate.setAccessible(true);
            sectionAt = ViewArea.class.getDeclaredMethod("getRenderSectionAt", BlockPos.class); sectionAt.setAccessible(true);
        }
    }
}
