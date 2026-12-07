package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.network.ModificationDataSync;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** 隔离验收专用虚拟玩家与构筑夹具：独立于任何外部对战模组，仅编译进 validation 源集。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
final class ValidationDuelFixture {
    private static final Map<UUID, ServerPlayer> BOTS = new ConcurrentHashMap<>();
    private static final AtomicLong SEQ = new AtomicLong();

    private ValidationDuelFixture() {
    }

    static ServerPlayer spawn(ServerPlayer observer, String baseName, String loadoutJson) {
        MinecraftServer server = observer.server;
        ServerLevel level = server.overworld();
        long seq = SEQ.incrementAndGet();
        String name = (baseName.length() > 14 ? baseName.substring(0, 14) : baseName) + "_" + seq;
        UUID uuid = new UUID(0x4d55454cL, seq);
        GameProfile profile = new GameProfile(uuid, name);
        ClientInformation info = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 0,
                HumanoidArm.RIGHT, false, true);
        ServerPlayer bot = new ServerPlayer(server, level, profile, info);
        Connection connection = new SilentConnection();
        bot.connection = new SilentNetHandler(server, connection, bot);
        server.getPlayerList().placeNewPlayer(connection, bot, CommonListenerCookie.createInitial(profile, false));
        BOTS.put(uuid, bot);
        apply(bot, loadoutJson);
        bot.setGameMode(GameType.SURVIVAL);
        return bot;
    }

    static void apply(ServerPlayer player, String loadoutJson) {
        JsonObject root = JsonParser.parseString(loadoutJson).getAsJsonObject();
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.clearAllModifications(player);

        List<ModificationTemplate> templates = new ArrayList<>();
        if (root.has("templates") && root.get("templates").isJsonArray()) {
            for (JsonElement element : root.getAsJsonArray("templates")) {
                ResourceLocation id = templateId(element.getAsString());
                ModificationTemplate template = id != null ? ModificationRegistry.getTemplate(id) : null;
                if (template != null) {
                    templates.add(template);
                }
            }
        }
        templates.sort(Comparator.comparingInt(t -> t.getExpandsSlots().isEmpty() ? 1 : 0));
        for (ModificationTemplate template : templates) {
            ModificationRegistry.grantModification(player, template.getId());
        }

        if (root.has("mainHand") && !root.get("mainHand").isJsonNull()) {
            String mainHandId = root.get("mainHand").getAsString();
            ResourceLocation rl = ResourceLocation.tryParse(mainHandId);
            if (rl != null && BuiltInRegistries.ITEM.containsKey(rl)) {
                player.getInventory().setItem(player.getInventory().selected, new ItemStack(BuiltInRegistries.ITEM.get(rl)));
            }
        }

        MechanicalArmWeaponCache.invalidate(player.getUUID());
        ModificationDataSync.sync(player, "validation fixture");
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer bot : BOTS.values()) {
            MinecraftServer server = bot.getServer();
            if (server != null) {
                try {
                    server.getPlayerList().remove(bot);
                } catch (Exception ignored) {
                }
            }
            try {
                bot.remove(Entity.RemovalReason.DISCARDED);
            } catch (Exception ignored) {
            }
        }
        BOTS.clear();
    }

    @Nullable
    private static ResourceLocation templateId(String raw) {
        ResourceLocation rl = ResourceLocation.tryParse(raw);
        if (rl == null) {
            return null;
        }
        return raw.contains(":") ? rl : ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, raw);
    }

    private static final class SilentConnection extends Connection {
        private SilentConnection() {
            super(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(this);
            NetworkRegistry.configureMockConnection(this);
        }

        @Override public void send(Packet<?> packet) {}
        @Override public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
        @Override public void send(Packet<?> packet, @Nullable PacketSendListener listener, boolean flush) {}
        @Override public void disconnect(Component reason) {}
        @Override public void disconnect(DisconnectionDetails details) {}
        @Override public boolean isConnected() { return true; }
        @Override public boolean isConnecting() { return false; }
        @Override public String getLoggableAddress(boolean logIPs) { return "validation-bot"; }
        @Nullable @Override public Channel channel() { return super.channel(); }
        @Override public void tick() {}
        @Override public void setReadOnly() {}
    }

    private static final class SilentNetHandler extends ServerGamePacketListenerImpl {
        private SilentNetHandler(MinecraftServer server, Connection connection, ServerPlayer player) {
            super(server, connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override public void tick() {}
        @Override public void resetPosition() {}
        @Override public void disconnect(Component message) {}
    }
}
