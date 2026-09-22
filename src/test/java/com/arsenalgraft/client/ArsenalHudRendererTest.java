package com.arsenalgraft.client;

import com.arsenalgraft.support.McBootstrap;
import com.arsenalgraft.client.compat.HealthMixinCompatibility;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalHudRendererTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void invalidatedCacheRefreshesImmediately() {
        ArsenalHudRenderer.invalidateCache();

        assertTrue(ArsenalHudRenderer.shouldRefreshCache(0));
    }

    @Test
    void freshCacheSkipsUntilTwoTicksPass() {
        ArsenalHudRenderer.setLastCacheUpdateForTest(10);

        assertFalse(ArsenalHudRenderer.shouldRefreshCache(11));
        assertTrue(ArsenalHudRenderer.shouldRefreshCache(12));
    }

    @Test
    void voidAspectBookReservesHudTextSpace() {
        // 预算跟随面板宽度的单一来源，不再钉死魔数；英文长行（如 "Void Aspect 1: <法术名>"）
        // 在 GUI 缩放 3 下需要更多空间，因此额外断言下限。
        assertEquals(ArsenalHudRenderer.HUD_W - 12, ArsenalHudRenderer.hudTextWidth(false));
        assertEquals(ArsenalHudRenderer.HUD_W - 30, ArsenalHudRenderer.hudTextWidth(true));
        assertTrue(ArsenalHudRenderer.hudTextWidth(true) > 0);
        assertTrue(ArsenalHudRenderer.hudTextWidth(false) >= 120, "英文长行需要足够文本预算");
        assertTrue(ArsenalHudRenderer.hudTextWidth(true) >= 100, "预留书本图标后仍要放得下英文长行");
    }

    @Test
    void energiesHaveSeparateRowsAndLargeValuesStayCompact() {
        assertTrue(ArsenalHudRenderer.ARCANE_ROW_Y + 9 < ArsenalHudRenderer.AETHER_ROW_Y);
        assertTrue(ArsenalHudRenderer.AETHER_ROW_Y + 9 < ArsenalHudRenderer.SPELL_ROW_Y);
        assertTrue(ArsenalHudRenderer.SPELL_ROW_Y + 12 < ArsenalHudRenderer.HUD_H);
        assertEquals("100", ArsenalHudRenderer.compactEnergy(100));
        assertEquals("1.0k", ArsenalHudRenderer.compactEnergy(1000));
        assertEquals("1.0m", ArsenalHudRenderer.compactEnergy(1_000_000));
    }

    @Test
    void ordinaryHealthKeepsVanillaValues() {
        var display = VanillaHealthCompression.display(20, 13, 18, 4);
        assertFalse(display.compressed());
        assertEquals(20, display.maximum());
        assertEquals(13, display.health());
        assertEquals(18, display.previous());
        assertEquals(4, display.absorption());
    }

    @Test
    void highHealthUsesOneRowWithoutHidingSmallInjuriesOrDeath() {
        var full = VanillaHealthCompression.display(140, 140, 140, 0);
        assertTrue(full.compressed());
        assertEquals(20, full.health());
        assertEquals(1, full.rows());
        assertEquals(20, full.reservedHeight());
        assertEquals(10, VanillaHealthCompression.display(140, 70, 140, 0).health());
        assertEquals(19, VanillaHealthCompression.display(140, 139.99F, 140, 0).health());
        assertEquals("140/140", VanillaHealthCompression.healthValue(140, 140, 0));
        assertEquals("70/140", VanillaHealthCompression.healthValue(70, 140, 0));
        assertEquals(1, VanillaHealthCompression.display(140, 0.01F, 10, 0).health());
        assertEquals(0, VanillaHealthCompression.display(140, 0, 10, 0).health());
        assertEquals(0, VanillaHealthCompression.display(140, -1, 10, 0).health());
    }

    @Test
    void absorptionIsVisibleButNeverExpandsBeyondOneExtraRow() {
        var small = VanillaHealthCompression.display(140, 70, 140, 1);
        assertEquals(1, small.absorption());
        assertEquals("70/140 +1", VanillaHealthCompression.healthValue(70, 140, 1));
        assertEquals(2, small.rows());
        assertEquals(30, small.reservedHeight());
        var huge = VanillaHealthCompression.display(1024, 512, 1024, 100_000);
        assertEquals(10, huge.health());
        assertEquals(20, huge.absorption());
        assertEquals(2, huge.rows());
        assertTrue(VanillaHealthCompression.display(20, 20, 20, 100).compressed());
    }

    @Test
    @SuppressWarnings("unchecked")
    void canceledReplacedAndWrappedHealthLayersRetainExternalOwnership() throws ReflectiveOperationException {
        var child = new GuiLayerManager().add(VanillaGuiLayers.PLAYER_HEALTH, (graphics, tick) -> {});
        var parent = new GuiLayerManager().add(child, () -> true);
        var layersField = GuiLayerManager.class.getDeclaredField("layers");
        layersField.setAccessible(true);
        var layer = ((List<GuiLayerManager.NamedLayer>) layersField.get(parent)).getFirst().layer();
        var vanilla = new RenderGuiLayerEvent.Pre(null, null, VanillaGuiLayers.PLAYER_HEALTH, layer);
        VanillaHealthCompression.beforeLayer(vanilla);
        assertTrue(VanillaHealthCompression.ownsLayer());
        vanilla.setCanceled(true);
        VanillaHealthCompression.beforeLayer(vanilla);
        assertFalse(VanillaHealthCompression.ownsLayer());
        var wrapped = new RenderGuiLayerEvent.Pre(null, null, VanillaGuiLayers.PLAYER_HEALTH,
                (graphics, tick) -> layer.render(graphics, tick));
        VanillaHealthCompression.beforeLayer(wrapped);
        assertFalse(VanillaHealthCompression.ownsLayer());
        var replaced = new RenderGuiLayerEvent.Pre(null, null, VanillaGuiLayers.PLAYER_HEALTH, (graphics, tick) -> {});
        VanillaHealthCompression.beforeLayer(replaced);
        assertFalse(VanillaHealthCompression.ownsLayer());
        vanilla.setCanceled(false);
        VanillaHealthCompression.beforeLayer(vanilla);
        VanillaHealthCompression.afterLayer(new RenderGuiLayerEvent.Post(null, null, VanillaGuiLayers.PLAYER_HEALTH, layer));
        assertFalse(VanillaHealthCompression.ownsLayer());
    }

    @Test
    void foreignHeartMixinsDisableFallbackButUnrelatedGuiMixinsDoNot() {
        ClassNode gui = new ClassNode();
        gui.name = "net/minecraft/client/gui/Gui";
        MethodNode health = new MethodNode(Opcodes.ACC_PRIVATE, "renderHearts", "()V", null, null);
        MethodNode crosshair = foreignMethod("renderCrosshair");
        gui.methods.add(health);
        gui.methods.add(crosshair);
        assertFalse(HealthMixinCompatibility.hasForeignHealthRenderer(gui));

        MethodNode handler = foreignMethod("othermod$changeHeart");
        gui.methods.add(handler);
        health.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, gui.name, handler.name, handler.desc, false));
        assertTrue(HealthMixinCompatibility.hasForeignHealthRenderer(gui));

        MethodNode gate = new MethodNode(Opcodes.ACC_PRIVATE, "arsenalgraft$ownsHealthRenderer", "()Z", null, null);
        gate.instructions.add(new InsnNode(Opcodes.ICONST_1));
        gate.instructions.add(new InsnNode(Opcodes.IRETURN));
        gui.methods.add(gate);
        new HealthMixinCompatibility().postApply(gui.name, gui, "com.arsenalgraft.client.mixin.CompactHealthMixin", null);
        assertEquals(Opcodes.ICONST_0, gate.instructions.getFirst().getOpcode());

        health.instructions.clear();
        health.visibleAnnotations = handler.visibleAnnotations;
        assertTrue(HealthMixinCompatibility.hasForeignHealthRenderer(gui));
    }

    private static MethodNode foreignMethod(String name) {
        MethodNode method = new MethodNode(Opcodes.ACC_PRIVATE, name, "()V", null, null);
        AnnotationNode merged = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        merged.values = List.of("mixin", "othermod.mixin.HealthMixin");
        method.visibleAnnotations = List.of(merged);
        return method;
    }
}
