package com.arsenalgraft.capability;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/**
 * ArsenalCapabilities - 改造系统能力注册
 *
 * 使用 NeoForge Data Attachment 系统存储玩家改造数据
 */
public class ArsenalCapabilities {

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ArsenalGraft.MODID);

    /**
     * 玩家改造数据附件
     */
    public static final Supplier<AttachmentType<PlayerModificationData>> PLAYER_MODIFICATION_DATA =
            ATTACHMENT_TYPES.register("player_modification_data", () ->
                    AttachmentType.builder((Supplier<PlayerModificationData>) PlayerModificationData::new)
                            .serialize(new PlayerModificationDataSerializer())
                            .copyOnDeath()
                            .build());

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
        NeoForge.EVENT_BUS.register(PlayerDataHandler.class);
        ArsenalGraft.LOGGER.info("Arsenal 能力系统注册完成");
    }

    /**
     * 序列化器
     */
    private static class PlayerModificationDataSerializer implements IAttachmentSerializer<CompoundTag, PlayerModificationData> {

        @Override
        public PlayerModificationData read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
            PlayerModificationData data = new PlayerModificationData();
            data.deserializeNBT(provider, tag);
            return data;
        }

        @Override
        public CompoundTag write(PlayerModificationData data, HolderLookup.Provider provider) {
            return data.serializeNBT(provider);
        }
    }

    /**
     * 玩家数据事件处理
     */
    public static class PlayerDataHandler {

        private static final Logger LOGGER = LoggerFactory.getLogger(PlayerDataHandler.class);

        @SubscribeEvent
        public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            Player player = event.getEntity();
            PlayerModificationData data = player.getData(PLAYER_MODIFICATION_DATA);

            if (data.getPlayerUUID() == null) {
                data.setPlayerUUID(player.getUUID());
            }
            // 登录与克隆走同一条重应用入口:逐改造 onInstall + 逐条故障隔离。
            // 不要在这里手写"只重放某个组件"的特例——新增组件的安装期副作用会漏掉,异常还会中断整个循环。
            int reapplied = reapplyActiveModifications(player, data);

            ArsenalGraft.LOGGER.debug("玩家 {} 登录，已重应用 {} 个改造（共 {} 个）",
                    player.getName().getString(), reapplied, data.getInstalledCount());
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        public static void onPlayerClone(PlayerEvent.Clone event) {
            float oldMax = event.getOriginal().getMaxHealth();
            float oldHealth = event.getOriginal().getHealth();
            if (!event.isWasDeath()) {
                // 末地返回等非死亡克隆:NeoForge 已把 attachment 复制到新实体,这里只清理旧实体的
                // 属性/效果副作用。绝不能走掉落式卸载——改造储物会在旧维度落地一份、新实体数据里
                // 再留一份,往返一次即无限复制。
                deactivateActiveModifications(event.getOriginal(),
                        event.getOriginal().getData(PLAYER_MODIFICATION_DATA));
            }
            Player player = event.getEntity();
            PlayerModificationData data = player.getData(PLAYER_MODIFICATION_DATA);
            data.setPlayerUUID(player.getUUID());
            int reapplied = reapplyActiveModifications(player, data);
            if (!event.isWasDeath() && oldHealth > 0.0F && oldMax > 0.0F) {
                player.setHealth(com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(
                        oldHealth, oldMax, player.getMaxHealth()));
            }
            ArsenalGraft.LOGGER.debug("玩家 {} 克隆后改造数据已保留，死亡克隆: {}，已重应用 {} 个激活改造",
                    player.getName().getString(), event.isWasDeath(), reapplied);
        }

        public static int reapplyActiveModifications(Player player, PlayerModificationData data) {
            int reapplied = 0;
            for (InstalledModification modification : data.getAllModifications()) {
                if (!modification.isActive()) {
                    continue;
                }
                try {
                    modification.onInstall(player);
                    reapplied++;
                } catch (Exception e) {
                    // 设计决定(有测试锁定):失败不改 active 标志。onInstall 内部已回滚本次副作用,
                    // 保持 active=true 让下一次克隆/手动 toggle 自动重试,避免瞬时故障永久停用改造。
                    // 代价是故障期间 GUI 显示已启用但效果缺失。
                    LOGGER.error("玩家 {} 重生后重应用改造 {} 失败(副作用已回滚,保持启用待重试)",
                            playerName(player), modification.getTemplateId(), e);
                }
            }
            return reapplied;
        }

        private static void deactivateActiveModifications(Player player, PlayerModificationData data) {
            for (InstalledModification modification : data.getAllModifications()) {
                if (!modification.isActive()) {
                    continue;
                }
                try {
                    modification.onDeactivate(player);
                } catch (Exception e) {
                    LOGGER.error("玩家 {} 克隆前停用旧实体改造 {} 失败",
                            playerName(player), modification.getTemplateId(), e);
                }
            }
        }

        private static String playerName(Player player) {
            return player != null ? player.getName().getString() : "<unknown>";
        }
    }
}
