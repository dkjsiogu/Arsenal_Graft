package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyCastEvents;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.component.VoidAspectAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record CastVoidAspectSpellPacket() implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CastVoidAspectSpellPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "cast_void_aspect_spell"));

    public static final StreamCodec<FriendlyByteBuf, CastVoidAspectSpellPacket> STREAM_CODEC =
            StreamCodec.unit(new CastVoidAspectSpellPacket());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CastVoidAspectSpellPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                cast(player);
            }
        });
    }

    private static void cast(ServerPlayer player) {
        if (com.arsenalgraft.magic.ArcaneRuntime.castSelected(player)) return;
        var instance = VoidAspectAccess.findFirst(player).orElse(null);
        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        BodyContext context = BodyTickPipeline.contextFor(player);
        BodyEvent castEvent = null;
        if (instance != null) {
            int channels = Math.min(VoidAspectAccess.availableBookSlots(instance.inventory()).size(),
                    instance.aspect().getMaxConcurrentCasts());
            castEvent = BodyCastEvents.begin(context, channels, null);
        }
        int castCount = instance == null ? 0 : VoidAspectAccess.castConcurrentSpells(player, instance);
        if (castEvent != null) {
            BodyCastEvents.resolve(context, castEvent, castCount);
        }
        if (castCount > 0) {
            PlayerBodySignalRuntime.logSnapshot(player, "void_aspect_direct");
            ArsenalGraft.LOGGER.debug("[voidAspectCast] {} released {} spell channel(s)",
                    player.getGameProfile().getName(), castCount);
            return;
        }
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.void_aspect_cast_failed"));
    }
}
