package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.SkillComponent;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;

/**
 * 技能装配包 - 客户端请求把某技能绑定到技能槽（slot 0/1 对应技能键 1/2）
 *
 * skillId 为 null 表示清空该槽。服务端校验该技能确属玩家某个已激活改造后写入。
 */
public record SkillLoadoutPacket(int slot, @Nullable ResourceLocation skillId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SkillLoadoutPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "skill_loadout"));

    public static final StreamCodec<FriendlyByteBuf, SkillLoadoutPacket> STREAM_CODEC =
            StreamCodec.of(SkillLoadoutPacket::encode, SkillLoadoutPacket::decode);

    private static void encode(FriendlyByteBuf buf, SkillLoadoutPacket packet) {
        buf.writeVarInt(packet.slot);
        buf.writeBoolean(packet.skillId != null);
        if (packet.skillId != null) {
            buf.writeResourceLocation(packet.skillId);
        }
    }

    private static SkillLoadoutPacket decode(FriendlyByteBuf buf) {
        int slot = buf.readVarInt();
        ResourceLocation skillId = buf.readBoolean() ? buf.readResourceLocation() : null;
        return new SkillLoadoutPacket(slot, skillId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SkillLoadoutPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!isValidLoadoutSlot(packet.slot)) {
                return;
            }

            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

            // 清空总是允许
            if (packet.skillId == null) {
                data.setSkillLoadout(packet.slot, null);
            } else if (playerHasSkill(data, packet.skillId)) {
                for (int i = 0; i < PlayerModificationData.SKILL_LOADOUT_SIZE; i++) {
                    if (i != packet.slot && packet.skillId.equals(data.getSkillLoadout(i))) {
                        data.setSkillLoadout(i, null);
                    }
                }
                data.setSkillLoadout(packet.slot, packet.skillId);
            } else {
                ArsenalGraft.LOGGER.warn("玩家 {} 尝试绑定不拥有的技能: {}",
                        player.getName().getString(), packet.skillId);
                return;
            }

            PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
        });
    }

    static boolean isValidLoadoutSlot(int slot) {
        return slot >= 0 && slot < PlayerModificationData.SKILL_LOADOUT_SIZE;
    }

    /** 校验玩家是否通过某个已激活改造拥有该技能。 */
    static boolean playerHasSkill(PlayerModificationData data, ResourceLocation skillId) {
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skill && skill.isActive() && skill.hasSkill(skillId)) {
                    return true;
                }
            }
        }
        return false;
    }
}
