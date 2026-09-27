package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 两个真实客户端只连接本机隔离服务器；第二客户端轮换三个离线测试身份。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestMultiplayerAutoShot {
    static final String PREFIX = "conquestMultiplayerShot";
    static final String WORLD = "conquest-multiplayer";
    static final Path SHARED = Path.of(System.getProperty("arsenalgraft.conquestMultiplayerDir", "validation/multiplayer"));
    static final int PORT = Integer.getInteger("arsenalgraft.conquestMultiplayerPort", 28621);
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestMultiplayerShot");
    private static final boolean GUEST = "guest".equals(System.getProperty("arsenalgraft.conquestMultiplayerRole", "host"));
    private static final ConquestPlayerPilot PILOT = new ConquestPlayerPilot();
    private static int ticks, phase, next, guestCommand = -1, reconnectAt;
    private static boolean requested, done, reopening, guestTcp;
    private static CompletableFuture<String> pending;

    private ConquestMultiplayerAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 36000) throw new IllegalStateException("多人验收超时，阶段 " + phase);
            if (GUEST) { guest(mc); return; }
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (reopening && mc.getSingleplayerServer() == null && ticks >= next) {
                    reopening = false;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重开返回菜单"));
                } else if (!requested && mc.screen instanceof TitleScreen) {
                    requested = true; AutoShotSupport.createFreshWorld(mc, WORLD);
                }
                return;
            }
            configure(mc);
            playBattle(mc, false);
            attack(mc, ConquestMultiplayerScenarios.attackId);
            ConquestMultiplayerScenarios.clientTick(mc);
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 5; return; }
                if (result != null) throw new IllegalStateException(result);
                phase++; next = ticks + 10;
                if (phase == 3 && Boolean.getBoolean("arsenalgraft.conquestMultiplayerPvPOnly")) phase = 6;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            if (phase == ConquestMultiplayerScenarios.RESTART) {
                phase++; reopening = true; next = ticks + 40;
                mc.level.disconnect(); mc.disconnect(new TitleScreen());
            } else if (phase == ConquestMultiplayerScenarios.COMPLETE) {
                AutoShotSupport.grab(mc, PREFIX, "multiplayer_complete");
                command(phase, "ConquestGuestB", "finish", false, null);
                AutoShotSupport.complete(mc, PREFIX, "两个真实客户端，本机 TCP、"
                        + (Boolean.getBoolean("arsenalgraft.conquestMultiplayerPvPOnly") ? "资格夹具（跳过双前线战斗）、" : "双前线实战、")
                        + "四身份产权、合作献祭、断线身体承伤／装备／药水／死亡及停服重开；原料和额外身份资格为明确夹具");
                done = true; mc.stop();
            } else pending = AutoShotSupport.runOnServer(mc, player -> ConquestMultiplayerScenarios.step(player, phase));
        } catch (Throwable error) { fail(mc, error.toString()); }
    }

    private static void configure(Minecraft mc) {
        if (ticks % 100 != 0) return;
        mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.pauseOnLostFocus = false; mc.options.broadcastOptions();
        AutoShotSupport.configureGuiScale(mc);
    }

    private static void guest(Minecraft mc) throws Exception {
        Path control = SHARED.resolve("control.json");
        if (!Files.exists(control) || mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
        JsonObject order = JsonParser.parseString(Files.readString(control, StandardCharsets.UTF_8)).getAsJsonObject();
        int id = order.get("step").getAsInt();
        String name = order.get("name").getAsString(), action = order.get("action").getAsString();
        if (action.equals("abort")) throw new IllegalStateException("主机验收失败，第二客户端同步退出");
        if (action.equals("finish")) {
            AutoShotSupport.check(PREFIX, "guest_connected_over_tcp", guestTcp,
                    "第二客户端全程通过回环 TCP 连接（非内存连接），并完成四身份中的三个角色");
            AutoShotSupport.complete(mc, PREFIX, "真实第二客户端完成四身份中的三个角色，全部网络只连接 127.0.0.1");
            done = true; mc.stop(); return;
        }
        if (!order.get("connect").getAsBoolean()) {
            if (mc.level != null) { mc.level.disconnect(); mc.disconnect(new TitleScreen()); }
            ack(id); guestCommand = id; return;
        }
        if (!mc.getUser().getName().equals(name)) {
            if (mc.level != null) { mc.level.disconnect(); mc.disconnect(new TitleScreen()); }
            // 测试身份只存在于不鉴权的回环接口；不读取或改写启动器凭据。
            var field = Minecraft.class.getDeclaredField("user"); field.setAccessible(true);
            field.set(mc, new User(name, offline(name), "validation", Optional.empty(), Optional.empty(), User.Type.LEGACY));
            reconnectAt = ticks + 20;
        }
        if (mc.player == null || mc.level == null) {
            if (ticks >= reconnectAt && !(mc.screen instanceof ConnectScreen)) {
                reconnectAt = ticks + 100;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("隔离多人验收", address, ServerData.Type.OTHER), false, null);
            }
            return;
        }
        configure(mc);
        guestTcp = mc.getConnection() != null && !mc.getConnection().getConnection().isMemoryConnection();
        if (!mc.player.isAlive()) { mc.player.respawn(); return; }
        if (action.equals("fight")) playBattle(mc, true); else ConquestPlayerPilot.release(mc);
        if (guestCommand == id) return;
        if (order.has("packets")) for (var element : order.getAsJsonArray("packets")) send(element.getAsJsonObject());
        guestCommand = id; ack(id);
    }

    static void playBattle(Minecraft mc, boolean secondFront) {
        var state = ClientConquestState.snapshot();
        var battle = state.getCompound("Battle");
        var core = state.getCompound("Core");
        if (mc.player == null || mc.level == null || core.isEmpty() || battle.isEmpty() || battle.getBoolean("Done")) {
            ConquestPlayerPilot.release(mc); return;
        }
        int[] fronts = battle.getIntArray("Fronts");
        if (fronts.length == 0) return;
        int front = fronts[secondFront && fronts.length > 1 && battle.getInt("Wave") < 3 ? 1 : 0];
        PILOT.play(mc, CoreRecord.loadLayout(core.getCompound("Layout")), front, battle.getInt("Prelude"));
    }

    private static void attack(Minecraft mc, int id) {
        if (id < 0 || mc.level == null || mc.player == null || !mc.player.isAlive()) return;
        var target = mc.level.getEntity(id);
        if (target == null || !target.isAlive()) return;
        Vec3 delta = target.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
        mc.options.keyUp.setDown(mc.player.distanceToSqr(target) > 5);
        mc.options.keyJump.setDown(mc.player.horizontalCollision && mc.player.onGround());
        if (mc.player.canInteractWithEntity(target, 0) && mc.player.hasLineOfSight(target)
                && mc.player.getAttackStrengthScale(0) >= 0.99F) {
            mc.gameMode.attack(mc.player, target); mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    static UUID offline(String name) { return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)); }

    static void command(int step, String name, String action, boolean connect, com.google.gson.JsonArray packets) throws Exception {
        JsonObject value = new JsonObject(); value.addProperty("step", step); value.addProperty("name", name);
        value.addProperty("action", action); value.addProperty("connect", connect);
        if (packets != null) value.add("packets", packets);
        write("control", value);
    }

    static void ack(int step) throws Exception {
        JsonObject value = new JsonObject(); value.addProperty("step", step); write("ack", value);
    }

    private static void write(String name, JsonObject value) throws Exception {
        Files.createDirectories(SHARED);
        // 并发客机（3 个 idle）会同时写同一个 ack：临时文件名必须各自唯一，
        // 否则先完成的那个会把临时文件移走，其余客机在 ATOMIC_MOVE 上抛 NoSuchFileException。
        Path temporary = SHARED.resolve(name + "." + UUID.randomUUID() + ".tmp");
        Files.writeString(temporary, value.toString(), StandardCharsets.UTF_8);
        Files.move(temporary, SHARED.resolve(name + ".json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    static boolean acknowledged(int step) throws Exception {
        Path ack = SHARED.resolve("ack.json");
        return Files.exists(ack) && JsonParser.parseString(Files.readString(ack, StandardCharsets.UTF_8)).getAsJsonObject().get("step").getAsInt() == step;
    }

    static void send(JsonObject row) {
        PacketDistributor.sendToServer(new ConquestActionPacket(ConquestActionPacket.Action.valueOf(row.get("action").getAsString()),
                row.get("value").getAsInt(), UUID.fromString(row.get("target").getAsString()), row.get("key").getAsString(),
                row.get("amount").getAsLong(), UUID.fromString(row.get("order").getAsString())));
    }

    private static void fail(Minecraft mc, String message) {
        done = true; ConquestPlayerPilot.release(mc);
        if (!GUEST) try { command(-1, "ConquestGuestB", "abort", false, null); } catch (Exception ignored) {}
        AutoShotSupport.grab(mc, PREFIX, "failure_context");
        AutoShotSupport.fail(mc, PREFIX, message, mc::stop);
    }
}
