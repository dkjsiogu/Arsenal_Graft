package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.SkillComponent;
import com.arsenalgraft.skill.SkillRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 技能激活包 - 客户端请求服务端激活技能
 */
public record ActivateSkillPacket(ResourceLocation skillId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ActivateSkillPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "activate_skill"));

    public static final StreamCodec<FriendlyByteBuf, ActivateSkillPacket> STREAM_CODEC =
            StreamCodec.of(
                    ActivateSkillPacket::encode,
                    ActivateSkillPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, ActivateSkillPacket packet) {
        buf.writeResourceLocation(packet.skillId);
    }

    private static ActivateSkillPacket decode(FriendlyByteBuf buf) {
        return new ActivateSkillPacket(buf.readResourceLocation());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * 服务端处理
     */
    public static void handle(ActivateSkillPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                handleSkillActivation(player, packet.skillId);
            }
        });
    }

    private static void handleSkillActivation(ServerPlayer player, ResourceLocation skillId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

        // 压力到硬档锁技能:神经过载/排异/过热/奥压任一超限,技能一律不可激活。
        if (com.arsenalgraft.body.PlayerBodySignalRuntime.isSkillLocked(player)) {
            ArsenalGraft.LOGGER.debug("玩家 {} 压力硬档,技能 {} 被锁", player.getName().getString(), skillId);
            return;
        }

        if (isSkillOnAnyActiveCooldown(data, skillId)) {
            ArsenalGraft.LOGGER.debug("技能 {} 冷却中", skillId);
            return;
        }

        // 遍历所有已安装的改造，查找拥有该技能的组件
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skillComponent) {
                    if (!skillComponent.isActive()) {
                        continue;
                    }
                    if (skillComponent.hasSkill(skillId)) {
                        // 尝试激活技能
                        boolean activated = skillComponent.tryActivateSkill(
                                player,
                                skillId,
                                p -> {
                                    if (p instanceof ServerPlayer sp) {
                                        return executeSkill(sp, skillId);
                                    }
                                    return false;
                                }
                        );

                        if (activated) {
                            ArsenalGraft.LOGGER.debug("玩家 {} 激活技能 {}",
                                    player.getName().getString(), skillId);
                            PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
                            return;
                        } else {
                            ArsenalGraft.LOGGER.debug("技能 {} 冷却中", skillId);
                        }
                    }
                }
            }
        }

        ArsenalGraft.LOGGER.debug("玩家 {} 没有技能 {}", player.getName().getString(), skillId);
    }

    static boolean isSkillOnAnyActiveCooldown(PlayerModificationData data, ResourceLocation skillId) {
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skillComponent
                        && skillComponent.isActive()
                        && skillComponent.hasSkill(skillId)
                        && skillComponent.isOnCooldown(skillId)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 执行技能逻辑
     *
     * 通过 SkillRegistry 执行注册的技能
     */
    private static boolean executeSkill(ServerPlayer player, ResourceLocation skillId) {
        boolean success = SkillRegistry.executeSkill(player, skillId);
        if (!success) {
            ArsenalGraft.LOGGER.debug("技能 {} 执行失败或不存在", skillId);
        }
        return success;
    }
}
