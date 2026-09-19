package com.arsenalgraft.client;

import com.arsenalgraft.client.gui.RealmScreen;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.realm.RealmPortalBridge;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

import static com.arsenalgraft.client.RealmMultiplayerScenario.*;

/** 两端共用实际界面、物品交互与步行输入；不从客户端改写服务器权限或库存。 */
final class RealmMultiplayerClient {
    private static int age, stage, arrived;
    private static boolean portalSeen;
    private static Vec3 origin;
    private RealmMultiplayerClient() {}

    static void reset() { age = stage = arrived = 0; portalSeen = false; origin = null; }
    static void tick() { age++; }
    static void menu(Minecraft mc) { if (!(mc.screen instanceof RealmScreen)) mc.setScreen(new RealmScreen(null)); }

    static boolean access(Minecraft mc, UUID world, String name, String role) {
        menu(mc);
        var state = ClientRealmState.get();
        if (!state.getString("View").equals("access")) {
            if (!select(mc, world)) return false;
            click(mc, "access"); return false;
        }
        for (var child : mc.screen.children()) if (child instanceof EditBox field && field.visible) {
            if (!field.getValue().equals(name)) {
                field.setValue(""); mc.screen.setFocused(field); field.setFocused(true);
                for (char letter : name.toCharArray()) mc.screen.charTyped(letter, 0);
                return false;
            }
        }
        return click(mc, role);
    }

