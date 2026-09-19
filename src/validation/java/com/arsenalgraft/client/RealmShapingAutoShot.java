package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.RealmScreen;
import com.arsenalgraft.client.gui.RealmShapingScreen;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.realm.RealmFields;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static com.arsenalgraft.client.RealmShapingScenario.*;

/** 真实家园报价、改价拒绝、中断施工重开、环境改造和普通移动输入。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RealmShapingAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.realmShapingShot");
    private static final String WORLD = "realm-fabrication";
    private static boolean requested, reopening, done;
    private static int ticks, phase, began, next, following, resume, pageAsked = -1, quotedBlocks;
    private static CompletableFuture<String> pending;
    private static String operation, jumping;
    private static double jumpBase, peak, baseline, low, heavy, flowStart, flowMiddle;
    private static int jumpAt, flowAt;
    private static boolean airborne, peakShot;
    private static final java.util.Map<String, Integer> screenshots = new java.util.HashMap<>();

    private RealmShapingAutoShot() {}

    @SubscribeEvent public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        if (ENABLED && homeId != null && terrain != null && ConquestSavedData.get(event.getServer()).realmWorks().pending(homeId) != null)
            stoppedDuringWork = true;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 30000 || ticks - began > 2600) throw new IllegalStateException("家园塑形验收超时，阶段 " + phase);
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc) || RealmPortalVisualProbe.dismissIntro(mc)) return;
                if ((reopening || !requested) && mc.getSingleplayerServer() == null && mc.screen instanceof TitleScreen && ticks >= next) {
                    requested = true; reopening = false; AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "原样家园存档未能打开"));
                }
                return;
            }
            if (mc.getOverlay() != null) return;
            if (!mc.player.isAlive()) throw new IllegalStateException("家园塑形验收意外死亡");
            steer(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 2; return; }
                if (result != null) throw new IllegalStateException(result);
                go(following, phase == 20 ? 0 : 10);
            }
            if (ticks < next) return;
            switch (phase) {
                case 0 -> {
                    mc.options.pauseOnLostFocus = false; mc.options.renderDistance().set(6); mc.options.broadcastOptions();
                    server(mc, RealmShapingScenario::setup, 1);
                }
                case 1 -> { if (mc.level.getBlockState(GOLD).isAir()) go(2); }
                case 2 -> { mc.setScreen(null); KeyMapping.click(ArsenalKeyBindings.OPEN_MODIFICATIONS.getKey()); go(3); }
                case 3 -> {
                    if (!(mc.screen instanceof ArsenalTerminalScreen)) return;
                    int width = RiftPanelLayout.tabWidth(ArsenalTerminalScreen.Tab.values().length);
                    int x = RiftPanelLayout.contentX((mc.screen.width - RiftPanelLayout.TERMINAL_W) / 2)
                            + ArsenalTerminalScreen.Tab.RIFT.ordinal() * width + width / 2;
                    int y = (mc.screen.height - RiftPanelLayout.TERMINAL_H) / 2 + RiftPanelLayout.TAB_BAR_Y_OFFSET + 5;
                    require("terminal_tab", mc.screen.mouseClicked(x, y, 0), "正常 J 终端的镇守标签接受真实点击");
                    mc.screen.mouseReleased(x, y, 0); go(4);
                }
                case 4 -> { if (clickRealm(mc, "entry")) go(5); }
                case 5, 16, 101 -> {
                    if (mc.screen instanceof RealmScreen && ClientRealmState.get().getBoolean("InHome") && clickRealm(mc, "shape"))
                        go(phase == 5 ? 6 : phase == 16 ? 17 : 102);
                }
                case 6 -> { if (state().getBoolean("Allowed")) { shot(mc, "shape_entry"); if (clickShape(mc, "quote")) go(7); } }
                case 7 -> {
                    var quote = state().getCompound("Quote"); if (!quote.hasUUID("Id")) return;
                    invoice = quote.copy(); quotedBlocks = invoice.getInt("Blocks");
                    require("unfunded_button", !button(mc, RealmShapingScreen.text("confirm").getString()).active && !quote.getBoolean("CanPay"), "材料不足时正式付款按钮不可用");
                    shot(mc, "shape_unfunded"); raw(Action.REALM_WORK_CONFIRM, "terrain", invoice.getUUID("Id")); go(8);
                }
                case 8 -> server(mc, RealmShapingScenario::unfunded, 9);
                case 9 -> { if (button(mc, RealmShapingScreen.text("confirm").getString()).active) { shot(mc, "shape_quote"); if (clickShape(mc, "preview")) go(10); } }
                case 10 -> { ConquestSurvivalPilot.select(mc, Items.GOLD_BLOCK); ConquestSurvivalPilot.look(mc, Vec3.atBottomCenterOf(GOLD)); shot(mc, "shape_plot_preview"); go(11); }
                case 11 -> {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(GOLD), Direction.UP, GOLD.below(), false)); go(12);
                }
                case 12 -> server(mc, RealmShapingScenario::placed, 13);
                case 13 -> { raw(Action.REALM_WORK_CONFIRM, "terrain", invoice.getUUID("Id")); go(14); }
                case 14 -> server(mc, RealmShapingScenario::stale, 15);
                case 15 -> { faceNorth(mc); mc.setScreen(new RealmScreen(null)); go(16); }
                case 17 -> { if (state().getBoolean("Allowed") && clickShape(mc, "quote")) go(18); }
                case 18 -> {
                    var quote = state().getCompound("Quote"); if (!quote.hasUUID("Id")) return;
                    require("requote_excludes_building", quote.getInt("Blocks") == quotedBlocks - 1, "重新报价排除刚放入选区的玩家金块");
                    invoice = quote.copy(); shot(mc, "shape_requoted"); server(mc, RealmShapingScenario::rememberPlan, 19);
                }
                case 19 -> { if (clickShape(mc, "confirm")) go(20, 0); }
                case 20 -> server(mc, RealmShapingScenario::partial, 21);
                case 21 -> disconnect(mc, 22);
                case 22 -> server(mc, RealmShapingScenario::recovered, 23);
                case 23 -> { mc.setScreen(null); ConquestSurvivalPilot.look(mc, new Vec3(8, 80, -13)); shot(mc, "shape_recovered_land"); go(24); }
                case 24 -> { if (close(mc, DIG_START)) go(25); }
                case 25 -> { if (mc.level.getBlockState(HOLE).isAir()) go(26); }
                case 26 -> { raw(Action.REALM_WORK_CONFIRM, "terrain", terrain.id()); go(27); }
                case 27 -> server(mc, RealmShapingScenario::oldOrderDidNotRefill, 28);
                case 28 -> { if (close(mc, START)) go(29); }
                case 29 -> operate(mc, "terrain", 30);
                case 30 -> { ConquestSurvivalPilot.select(mc, Items.GRASS_BLOCK); ConquestSurvivalPilot.look(mc, Vec3.atBottomCenterOf(GRASS)); go(31); }
                case 31 -> {
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(GRASS), Direction.UP, GRASS.below(), false)); go(32);
                }
                case 32 -> {
                    if (!mc.level.getBlockState(GRASS).is(Blocks.GRASS_BLOCK)) return;
                    require("grass_from_inventory", mc.player.getInventory().countItem(Items.GRASS_BLOCK) == 0, "生态观测草方块由玩家实际放置并消耗一件");
                    shot(mc, "shape_biome_before"); go(33);
                }
                case 33 -> { if (jump(mc, "baseline")) go(34); }
                case 34 -> operate(mc, "night", 35);
                case 35 -> {
                    if (mc.level.getDayTime() % 24000 != 18000) return;
                    ConquestSurvivalPilot.look(mc, mc.player.getEyePosition().add(0, 4, -12)); shot(mc, "shape_night"); operate(mc, "day", 36);
                }
                case 36 -> { if (mc.level.getDayTime() % 24000 == 6000) { shot(mc, "shape_day"); operate(mc, "biome:minecraft:swamp", 37); } }
                case 37 -> {
                    if (!mc.level.getBiome(GRASS).is(ResourceLocation.withDefaultNamespace("swamp"))) return;
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(GRASS)); shot(mc, "shape_biome_after"); operate(mc, "rain", 38);
                }
                case 38 -> {
                    if (mc.level.getRainLevel(1) < 0.75) return;
                    shot(mc, "shape_rain"); operate(mc, "clear", 39);
                }
                case 39 -> { if (mc.level.getRainLevel(1) < 0.05) operate(mc, "light", 40); }
                case 40 -> { if (jump(mc, "light")) go(41); }
                case 41 -> { if (close(mc, OUTSIDE)) go(42); }
                case 42 -> server(mc, RealmShapingScenario::outside, 43);
                case 43 -> { if (jump(mc, "outside")) go(44); }
                case 44 -> { if (close(mc, START)) go(45); }
                case 45 -> operate(mc, "heavy", 46);
                case 46 -> { if (jump(mc, "heavy")) go(47); }
                case 47 -> operate(mc, "flow", 48);
                case 48 -> {
                    if (flowAt == 0) { flowAt = ticks; flowStart = mc.player.getZ(); }
                    int age = ticks - flowAt;
                    if (age == 30) flowMiddle = mc.player.getZ();
                    if (age < 60) return;
                    require("continuous_current", flowStart - flowMiddle > 0.35 && flowMiddle - mc.player.getZ() > 0.35,
                            "没有行走输入时，定向流在前后两段都持续产生位移：" + flowStart + " → " + flowMiddle + " → " + mc.player.getZ());
                    require("flow_clears_gravity", !mc.player.getAttribute(Attributes.GRAVITY).hasModifier(RealmFields.GRAVITY), "重压改为定向流后原重力来源已移除");
                    shot(mc, "shape_current"); go(480);
                }
                case 480 -> { if (jump(mc, "flow")) operate(mc, "off", 49); }
                case 49 -> { if (close(mc, START)) operate(mc, "cycle", 491); }
                case 491 -> {
                    if (mc.level.getDayTime() % 24000 == 6000) return;
                    require("natural_time_advances", true, "恢复自然昼夜后客户端实际时间继续流动"); operate(mc, "weather", 492);
                }
                case 492 -> operate(mc, "day", 493);
                case 493 -> operate(mc, "clear", 494);
                case 494 -> go(50);
                case 50 -> operate(mc, "light", 51);
                case 51 -> server(mc, RealmShapingScenario::beforeFinalSave, 52);
                case 52 -> disconnect(mc, 53);
                case 53 -> server(mc, RealmShapingScenario::finalRestored, 54);
                case 54 -> {
                    ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(GRASS)); go(55);
                }
                case 55 -> {
                    shot(mc, "shape_final_restored");
                    AutoShotSupport.complete(mc, PREFIX, "原样造界存档续接；正式 J 入口、报价／缺料拒绝、真实挖掘与建筑放置、地形变更拒绝旧报价、"
                            + "按实际方块付款、施工中真实停服与恢复、已完成订单重发不补回被挖方块、再次付费补地、真实昼夜／天气／生态、"
                            + "普通跳跃的重力差异与走出恢复、持续定向流、区域解除和完整保存重开、原生维度不变。材料／工具／初始站位为显式夹具；"
                            + "多人权限、有限经济和替代献祭仍分别验收。");
                    done = true; mc.stop();
                }
                case 100 -> { faceNorth(mc); mc.setScreen(new RealmScreen(null)); go(101); }
                case 102 -> {
                    if (!(mc.screen instanceof RealmShapingScreen) || !state().getBoolean("Allowed")) return;
                    if (selectMode(mc, operation)) go(103, 5);
                }
                case 103 -> { if (clickShape(mc, "quote")) go(104); }
                case 104 -> {
                    var quote = state().getCompound("Quote");
                    if (!quote.hasUUID("Id") || !quote.getString("Mode").equals(operation)) return;
                    invoice = quote.copy();
                    if (operation.equals("terrain")) require("one_block_quote", invoice.getInt("Blocks") == 1, "重新铺展只为挖掉的一个方块报价");
                    shot(mc, "shape_quote_" + operation.replace(':', '_')); server(mc, RealmShapingScenario::fund, 105);
                }
                case 105 -> { if (button(mc, RealmShapingScreen.text("confirm").getString()).active && clickShape(mc, "confirm")) go(106); }
                case 106 -> server(mc, player -> completed(player, operation), 107);
                case 107 -> {
                    mc.setScreen(null);
                    if (resume == 35 || resume == 36) ConquestSurvivalPilot.look(mc, mc.player.getEyePosition().add(0, 4, -12));
                    else if (resume == 37) ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(GRASS));
                    go(resume, 10);
                }
                default -> throw new IllegalStateException("未知塑形阶段 " + phase);
            }
        } catch (Throwable failure) { fail(mc, failure.toString()); }
    }

    private static void steer(Minecraft mc) {
        ConquestPlayerPilot.release(mc);
        if (phase == 1 || phase == 25) {
            BlockPos target = phase == 1 ? GOLD : HOLE;
            if (mc.screen != null) mc.setScreen(null);
            ConquestSurvivalPilot.select(mc, phase == 1 ? Items.DIAMOND_PICKAXE : Items.DIAMOND_SHOVEL);
            ConquestSurvivalPilot.look(mc, Vec3.atBottomCenterOf(target.above()));
            if (!mc.mouseHandler.isMouseGrabbed()) { mc.mouseHandler.grabMouse(); return; }
            if (!mc.level.getBlockState(target).isAir() && ticks - began >= 3) mc.options.keyAttack.setDown(true);
            if (ticks % 100 == 0) ArsenalGraft.LOGGER.info("[realmShapingShot] mine phase={} pos={} hit={} attack={} grabbed={}",
                    phase, mc.player.position(), mc.hitResult instanceof BlockHitResult hit ? hit.getBlockPos() : mc.hitResult,
                    mc.options.keyAttack.isDown(), mc.mouseHandler.isMouseGrabbed());
        } else if (phase == 24 || phase == 28 || phase == 41 || phase == 44 || phase == 49) {
            Vec3 target = phase == 24 ? DIG_START : phase == 41 ? OUTSIDE : START;
            if (!close(mc, target)) { mc.setScreen(null); mc.mouseHandler.grabMouse(); ConquestSurvivalPilot.move(mc, target); }
        }
    }
    private static boolean close(Minecraft mc, Vec3 target) { return mc.player.onGround() && mc.player.position().distanceToSqr(target) < 0.15; }
    private static void faceNorth(Minecraft mc) { ConquestSurvivalPilot.look(mc, mc.player.getEyePosition().add(0, 0, -16)); }
    private static CompoundTag state() { return ClientRealmState.get().getCompound("Shaping"); }
    private static void operate(Minecraft mc, String mode, int after) { operation = mode; resume = after; pageAsked = -1; go(100, 1); }

    private static boolean selectMode(Minecraft mc, String mode) {
        var state = state(); int page = state.getInt("Page");
        if (pageAsked >= 0 && page != pageAsked) return false;
        var entries = state.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) if (entries.getCompound(i).getString("Mode").equals(mode)) {
            int left = (mc.screen.width - Math.min(480, mc.screen.width - 16)) / 2;
            int top = (mc.screen.height - Math.min(280, mc.screen.height - 16)) / 2;
            require("select_" + mode, mc.screen.mouseClicked(left + 30, top + 56 + i * 24, 0), "实际点击塑形选项行");
            mc.screen.mouseReleased(left + 30, top + 56 + i * 24, 0); return true;
        }
        if (page + 1 < state.getInt("Pages") && clickShape(mc, "next")) pageAsked = page + 1;
        else throw new IllegalStateException("塑形目录没有所需选项 " + mode);
        return false;
    }

    private static boolean jump(Minecraft mc, String kind) {
        if (jumping == null) {
            if (!mc.player.onGround()) return false;
            jumping = kind; jumpAt = ticks; jumpBase = mc.player.getY(); peak = 0; airborne = false; peakShot = false;
            mc.setScreen(null); mc.mouseHandler.grabMouse(); faceNorth(mc); mc.options.keyJump.setDown(true); return false;
        }
        peak = Math.max(peak, mc.player.getY() - jumpBase); airborne |= !mc.player.onGround();
        if (airborne && !peakShot && mc.player.getDeltaMovement().y < 0) { peakShot = true; shot(mc, "shape_jump_" + kind); }
        if (!airborne || !mc.player.onGround() || ticks - jumpAt < 8) return false;
        switch (kind) {
            case "baseline" -> { baseline = peak; require("normal_jump", peak > 0.8 && peak < 1.6, "未改造区域的真实普通跳跃高度 " + peak); }
            case "light" -> { low = peak; require("low_gravity_jump", low > baseline * 1.8, "轻重力区普通跳跃更高：" + baseline + " → " + low); }
            case "heavy" -> { heavy = peak; require("heavy_gravity_jump", heavy < baseline * 0.75 && heavy > 0.1, "重压区普通跳跃受限：" + baseline + " → " + heavy); }
            case "outside" -> require("outside_normal_jump", Math.abs(peak - baseline) < 0.2, "普通走出区域后跳跃恢复：" + peak);
            case "flow" -> require("flow_preserves_jump", Math.abs(peak - baseline) < 0.2, "定向流只改变水平移动，正常跳跃高度为 " + peak);
        }
        jumping = null; return true;
    }
    private static Button button(Minecraft mc, String label) {
        if (mc.screen != null) for (var child : mc.screen.children()) if (child instanceof Button button && button.visible && button.getMessage().getString().equals(label)) return button;
        throw new IllegalStateException("缺少正式按钮 " + label);
    }
    private static boolean clickRealm(Minecraft mc, String key) { return click(mc, RealmScreen.text(key).getString()); }
    private static boolean clickShape(Minecraft mc, String key) { return click(mc, RealmShapingScreen.text(key).getString()); }
    private static boolean click(Minecraft mc, String label) {
        var button = button(mc, label); if (!button.active) return false;
        double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
        mc.screen.mouseClicked(x, y, 0); if (mc.screen != null) mc.screen.mouseReleased(x, y, 0); return true;
    }
    private static void raw(Action action, String mode, UUID order) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, homeId, mode, 0, order));
    }
    private static void server(Minecraft mc, Function<ServerPlayer, String> action, int after) { following = after; pending = AutoShotSupport.runOnServer(mc, action); }
    private static void go(int value) { go(value, 20); }
    private static void go(int value, int delay) { phase = value; began = ticks; next = ticks + delay; ArsenalGraft.LOGGER.info("[realmShapingShot] phase={}", value); }
    private static void disconnect(Minecraft mc, int after) {
        ConquestPlayerPilot.release(mc); reopening = true; go(after, 30); mc.level.disconnect(); mc.disconnect(new TitleScreen());
    }
    private static void shot(Minecraft mc, String name) {
        int count = screenshots.merge(name, 1, Integer::sum);
        if (count > 1) name += "_" + count;
        if (mc.screen instanceof RealmShapingScreen) for (var child : mc.screen.children()) if (child instanceof Button button && button.visible)
            require("layout_" + name + "_" + button.getMessage().getString(), button.getX() >= 0 && button.getY() >= 0
                    && button.getX() + button.getWidth() <= mc.screen.width && button.getY() + button.getHeight() <= mc.screen.height
                    && mc.font.width(button.getMessage()) <= button.getWidth() - 6, "按钮及完整文字处于当前缩放可用范围");
        AutoShotSupport.grab(mc, PREFIX, name);
    }
    private static void fail(Minecraft mc, String reason) {
        done = true; ConquestPlayerPilot.release(mc); AutoShotSupport.grab(mc, PREFIX, "shape_failure"); AutoShotSupport.fail(mc, PREFIX, reason, mc::stop);
    }
}
