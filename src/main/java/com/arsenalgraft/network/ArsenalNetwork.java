package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Objects;

/**
 * ArsenalNetwork - 处理网络包注册和通信
 *
 * 使用 NeoForge 的 Payload 网络系统
 */
public class ArsenalNetwork {

    public static final String PROTOCOL_VERSION = "28";

    /**
     * 注册网络处理器
     */
    public static void register(IEventBus modEventBus) {
        Objects.requireNonNull(modEventBus, "modEventBus")
                .addListener(ArsenalNetwork::onRegisterPayloads);
        ArsenalGraft.LOGGER.info("Arsenal 网络层注册完成");
    }

    /**
     * 注册所有 Payload 类型
     */
    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = Objects.requireNonNull(event, "payload event")
                .registrar(ArsenalGraft.MODID)
                .versioned(PROTOCOL_VERSION);

        registrar.playToClient(SyncConquestPacket.TYPE, SyncConquestPacket.STREAM_CODEC, SyncConquestPacket::handle);
        registrar.playToClient(SyncRealmDimensionsPacket.TYPE, SyncRealmDimensionsPacket.STREAM_CODEC, SyncRealmDimensionsPacket::handle);
        registrar.playToClient(RealmSandboxPacket.TYPE, RealmSandboxPacket.STREAM_CODEC, RealmSandboxPacket::handle);
        registrar.playToClient(RealmStatePacket.TYPE, RealmStatePacket.STREAM_CODEC, RealmStatePacket::handle);
        registrar.playToClient(RangedWeaponStatePacket.TYPE, RangedWeaponStatePacket.STREAM_CODEC, RangedWeaponStatePacket::handle);
        registrar.playToClient(GeneticStatePacket.TYPE, GeneticStatePacket.STREAM_CODEC, GeneticStatePacket::handle);
        registrar.playToClient(ArcaneStatePacket.TYPE, ArcaneStatePacket.STREAM_CODEC, ArcaneStatePacket::handle);
        registrar.playToServer(ArcaneCommandPacket.TYPE, ArcaneCommandPacket.STREAM_CODEC, ArcaneCommandPacket::handle);
        registrar.playToServer(ArrowGripPacket.TYPE, ArrowGripPacket.STREAM_CODEC, ArrowGripPacket::handle);
        registrar.playToClient(HeldArrowPacket.TYPE, HeldArrowPacket.STREAM_CODEC, HeldArrowPacket::handle);
        registrar.playToServer(ConquestActionPacket.TYPE, ConquestActionPacket.STREAM_CODEC, ConquestActionPacket::handle);
        registrar.playToServer(OpenEquipmentGraftPacket.TYPE, OpenEquipmentGraftPacket.STREAM_CODEC, OpenEquipmentGraftPacket::handle);
        registrar.playToServer(EquipmentAxiomPacket.TYPE, EquipmentAxiomPacket.STREAM_CODEC, EquipmentAxiomPacket::handle);
        registrar.playToServer(WillWorldPacket.TYPE, WillWorldPacket.STREAM_CODEC, WillWorldPacket::handle);
        registrar.playToClient(SyncWillWorldPacket.TYPE, SyncWillWorldPacket.STREAM_CODEC, SyncWillWorldPacket::handle);

        // 注册同步改造数据包（服务端→客户端）
        registrar.playToClient(
                SyncModificationDataPacket.TYPE,
                SyncModificationDataPacket.STREAM_CODEC,
                SyncModificationDataPacket::handle
        );

        // 注册同步改造库包（服务端→客户端）
        registrar.playToClient(
                SyncCatalogPacket.TYPE,
                SyncCatalogPacket.STREAM_CODEC,
                SyncCatalogPacket::handle
        );

        // 远程玩家改造数据(服务端→追踪者客户端):第三人称机械臂/虚相书渲染数据源
        registrar.playToClient(
                SyncTrackedModificationDataPacket.TYPE,
                SyncTrackedModificationDataPacket.STREAM_CODEC,
                SyncTrackedModificationDataPacket::handle
        );

        registrar.playToClient(
                SyncVoidAspectTargetsPacket.TYPE,
                SyncVoidAspectTargetsPacket.STREAM_CODEC,
                SyncVoidAspectTargetsPacket::handle
        );

        registrar.playToClient(
                SyncRiftDebugPreviewPacket.TYPE,
                SyncRiftDebugPreviewPacket.STREAM_CODEC,
                SyncRiftDebugPreviewPacket::handle
        );

        // 祭坛右键 → 打开镇守控制台(服务端→客户端)
        registrar.playToClient(
                OpenRiftConsolePacket.TYPE,
                OpenRiftConsolePacket.STREAM_CODEC,
                OpenRiftConsolePacket::handle
        );

        // 注册改造操作包（客户端→服务端）
        registrar.playToServer(
                ModificationActionPacket.TYPE,
                ModificationActionPacket.STREAM_CODEC,
                ModificationActionPacket::handle
        );

