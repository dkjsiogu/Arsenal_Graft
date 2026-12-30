package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.OrganCapabilityResolver;
import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.realm.HomeCreatorRuntime;
import com.arsenalgraft.realm.RealmProtection;
import com.arsenalgraft.realm.SovereignDecree;
import com.arsenalgraft.realm.SovereignDecreeRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 意志塑世与维度主权法令 C2S 请求包。 */
public record WillWorldPacket(Action action, String arg) implements CustomPacketPayload {

    public enum Action {
        SYNC,
        BRIDGE,
        PLATFORM,
        BIOME,
        UNDO,
        SET_SKY,
        SET_GRAVITY,
        TOGGLE_SANCTUARY
    }

    public static final CustomPacketPayload.Type<WillWorldPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "will_world"));

    public static final StreamCodec<FriendlyByteBuf, WillWorldPacket> STREAM_CODEC =
            StreamCodec.of(WillWorldPacket::encode, WillWorldPacket::decode);

    private static void encode(FriendlyByteBuf buf, WillWorldPacket packet) {
        buf.writeEnum(packet.action);
        buf.writeUtf(packet.arg == null ? "" : packet.arg, 64);
    }

    private static WillWorldPacket decode(FriendlyByteBuf buf) {
        return new WillWorldPacket(buf.readEnum(Action.class), buf.readUtf(64));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WillWorldPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            var dimId = player.level().dimension().location();
            var data = ConquestSavedData.get(player.server);
            var current = data.decree(dimId);
            switch (packet.action) {
                case SYNC -> {}
                case BRIDGE, PLATFORM, BIOME, UNDO, SET_SKY, SET_GRAVITY, TOGGLE_SANCTUARY -> {
                    if (!player.isAlive() || player.isSpectator()) {
                        syncTo(player);
                        return;
                    }
                    switch (packet.action) {
                        case BRIDGE -> WillWorldshaper.castBridge(player);
                        case PLATFORM -> WillWorldshaper.castPlatform(player);
                        case BIOME -> WillWorldshaper.castBiomeGenesis(player, packet.arg);
                        case UNDO -> WillWorldshaper.undo(player);
                        case SET_SKY -> SovereignDecreeRuntime.applyDecree(player,
                                new SovereignDecree.Decree(SovereignDecree.SkyMode.parse(packet.arg),
                                        current.gravity(), current.sanctuary()));
                        case SET_GRAVITY -> SovereignDecreeRuntime.applyDecree(player,
                                new SovereignDecree.Decree(current.sky(),
                                        SovereignDecree.GravityMode.parse(packet.arg), current.sanctuary()));
                        case TOGGLE_SANCTUARY -> SovereignDecreeRuntime.applyDecree(player,
                                new SovereignDecree.Decree(current.sky(), current.gravity(), !current.sanctuary()));
                        default -> {}
                    }
                }
            }
            syncTo(player);
        });
    }

    public static void syncTo(ServerPlayer player) {
        var dimId = player.level().dimension().location();
        var data = ConquestSavedData.get(player.server);
        var decree = data.decree(dimId);
        var conquest = data.known(dimId);
        int stage = conquest == null ? 0 : conquest.stage();
        boolean inHome = HomeCreatorRuntime.isInAuthorizedHome(player);
        boolean active = player.isAlive() && !player.isSpectator();
        boolean canBuild = active && RealmProtection.mayBuild(player);
        boolean canDecree = SovereignDecreeRuntime.canIssue(player);
        boolean canBridge = canBuild && OrganCapabilityResolver.canBridge(player, inHome);
        boolean canPlatform = canBuild && OrganCapabilityResolver.canPlatform(player, inHome);
        boolean canBiome = canDecree && OrganCapabilityResolver.canBiome(player, inHome);
        boolean canProject = active && OrganCapabilityResolver.canProject(player, inHome);
        PacketDistributor.sendToPlayer(player, new SyncWillWorldPacket(
                dimId.toString(),
                decree.sky(),
                decree.gravity(),
                decree.sanctuary(),
                canDecree,
                WillWorldshaper.undoCount(player.getUUID()),
                canProject,
                canBridge,
                canPlatform,
                canBiome,
                OrganCapabilityResolver.biomeSpan(player, inHome),
                inHome,
                stage));
    }
}
