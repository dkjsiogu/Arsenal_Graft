package com.arsenalgraft.client;

import com.arsenalgraft.support.McBootstrap;
import com.arsenalgraft.network.SyncBodyPressurePacket;
import com.arsenalgraft.client.compat.HealthMixinCompatibility;
import com.arsenalgraft.client.hud.HudLayout;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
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
import org.junit.jupiter.api.BeforeEach;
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

    @BeforeEach
    void resetLayerState() {
        VanillaHealthCompression.resetForTest();
    }

    @Test
    void remotePressureSurvivesLocalSyncAndExpiresOnLogout() {
        var remote = new SyncBodyPressurePacket(17, 0.5f, 0, 0, 0);
        ClientBodyPressureState.accept(remote);
        try {
            ClientEventHandler.invalidateLocalCaches();
            assertEquals(remote, ClientBodyPressureState.of(remote.playerId()));
            ClientEventHandler.onLogout(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
            assertTrue(ClientBodyPressureState.of(remote.playerId()).isEmpty());
        } finally {
            ClientBodyPressureState.clear(remote.playerId());
        }
    }

    @Test
    void invalidatedCacheRefreshesImmediately() {
        ArsenalHudRenderer.invalidateCache();

        assertTrue(ArsenalHudRenderer.shouldRefreshCache(0));

        var cache = new com.arsenalgraft.client.model.MountainItemRenderer.LruMeshCache(2);
        var a = new com.arsenalgraft.client.model.MountainItemRenderer.RenderData(new float[10], 1, 0, 0, 0, 1);
        var b = new com.arsenalgraft.client.model.MountainItemRenderer.RenderData(new float[10], 1, 0, 0, 0, 1);
        var c = new com.arsenalgraft.client.model.MountainItemRenderer.RenderData(new float[10], 1, 0, 0, 0, 1);
        var k1 = new com.arsenalgraft.client.model.MountainItemRenderer.CacheKey("aaa", 1);
        var k2 = new com.arsenalgraft.client.model.MountainItemRenderer.CacheKey("bbb", 1);
        var k3 = new com.arsenalgraft.client.model.MountainItemRenderer.CacheKey("ccc", 1);
        cache.put(k1, a);
        cache.put(k2, b);
        cache.get(k1);
        cache.put(k3, c);
        assertTrue(b.isReleased(), "LRU 淘汰的旧网格必须显式释放");
        assertFalse(a.isReleased());
        assertEquals(2, cache.size());
        cache.clearAndRelease();
        assertTrue(a.isReleased());
        assertTrue(c.isReleased());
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
        assertTrue(ArsenalHudRenderer.hudTextWidth(false) >= 110, "英文长行需要足够文本预算");
        assertTrue(ArsenalHudRenderer.hudTextWidth(true) >= 90, "预留图标后仍要放得下英文行");
    }

    @Test
    void energiesHaveSeparateRowsAndLargeValuesStayCompact() {
        assertFalse(com.arsenalgraft.energy.AetherPhaseEnergy.isInfinite());
        assertTrue(ArsenalHudRenderer.ARCANE_ROW_Y + 9 <= ArsenalHudRenderer.HUD_H);
        assertTrue(ArsenalHudRenderer.AETHER_ROW_Y + 9 <= ArsenalHudRenderer.HUD_H);
        assertTrue(ArsenalHudRenderer.energyRowBottom() <= ArsenalHudRenderer.HUD_H);
        assertTrue(ArsenalHudRenderer.HUD_H + HudLayout.MARGIN < 54, "左侧能量板总高不得压到 vanilla_actionbar");
        assertTrue(ArsenalHudRenderer.SPELL_ROW_Y < ArsenalHudRenderer.ICON_ROW_Y);
        assertEquals("100", ArsenalHudRenderer.compactEnergy(100));
        assertEquals("1.0k", ArsenalHudRenderer.compactEnergy(1000));
        assertEquals("1.0m", ArsenalHudRenderer.compactEnergy(1_000_000));
    }

    @Test
    void customVitalsSitOnTheHotbarRowAndLeaveArmorOneRowAbove() {
        assertEquals(198, HudLayout.VITALS_W);
        assertEquals(84, HudLayout.HEALTH_W);
        assertEquals(84, HudLayout.HUNGER_W);
        assertEquals(18, HudLayout.ARMOR_W);
        assertEquals(221, HudLayout.vitalsX(640));
        assertEquals(226, HudLayout.healthX(640));
        assertEquals(311, HudLayout.hungerX(640));
        assertEquals(396, HudLayout.armorX(640));
        assertEquals(HudLayout.vitalsX(640) + HudLayout.VITALS_W,
                HudLayout.armorX(640) + HudLayout.ARMOR_W + 5);
        assertEquals(307, HudLayout.vitalsY(360));
        // 板底 = H-31，原版经验条顶 = H-29：留 2px。
        assertEquals(2, (360 - 29) - (HudLayout.vitalsY(360) + HudLayout.VITALS_H));
        assertEquals(14, HudLayout.VITALS_ROW_HEIGHT);
        assertTrue(HudLayout.VITALS_H > 0);
    }

    @Test
    void leftPanelStaysAtTheBottomInsteadOfJumpingToMidScreen() {
        assertEquals(308, ArsenalHudRenderer.hudY(640, 360));
        assertEquals(224, ArsenalHudRenderer.hudY(480, 276));
        assertEquals(ArsenalHudRenderer.hudY(480, 276), ArsenalHudRenderer.hudY(640, 276));
        assertEquals(144, ArsenalHudRenderer.hudWidth(640));
        assertTrue(ArsenalHudRenderer.hudWidth(426) < 128, "窄屏应缩宽度而不是上移");
        assertFalse(HudLayout.leftVisible(320));
        assertFalse(HudLayout.overlapsVitals(640, 360));
        assertFalse(HudLayout.overlapsVitals(426, 240));
        for (int w : new int[]{320, 360, 426, 460, 640}) {
            int panelW = com.arsenalgraft.client.rift.ConquestVisuals.hudPanelWidth(w);
            int panelX = Math.max(4, w - panelW - 8);
            assertTrue(panelX > w / 2 + 8, "巨构 HUD 面板不得侵入屏幕正中央准星: screenW=" + w + " panelX=" + panelX);
        }
        assertTrue(ArsenalHudRenderer.openingCapsuleY(true) > ArsenalHudRenderer.openingCapsuleY(false),
                "Iron's Spellbooks 法力条位于左上角时，开荒微胶囊必须下移避让");
        assertEquals(HudLayout.MARGIN, ArsenalHudRenderer.openingCapsuleY(false));
        assertFalse(ArsenalHudRenderer.shouldShowWheelBadge(0));
        assertTrue(ArsenalHudRenderer.shouldShowWheelBadge(1));
        assertTrue(ArsenalHudRenderer.shouldShowWheelBadge(4));
        assertTrue(ArsenalHudRenderer.shouldRenderQuickBar(1, 400),
                "1600x900 GUI Scale 4 (screenW=400) 下快捷技能栏仍必须可见");
        assertFalse(ArsenalHudRenderer.shouldRenderQuickBar(0, 400));
    }

    @Test
    void rightRailStacksWeaponsThenGeneticsThenRiftWithoutOverlap() {
        int h = 360;
        int right = HudLayout.rightX(640);
        int bottom = HudLayout.railBottom(h);
        int w0 = HudLayout.railSlotY(h, 0, 44);
        int w1 = HudLayout.railSlotY(h, 1, 44);
        int gene = HudLayout.geneticY(h, 2);
        int rift = HudLayout.riftY(h, 2, true);
        assertEquals(bottom, w0 + 44);
        assertTrue(w1 + 44 < w0);
        assertTrue(gene + 44 < w1);
        assertTrue(rift + 68 < gene);
        assertEquals(right, HudLayout.rightX(640));
        assertTrue(right + HudLayout.RIGHT_W <= 640);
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