        registrar.playToServer(
                CastVoidAspectSpellPacket.TYPE,
                CastVoidAspectSpellPacket.STREAM_CODEC,
                CastVoidAspectSpellPacket::handle
        );

        registrar.playToServer(
                ChangeVoidAspectSpellPacket.TYPE,
                ChangeVoidAspectSpellPacket.STREAM_CODEC,
                ChangeVoidAspectSpellPacket::handle
        );

        registrar.playToServer(
                SelectVoidAspectSpellPacket.TYPE,
                SelectVoidAspectSpellPacket.STREAM_CODEC,
                SelectVoidAspectSpellPacket::handle
        );

        registrar.playToServer(
                SelectBodyHostPacket.TYPE,
                SelectBodyHostPacket.STREAM_CODEC,
                SelectBodyHostPacket::handle
        );

        registrar.playToServer(
                OpenModificationConfigPacket.TYPE,
                OpenModificationConfigPacket.STREAM_CODEC,
                OpenModificationConfigPacket::handle
        );

        // 注册自动攻击包（客户端→服务端）
        registrar.playToServer(
                AutoAttackPacket.TYPE,
                AutoAttackPacket.STREAM_CODEC,
                AutoAttackPacket::handle
        );

        registrar.playToServer(
                CombatModePacket.TYPE,
                CombatModePacket.STREAM_CODEC,
                CombatModePacket::handle
        );

        registrar.playToServer(
                MagicTargetingPacket.TYPE,
                MagicTargetingPacket.STREAM_CODEC,
                MagicTargetingPacket::handle
        );

        // 宿主配置:部署点右键 → 打开终端宿主标签(服务端 → 客户端)。
        registrar.playToClient(
                OpenHostConfigPacket.TYPE,
                OpenHostConfigPacket.STREAM_CODEC,
                OpenHostConfigPacket::handle
        );

        // 宿主配置:部署点右键 → 同步宿主列表(服务端 → 客户端)。
        registrar.playToClient(
                SyncHostConfigPacket.TYPE,
                SyncHostConfigPacket.STREAM_CODEC,
                SyncHostConfigPacket::handle
        );

        // 宿主改造操作:配置界面装/拆改造(客户端 → 服务端)。
        registrar.playToServer(
                HostModificationActionPacket.TYPE,
                HostModificationActionPacket.STREAM_CODEC,
                HostModificationActionPacket::handle
        );

        // 宿主标签打开时刷新列表(客户端 → 服务端)。
        registrar.playToServer(
                RefreshHostConfigRequestPacket.TYPE,
                RefreshHostConfigRequestPacket.STREAM_CODEC,
                RefreshHostConfigRequestPacket::handle
        );

        // 身体信号关键时刻事件(服务端 → 客户端):格挡/蓄能重击/过热。
        registrar.playToClient(
                BodySignalEventPacket.TYPE,
                BodySignalEventPacket.STREAM_CODEC,
                BodySignalEventPacket::handle
        );
        registrar.playToClient(MiningManifestPacket.TYPE, MiningManifestPacket.STREAM_CODEC,
                MiningManifestPacket::handle);
        registrar.playToClient(WorldVfxPacket.TYPE, WorldVfxPacket.STREAM_CODEC,
                WorldVfxPacket::handle);

        // 身体压力信号快照(服务端 → 客户端):周期下发过热/排异/奥压/神经过载,驱动身体特效。
        registrar.playToClient(
                SyncBodyPressurePacket.TYPE,
                SyncBodyPressurePacket.STREAM_CODEC,
                SyncBodyPressurePacket::handle
        );

        // 魔能当前值同步(服务端 → 客户端):HUD 显示用。
        registrar.playToClient(
                SyncArcaneEnergyPacket.TYPE,
                SyncArcaneEnergyPacket.STREAM_CODEC,
                SyncArcaneEnergyPacket::handle
        );

        // 以太相能量当前值同步(服务端 → 客户端):HUD 显示用。
        registrar.playToClient(
                SyncAetherPhaseEnergyPacket.TYPE,
                SyncAetherPhaseEnergyPacket.STREAM_CODEC,
                SyncAetherPhaseEnergyPacket::handle
        );

        // 以太相时间场状态同步(服务端 → 客户端):让附近玩家看到时间领域。
        registrar.playToClient(
                SyncAetherPhaseFieldPacket.TYPE,
                SyncAetherPhaseFieldPacket.STREAM_CODEC,
                SyncAetherPhaseFieldPacket::handle
        );

        // 注册武器挥舞动画包（服务端→客户端）
        registrar.playToClient(
                WeaponSwingPacket.TYPE,
                WeaponSwingPacket.STREAM_CODEC,
                WeaponSwingPacket::handle
        );

        ArsenalGraft.LOGGER.info("Arsenal 网络包注册完成");
    }
}
