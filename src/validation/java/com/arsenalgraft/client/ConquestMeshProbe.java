package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** 只观察原版网格任务及上传结果，不强制刷新区块或添加测试几何。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestMeshProbe {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestSystemsShot");
    private static final Map<Long, Capture> QUEUED = new HashMap<>();
    private static Field viewArea;
    private static Field visibleSections;
    private static Method sectionAt;
    private record Capture(long fingerprint, SectionRenderDispatcher.CompiledSection previous) {}

    private ConquestMeshProbe() {}

    @SubscribeEvent
    public static void queued(AddSectionGeometryEvent event) {
        if (!ENABLED || !ConquestSystemsAutoShot.observingLayouts()) return;
        BlockPos origin = event.getSectionOrigin();
        if (origin.getX() < -64 || origin.getX() > 80 || origin.getZ() < -64 || origin.getZ() > 80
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
                    && !section.isDirty()) count++;
        }
        return count;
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
            sectionAt = ViewArea.class.getDeclaredMethod("getRenderSectionAt", BlockPos.class); sectionAt.setAccessible(true);
        }
    }
}
