package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.model.GraftItemModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** 低堆下持续真实绘制、换栈、跨维度和资源重载；只读统计共享缓存，不重复计算种子模型。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ModelSoakAutoShot {
    private static final String PREFIX = "modelSoakShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.modelSoakShot");
    private static final String[] ITEMS = {"graft", "graft_resonant", "graft_axiom"};
    private static final List<WeakReference<Object>> RETIRED = new ArrayList<>();
    private static final ItemStack[] STACKS = new ItemStack[96];
    private static int ticks, activeTicks, reloadTick, generation, replaced;
    private static int peakQuads, peakSeeds;
    private static boolean done, started;
    private static CompletableFuture<Void> reload;
    private static CompletableFuture<String> dimension;
    private static long startNanos;

    private ModelSoakAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 6500) { fail(mc, "场景超时"); return; }
        if (mc.player == null || mc.level == null || !mc.isGameLoadFinished() || mc.getOverlay() != null) {
            if (mc.getOverlay() == null) AutoShotSupport.confirmProceedButton(mc);
            return;
        }
        try {
            if (!started) {
                started = true;
                startNanos = System.nanoTime();
                replaceStacks();
                mc.setScreen(new ChipGrid());
            }
            if (dimension != null) {
                if (!dimension.isDone()) return;
                String error = dimension.join(); dimension = null;
                require("dimension_transition", error == null, String.valueOf(error));
            }
            if (reload != null) {
                if (!reload.isDone()) return;
                reload.join(); reload = null; generation++;
                reloadTick = activeTicks;
                require("reload_new_models", roots().stream().noneMatch(root -> RETIRED.stream()
                        .anyMatch(ref -> ref.get() == root)), "资源重载已更换三种芯片的根模型");
            }
            if (!(mc.screen instanceof ChipGrid)) mc.setScreen(new ChipGrid());
            activeTicks++;
            if (activeTicks % 10 == 0) replaceStacks();
            if (activeTicks % 100 == 0) inspect(false);
            if (activeTicks == 600 || activeTicks == 760) {
                boolean nether = activeTicks == 600;
                dimension = AutoShotSupport.runOnServer(mc, player -> {
                    var target = nether ? player.getServer().getLevel(Level.NETHER) : player.getServer().overworld();
                    player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                    player.teleportTo(target, 40.5, 160, 40.5, 0, 0);
                    return player.level().dimension().equals(nether ? Level.NETHER : Level.OVERWORLD)
                            ? null : "服务端维度未切换";
                });
            }
            if (activeTicks == 1500) {
                inspect(true);
                AutoShotSupport.grab(mc, PREFIX, "chip_soak_before_reload");
                for (BakedModel root : roots()) {
                    RETIRED.add(new WeakReference<>(root));
                    RETIRED.add(new WeakReference<>(field(root, "frameCache")));
                }
                reload = mc.reloadResourcePacks();
            }
            if (generation > 0 && activeTicks == reloadTick + 100) System.gc();
            if (generation > 0 && activeTicks == reloadTick + 200) {
                long retained = RETIRED.stream().filter(ref -> ref.get() != null).count();
                require("retired_cache_reclaimed", retained == 0, "旧模型及共享帧缓存存活引用=" + retained + "/6");
            }
            if (activeTicks >= 3000) {
                inspect(true);
                require("soak_duration", (System.nanoTime() - startNanos) / 1_000_000_000L >= 140,
                        "持续绘制 3000 tick，换栈=" + replaced + "，资源重载=" + generation);
                AutoShotSupport.grab(mc, PREFIX, "chip_soak_after_reload");
                AutoShotSupport.complete(mc, PREFIX, "96 栈持续绘制／换栈，跨维度，资源重载回收；peakQuads="
                        + peakQuads + " peakSeeds=" + peakSeeds + "，不等同于整堆 live heap 或长时间自然游玩");
                done = true; mc.execute(mc::stop);
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static void replaceStacks() {
        for (int i = 0; i < STACKS.length; i++) {
            STACKS[i] = new ItemStack(BuiltInRegistries.ITEM.get(id(ITEMS[i % ITEMS.length])));
            replaced++;
        }
    }

    private static List<BakedModel> roots() {
        List<BakedModel> roots = new ArrayList<>();
        for (String item : ITEMS) roots.add(Minecraft.getInstance().getModelManager()
                .getModel(ModelResourceLocation.inventory(id(item))));
        return roots;
    }

    private static void inspect(boolean coverage) {
        int quads = 0, seeds = 0, frames = 0;
        for (BakedModel root : roots()) {
            require("root_type", root instanceof GraftItemModel, "生产芯片模型已加载");
            BakedModel original = (BakedModel) field(root, "original");
            require("base_geometry", original.getQuads(null, null, RandomSource.create(0)).size() == 4,
                    "基础几何为四面片，不对 448 帧条带挤出边缘");
            Object cache = field(root, "frameCache");
            Map<?, ?> entries = (Map<?, ?>) field(cache, "frames");
            int count = (int) field(cache, "quadCount");
            Map<?, ?> models = (Map<?, ?>) field(root.getOverrides(), "seedModels");
            require("bounded_cache", count <= 4096 && models.size() <= 64,
                    "tick=" + activeTicks + " quads=" + count + " seeds=" + models.size());
            for (Object model : models.values()) requireShared(cache, field(model, "frameCache"));
            if (coverage) require("frame_coverage", entries.size() >= 400, "真实绘制已覆盖帧=" + entries.size() + "/448");
            quads += count; seeds += models.size(); frames += entries.size();
        }
        peakQuads = Math.max(peakQuads, quads); peakSeeds = Math.max(peakSeeds, seeds);
        ArsenalGraft.LOGGER.info("[{}] sample tick={} generation={} frames={} quads={} seedModels={} replaced={} heapUsedMiB={}",
                PREFIX, activeTicks, generation, frames, quads, seeds, replaced,
                (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576);
    }

    private static void requireShared(Object expected, Object actual) {
        if (expected != actual) throw new IllegalStateException("种子模型未共享品级缓存");
    }

    private static Object field(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path); }
    private static void require(String name, boolean pass, String detail) {
        AutoShotSupport.check(PREFIX, name, pass, detail);
        if (!pass) throw new IllegalStateException(name + ": " + detail);
    }
    private static void fail(Minecraft mc, String reason) {
        done = true;
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }

    private static final class ChipGrid extends Screen {
        private ChipGrid() { super(Component.literal("芯片模型稳定性验收")); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, 0xff142032);
            graphics.drawCenteredString(font, title, width / 2, 8, 0xe2eaf7);
            graphics.drawCenteredString(font, "96 栈 / 三品级 / 每 10 tick 全部换栈", width / 2, 21, 0xacc4de);
            int left = width / 2 - 120;
            for (int i = 0; i < STACKS.length; i++) {
                int x = left + i % 12 * 20, y = 38 + i / 12 * 20;
                graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xff26374c);
                graphics.renderItem(STACKS[i], x, y);
            }
            graphics.drawCenteredString(font, "tick " + activeTicks + " · 峰值面片 " + peakQuads + " · 重载 " + generation,
                    width / 2, Math.min(height - 12, 206), 0xacc4de);
        }
    }
}