    static boolean select(Minecraft mc, UUID world) {
        var state = ClientRealmState.get();
        if (!state.getString("View").equals("worlds")) { click(mc, "worlds"); return false; }
        var selected = state.getCompound("Selected");
        if (selected.hasUUID("Id") && selected.getUUID("Id").equals(world)) return true;
        var rows = state.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) if (rows.getCompound(i).getUUID("Id").equals(world)) {
            int left = (mc.screen.width - Math.min(480, mc.screen.width - 16)) / 2;
            int top = (mc.screen.height - Math.min(280, mc.screen.height - 16)) / 2;
            mc.screen.mouseClicked(left + 35, top + 64 + i * 28, 0);
            mc.screen.mouseReleased(left + 35, top + 64 + i * 28, 0); return false;
        }
        return false;
    }

    static boolean visit(Minecraft mc, JsonObject data, boolean enter, String label) {
        ResourceKey<Level> world = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(data.get("world").getAsString()));
        if (mc.level.dimension().equals(world)) {
            ConquestPlayerPilot.release(mc);
            if (mc.player.onGround() && ++arrived >= 10) { shot(mc, label + "_arrived"); return true; }
            return false;
        }
        var gate = ClientRealmState.get().getCompound("Gate");
        if (gate.isEmpty() || !gate.getString("To").equals(world.location().toString())) {
            if (stage == 0) {
                menu(mc);
                if (select(mc, UUID.fromString(data.get("home").getAsString())) && click(mc, "open")) stage = 1;
            } else if (age % 20 == 0) sync();
            return false;
        }
        if (!enter) return true;
        if (mc.screen != null) mc.setScreen(null);
        mc.mouseHandler.grabMouse();
        if (age % 20 == 0) sync();
        Vec3 at = Vec3.atBottomCenterOf(BlockPos.of(gate.getLong("Feet")));
        Direction normal = Direction.byName(gate.getString("Normal"));
        ConquestSurvivalPilot.look(mc, at.add(0, 2, 0));
        if (!gate.getBoolean("Ready")) return false;
        if (!portalSeen) {
            if (RealmPortalBridge.available()) {
                var remote = qouteall.imm_ptl.core.ClientWorldLoader.getOptionalWorld(world);
                BlockPos floor = BlockPos.of(gate.getLong("Destination")).below();
                if (remote == null || remote.getBlockState(floor).isAir()
                        || !RealmPortalVisualProbe.ready(world, floor, remote.getBlockState(floor).getBlock())) return false;
            }
            shot(mc, label + "_gate"); portalSeen = true;
        }
        ConquestSurvivalPilot.move(mc, at.subtract(Vec3.atLowerCornerOf(normal.getNormal()).scale(2)));
        return false;
    }

    static boolean act(Minecraft mc, String action, JsonObject data, String label) {
        tick(); ConquestPlayerPilot.release(mc);
        return switch (action) {
            case "visit" -> visit(mc, data, true, label);
            case "open_wait" -> visit(mc, data, false, label);
            case "close_gate" -> {
                if (stage == 0) { menu(mc); if (click(mc, "close_gate")) stage = 1; }
                yield stage == 1 && age >= 10 && ClientRealmState.get().getCompound("Gate").isEmpty();
            }
            case "stranger", "revoked_list", "rejoin_revoked" -> stranger(mc, data, action);
            case "guest_actions" -> guestActions(mc, data);
            case "build" -> build(mc);
            case "stale_container" -> stale(mc, data);
            case "recall_move", "recall_wait", "recall_success" -> recall(mc, action);
            case "recall_interrupted" -> age >= 25 && !ClientRealmState.get().getBoolean("Returning");
            case "void_return" -> mc.level.dimension().equals(Level.OVERWORLD) && mc.player.onGround() && age >= 20;
            default -> age >= 15;
        };
    }

    private static boolean stranger(Minecraft mc, JsonObject data, String action) {
        if (!mc.level.dimension().equals(Level.OVERWORLD)) return false;
        menu(mc);
        if (age < 10 || !ClientRealmState.get().getString("View").equals("worlds")) return false;
        if (stage == 0) {
            check("private_list_" + action, ClientRealmState.get().getInt("Total") == 0,
                    "未获访问授权的第二客户端看不到任何私人世界");
            send(Action.REALM_OPEN, UUID.fromString(data.get("home").getAsString()), ""); stage = 1;
        }
        if (age == 20) send(Action.REALM_BUILDER, UUID.fromString(data.get("home").getAsString()), GUEST);
        if (age == 30) send(Action.REALM_OPEN, UUID.fromString(data.get("other").getAsString()), "");
        return age >= 50;
    }

    private static boolean guestActions(Minecraft mc, JsonObject data) {
        if (mc.screen != null) mc.setScreen(null);
        mc.mouseHandler.grabMouse();
        if (age <= 25) {
            ConquestSurvivalPilot.select(mc, Items.DIAMOND_SHOVEL); ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(DIRT));
            if (age == 1) mc.gameMode.startDestroyBlock(DIRT, Direction.UP);
            else mc.gameMode.continueDestroyBlock(DIRT, Direction.UP);
        }
        if (age == 26) mc.gameMode.stopDestroyBlock();
        if (age == 40) { ConquestSurvivalPilot.select(mc, Items.GOLD_BLOCK); use(mc, PLACE.below(), Direction.UP); }
        if (age == 55) use(mc, CHEST, Direction.SOUTH);
        if (age == 70) {
            var pig = mc.level.getEntity(data.get("pig").getAsInt());
            check("visitor_target_synced", pig != null, "真实客机已收到待保护生物");
            ConquestSurvivalPilot.select(mc, Items.WOODEN_SWORD); ConquestSurvivalPilot.look(mc, pig.getBoundingBox().getCenter());
            mc.gameMode.attack(mc.player, pig); mc.player.swing(InteractionHand.MAIN_HAND);
        }
        if (age >= 85 && age < 123) {
            ConquestSurvivalPilot.select(mc, Items.APPLE); mc.player.setXRot(-80);
            if (age == 85) mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            mc.options.keyUse.setDown(true);
        } else mc.options.keyUse.setDown(false);
        if (age == 107) shot(mc, "guest_food_allowed");
        if (age == 140) { ConquestSurvivalPilot.select(mc, Items.EMERALD); mc.player.setXRot(80); }
        if (age == 145) mc.player.drop(false);
        if (age == 155) {
            var drops = mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    mc.player.getBoundingBox().inflate(4), item -> item.getItem().is(Items.EMERALD));
            check("visitor_emerald_tossed", mc.player.getInventory().countItem(Items.EMERALD) == 1
                    && drops.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                    "选中物品同步后真实丢出绿宝石，客机收到一颗仍有拾取延迟的实际掉落");
        }
        if (age == 240) {
            check("visitor_own_drop", mc.player.getInventory().countItem(Items.EMERALD) == 2,
                    "访客真实丢出一颗绿宝石，拾取延迟后取回自己的物品");
            check("visitor_prediction_restored", mc.player.getInventory().countItem(Items.GOLD_BLOCK) == 8,
                    "服务端拒绝访客放置后纠正客户端预测消耗，手中材料数量与服务器一致");
            ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(CHEST)); shot(mc, "guest_protected_objects");
        }
        return age >= 240;
    }

    private static boolean build(Minecraft mc) {
        if (age <= 15) {
            ConquestSurvivalPilot.select(mc, Items.DIAMOND_SHOVEL); ConquestSurvivalPilot.look(mc, Vec3.atCenterOf(DIRT));
            if (age == 1) mc.gameMode.startDestroyBlock(DIRT, Direction.UP);
            else mc.gameMode.continueDestroyBlock(DIRT, Direction.UP);
        }
        if (age == 16) mc.gameMode.stopDestroyBlock();
        if (age == 25) { ConquestSurvivalPilot.select(mc, Items.GOLD_BLOCK); use(mc, PLACE.below(), Direction.UP); }
        if (age == 40) use(mc, CHEST, Direction.SOUTH);
        if (age > 40 && stage == 0 && mc.player.containerMenu != mc.player.inventoryMenu) {
            mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, 0, 0, ClickType.QUICK_MOVE, mc.player); stage = age;
        }
        if (stage > 0 && age >= stage + 20) { shot(mc, "guest_builder_container"); return true; }
        return false;
    }

    private static boolean stale(Minecraft mc, JsonObject data) {
        if (age < 15) return false;
        if (stage == 0) {
            check("downgrade_closed_container", mc.player.containerMenu == mc.player.inventoryMenu,
                    "建设者降为访客后，已打开的真实箱子菜单立即关闭");
            mc.gameMode.handleInventoryMouseClick(data.get("container").getAsInt(), 1, 0, ClickType.QUICK_MOVE, mc.player); stage = 1;
        }
        return age >= 35;
    }

    private static boolean recall(Minecraft mc, String action) {
        if (action.equals("recall_success") && mc.level.dimension().equals(Level.OVERWORLD))
            return mc.player.onGround() && ++arrived >= 10;
        if (stage == 0) {
            menu(mc);
            if (click(mc, "escape")) { origin = mc.player.position(); stage = age; }
            return false;
        }
        if (action.equals("recall_move")) {
            if (mc.player.position().distanceToSqr(origin) < 9) ConquestSurvivalPilot.move(mc, origin.add(4, 0, 0));
            return age >= stage + 45 && mc.player.position().distanceToSqr(origin) > 2.25;
        }
        return action.equals("recall_wait") && age >= stage + 6 && ClientRealmState.get().getBoolean("Returning");
    }

    private static void use(Minecraft mc, BlockPos block, Direction face) {
        Vec3 hit = Vec3.atCenterOf(block).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
        ConquestSurvivalPilot.look(mc, hit);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, block, false));
    }

    static boolean click(Minecraft mc, String key) {
        if (mc.screen == null) return false;
        String label = RealmScreen.text(key).getString();
        for (var child : mc.screen.children()) if (child instanceof Button button && button.visible && button.active
                && button.getMessage().getString().equals(label)) {
            double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
            mc.screen.mouseClicked(x, y, 0); if (mc.screen != null) mc.screen.mouseReleased(x, y, 0); return true;
        }
        return false;
    }

    static void sync() { PacketDistributor.sendToServer(new ConquestActionPacket(Action.REALM_SYNC, 0, new UUID(0, 0), "worlds", 6, UUID.randomUUID())); }
    static void send(Action action, UUID target, String key) { PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target, key, 0, UUID.randomUUID())); }
    static void shot(Minecraft mc, String name) { AutoShotSupport.grab(mc, PREFIX, name); }
}
