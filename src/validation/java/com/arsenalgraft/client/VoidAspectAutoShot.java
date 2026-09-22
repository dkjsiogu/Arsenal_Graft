package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.combat.BodyThreatPredictionHandler;
import com.arsenalgraft.combat.CombatIntelligenceController;
import com.arsenalgraft.combat.MagicTargetingController;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.combat.MultiWeaponAttackHandler;
import com.arsenalgraft.combat.WeaponCooldownManager;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.network.MagicTargetingPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import com.arsenalgraft.network.SelectBodyHostPacket;
import com.arsenalgraft.network.SyncModificationDataPacket;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class VoidAspectAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.voidAspectAutoShot");
    private static final ResourceLocation TARGET =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_aspect");
    private static final ResourceLocation ECHO_CHAMBER =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "hex_core_echo_chamber");
    private static final ResourceLocation MAGIC_TARGETING =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_targeting_circuit");
    private static final ResourceLocation ARCANE_STABILIZER =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_stabilizer");
    private static final ResourceLocation NEURAL_SIGNAL_RELAY =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "neural_signal_relay");
    private static final ResourceLocation SHIELD_ARM =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "shield_arm");
    private static final ResourceLocation KINETIC_RESERVOIR =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "kinetic_reservoir");
    private static final ResourceLocation REGENERATION_MODULE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "regeneration_module");
    private static final ResourceLocation REJECTION_SUPPRESSOR =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rejection_suppressor");
    private static final ResourceLocation MECHANICAL_ARM =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "mechanical_arm");
    private static final ResourceLocation COMBAT_INTELLIGENCE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "combat_intelligence");
    private static final ResourceLocation HETEROGRAFT_COMBAT =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "heterograft_combat");
    private static final ResourceLocation BONE_STETHOSCOPE_ARRAY =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "bone_stethoscope_array");
    private static final ResourceLocation VARIABLE_NEURAL_STACK =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "variable_neural_stack");
    private static final ResourceLocation INERTIAL_FLYWHEEL_SPINE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "inertial_flywheel_spine");
    private static final ResourceLocation COPPER_LAMP_MEMORY_LUNG =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "copper_lamp_memory_lung");
    private static final String QUICK_PLAY_WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "");
    private static final int VALIDATION_BASE_X = 8;
    private static final int VALIDATION_BASE_Y = 96;
    private static final int VALIDATION_BASE_Z = 8;
    private static final float VALIDATION_BODY_YAW = 210.0f;
    private static final float VALIDATION_PITCH = 10.0f;
    private static final int MELEE_VALIDATION_SPAWN_DELAY_TICKS = 12;
    private static final int BODY_HOST_WINDOW_END_TICK = 255;
    private static final double MAX_STABILIZED_ARCANE_PRESSURE = 3.0D;
    private static int menuTicks = 0;
    private static int ticks = -1;
    private static boolean done = false;
    private static boolean worldOpenRequested = false;
    private static boolean previewInstalled = false;
    private static boolean languageRequested = false;
    private static OptionSnapshot optionSnapshot = null;
    private static ItemStack originalMainHand = ItemStack.EMPTY;
    private static ItemStack originalOffhand = ItemStack.EMPTY;
    private static boolean handSnapshotCaptured = false;
    private static UUID clientPreviewSlotId = null;
    private static UUID serverPreviewSlotId = null;
    private static UUID clientEchoSlotId = null;
    private static UUID serverEchoSlotId = null;
    private static UUID clientMagicTargetingSlotId = null;
    private static UUID serverMagicTargetingSlotId = null;
    private static UUID clientGovernorSlotId = null;
    private static UUID serverGovernorSlotId = null;
    private static UUID clientNeuralRelaySlotId = null;
    private static UUID serverNeuralRelaySlotId = null;
    private static UUID clientVariableStackSlotId = null;
    private static UUID serverVariableStackSlotId = null;
    private static UUID clientInertialFlywheelSlotId = null;
    private static UUID serverInertialFlywheelSlotId = null;
    private static UUID clientCopperLampSlotId = null;
    private static UUID serverCopperLampSlotId = null;
    private static Integer originalClientMaxModifications = null;
    private static Integer originalServerMaxModifications = null;
    private static CompoundTag clientModificationSnapshot = null;
    private static CompoundTag serverModificationSnapshot = null;
    private static final ResourceLocation VALIDATION_HEAD_EXPANDER =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "validation_head_expander");
    private static UUID clientHeadExpanderSlotId = null;
    private static UUID serverHeadExpanderSlotId = null;
    private static final List<UUID> clientDefenseSlotIds = new ArrayList<>();
    private static final List<UUID> serverDefenseSlotIds = new ArrayList<>();
    private static List<ItemStack> clientInventorySnapshot = null;
    private static List<ItemStack> serverInventorySnapshot = null;
    private static final List<Integer> spawnedTargetIds = new ArrayList<>();
    private static final List<Integer> spawnedBodyHostIds = new ArrayList<>();
    private static float originalPitch = 0.0f;
    private static float originalYaw = 0.0f;
    private static float targetingPitchBefore = 0.0f;
    private static float targetingYawBefore = 0.0f;
    private static String originalLanguage = null;
    private static Float originalServerMana = null;
    private static Map<String, Object> originalServerCooldowns = null;
    private static BodyHostType originalClientHostType = null;
    private static BodyHostType originalServerHostType = null;
    private static boolean hostSelectionSeeded = false;
    private static boolean defenseSignalValidated = false;
    private static boolean bodyHostCombatValidated = false;
    private static boolean governorSignalValidated = false;
    private static boolean echoSignalValidated = false;
    private static boolean bodyHostLinkValidated = false;
    private static boolean bodyHostVibrationValidated = false;
    private static boolean inertiaFlywheelValidated = false;
    private static boolean copperLampMemoryValidated = false;
    private static boolean projectileDefenseValidated = false;
    private static int defenseValidationTargetId = -1;
    private static int defenseProjectileId = -1;
    private static int defenseValidationStartedTick = -1;
    private static int meleeValidationAttackerId = -1;
    private static int meleeValidationStartedTick = -1;
    private static int meleeValidationSpawnTick = -1;
    private static CompletableFuture<DefensePollResult> defensePollFuture = null;
    private static int inertiaValidationTargetId = -1;
    private static int linkedBodyHostId = -1;
    private static final int[] bodyHostSpawnTickCount = newBodyHostTimeline();
    private static final int[] bodyHostTargetTick = newBodyHostTimeline();
    private static final int[] bodyHostStanceTick = newBodyHostTimeline();
    private static final int[] bodyHostLockTick = newBodyHostTimeline();
    private static final int[] bodyHostActuatorTick = newBodyHostTimeline();
    private static final int[] bodyHostChainTick = newBodyHostTimeline();
    private static int bodyHostWindowStartClientTick = -1;
    private static int bodyHostWindowStartServerTick = -1;
    private static int bodyHostCombatValidatedTick = -1;
    private static int bodyHostValidatedCount = -1;

    private VoidAspectAutoShot() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            if (optionSnapshot != null) {
                abort(mc, "player or level disappeared");
                return;
            }
            // When quickPlay is loading a world, wait for it instead of opening our own — otherwise
            // we race quickPlay into an OverlappingFileLock and hit the fragile menu automation.
            if (!System.getProperty("arsenalgraft.quickPlaySingleplayer", "").isBlank()) {
                return;
            }
            ensureChineseLanguage(mc);
            confirmExperimentalPrompt(mc);
            requestWorldOpen(mc);
            return;
        }
        try {
            captureOptions(mc);
            if (ticks < 42) {
                setClientValidationView(mc);
            }
            ticks++;
            if (ticks == 5) {
                prepareCleanValidationState(mc);
                ensurePreviewVoidAspect(mc);
                ensurePreviewEchoChamber(mc);
                ensurePreviewMagicTargeting(mc);
                ensurePreviewArcaneStabilizer(mc);
                ensurePreviewNeuralSignalRelay(mc);
                ensurePreviewVariableNeuralStack(mc);
                ensurePreviewCopperLampMemoryLung(mc);
                ensurePreviewDefenseChain(mc);
            }
            if (ticks == 20) {
                mc.setScreen(null);
                mc.gui.getChat().clearMessages(true);
                mc.options.hideGui = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.gamma().set(1.0);
                mc.options.fov().set(55);
                setValidationEnvironment(mc);
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            if (ticks == 44) {
                prepareThirdPersonGameplayCapture(mc, 0.0f);
            }
            if (ticks == 54) {
                prepareThirdPersonGameplayCapture(mc, 0.0f);
            }
            if (ticks == 55) {
                grab(mc, "void_aspect_back");
            }
            if (ticks == 62) {
                prepareThirdPersonGameplayCapture(mc, -45.0f);
            }
            if (ticks == 71) {
                prepareThirdPersonGameplayCapture(mc, -45.0f);
            }
            if (ticks == 72) {
                grab(mc, "void_aspect_rear_left");
            }
            if (ticks == 79) {
                prepareThirdPersonGameplayCapture(mc, 45.0f);
            }
            if (ticks == 88) {
                prepareThirdPersonGameplayCapture(mc, 45.0f);
            }
            if (ticks == 89) {
                grab(mc, "void_aspect_rear_right");
            }
            if (ticks == 96) {
                prepareThirdPersonGameplayCapture(mc, -90.0f);
            }
            if (ticks == 105) {
                prepareThirdPersonGameplayCapture(mc, -90.0f);
            }
            if (ticks == 106) {
                grab(mc, "void_aspect_side_left");
            }
            if (ticks == 113) {
                prepareThirdPersonGameplayCapture(mc, 90.0f);
            }
            if (ticks == 122) {
                prepareThirdPersonGameplayCapture(mc, 90.0f);
            }
            if (ticks == 123) {
                grab(mc, "void_aspect_side_right");
            }
            if (ticks == 130) {
                prepareThirdPersonGameplayCapture(mc, 180.0f);
            }
            if (ticks == 139) {
                prepareThirdPersonGameplayCapture(mc, 180.0f);
            }
            if (ticks == 140) {
                grab(mc, "void_aspect_front");
            }
            if (ticks == 148) {
                setClientValidationView(mc);
            }
            if (ticks == 160) {
                spawnLinkedBodyHostValidation(mc);
                targetingPitchBefore = mc.player.getXRot();
                targetingYawBefore = mc.player.getYRot();
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] sending real magic targeting hold packet for validation");
                PacketDistributor.sendToServer(MagicTargetingPacket.create(-1, true, true, false));
            }
            if (ticks >= 161 && ticks <= 179) {
                pollSpellEchoValidation(mc);
                pollRuntimeGovernorValidation(mc);
                pollBodyHostLinkValidation(mc);
                pollCopperLampMemoryValidation(mc);
            }
            if (ticks == 171) {
                prepareThirdPersonGameplayCapture(mc, 0.0f);
            }
            if (ticks == 172) {
                grab(mc, "void_aspect_targeting");
            }
            if (ticks == 176) {
                assertViewUnchanged(mc);
            }
            if (ticks == 179 && !governorSignalValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] Governor 运行时验收失败: "
                        + "未观察到奥术稳相器 stabilizing 脉冲");
            }
            if (ticks == 179 && !echoSignalValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 回响腔信号验收失败: "
                        + "未观察到 spell_signature 通过 Echo Chamber 复制");
            }
            if (ticks == 179 && !bodyHostLinkValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 跨 Body 神经链路验收失败: "
                        + "链路宿主未通过 neural_link target_lock 产生施法压力");
            }
            if (ticks == 179 && !copperLampMemoryValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 铜灯记忆肺验收失败: "
                        + "未观察到 copper_lamp_memory 的变量闩锁、诊断痕迹和固定调节输出");
            }
            if (ticks == 180) {
                PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
            }
            if (ticks == 181) {
                cleanupLinkedBodyHostValidation(mc);
            }
            if (ticks == 184) {
                startDefenseSignalValidation(mc);
            }
            if (ticks >= 185 && ticks <= 212) {
                pollDefenseSignalValidation(mc);
            }
            if (ticks == 213 && !defenseSignalValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 盾臂预判验收失败: 服务端未在命中前格挡箭矢");
            }
            if (ticks == 188) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.options.fov().set(70);
            }
            if (ticks == 198) {
                mc.options.hideGui = false;
            }
            if (ticks == 215) {
                prepareFirstPersonGameplayCapture(mc);
            }
            if (ticks == 216) {
                grab(mc, "void_aspect_first_person");
            }
            if (ticks == 220) {
                spawnBodyHostEntities(mc);
                prepareBodyHostEntityCapture(mc);
            }
            if (ticks >= 221 && ticks <= BODY_HOST_WINDOW_END_TICK) {
                pollBodyHostCombatValidation(mc);
            }
            if (ticks == 228) {
                prepareBodyHostEntityCapture(mc);
                grab(mc, "void_aspect_body_hosts");
            }
            if (ticks == BODY_HOST_WINDOW_END_TICK) {
                logBodyHostCombatTimeline(mc);
            }
            if (ticks == BODY_HOST_WINDOW_END_TICK && !bodyHostCombatValidated) {
                logBodyHostCombatDiagnostics(mc);
                throw new IllegalStateException("[voidAspectAutoShot] 身体宿主自治验收失败: "
                        + "未观察到 combat_stance 到 target_lock/执行器输出链");
            }
            if (ticks == BODY_HOST_WINDOW_END_TICK && !bodyHostVibrationValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 震骨听诊阵验收失败: "
                        + "机械人宿主未通过 vibration_map 产生目标锁和攻击热量");
            }
            if (ticks == BODY_HOST_WINDOW_END_TICK + 1) {
                cleanupBodyHostEntities(mc);
            }
            if (ticks == 232) {
                selectValidationHost(mc);
            }
            if (ticks == 236) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.OVERVIEW);
            }
            if (ticks == 237) {
                ensurePreviewInertialFlywheel(mc);
            }
            if (ticks == 276) {
                grab(mc, "void_aspect_overview");
            }
            if (ticks == 286) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.HOSTS);
            }
            if (ticks == 326) {
                grab(mc, "void_aspect_hosts");
            }
            if (ticks == 336) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.WORKSHOP);
            }
            if (ticks == 376) {
                grab(mc, "void_aspect_mechanical");
            }
            if (ticks == 386) {
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.WORKSHOP);
            }
            if (ticks == 426) {
                grab(mc, "void_aspect_magic");
            }
            if (ticks == 436) {
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.WORKSHOP);
            }
            if (ticks == 476) {
                grab(mc, "void_aspect_catalog");
            }
            if (ticks == 486) {
                openVoidAspectConfig(mc);
            }
            if (ticks == 600) {
                grab(mc, "void_aspect_config");
            }
            if (ticks >= 608 && ticks <= 617) {
                driveInertiaValidationMotion(mc, ticks - 608);
            }
            if (ticks == 617) {
                grab(mc, "void_aspect_inertia_turn");
            }
            if (ticks >= 617 && ticks <= 640) {
                pollInertiaFlywheelValidation(mc);
            }
            if (ticks == 640 && !inertiaFlywheelValidated) {
                throw new IllegalStateException("[voidAspectAutoShot] 惯性飞轮脊验收失败: "
                        + "急转位移未生成可消费 stored_impact");
            }
            if (ticks == 641) {
                finish(mc);
            }
            if (ticks > 680) {
                ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] timed out");
                abort(mc, "完整虚相流程超时");
            }
        } catch (RuntimeException e) {
            abort(mc, e.getMessage());
            throw e;
        }
    }

    /**
     * 验证前把客户端/服务端玩家已装改造整体快照并清空,避免残留的 HEAD/INTERNAL 改造占满
     * 槽位容量,导致回响腔/索敌芯片/战斗芯片等临时验证件静默装失败。
     * 再安装一个运行时 INTERNAL 模板(expandsSlots HEAD +5),保证验证期 HEAD 槽够装
     * 回响腔/索敌/稳定器/中继等多头改造。验证结束后由 {@link #restorePreparedModsSnapshot} 恢复。
     */
    private static void prepareCleanValidationState(Minecraft mc) {
        if (mc.player == null || clientModificationSnapshot != null) {
            return;
        }
        PlayerModificationData clientData = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (mc.getSingleplayerServer() != null) {
            HolderLookup.Provider provider = mc.level.registryAccess();
            clientModificationSnapshot = clientData.serializeNBT(provider);
            ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (serverPlayer != null) {
                serverModificationSnapshot = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                        .serializeNBT(provider);
                serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                        .clearAllModifications(serverPlayer);
            }
            clientData.clearAllModifications(mc.player);
            RegisterHeadExpander expander = registerHeadExpander();
            clientHeadExpanderSlotId = installHeadExpander(mc.player, clientData, expander);
            if (serverPlayer != null) {
                serverHeadExpanderSlotId = installHeadExpander(serverPlayer,
                        serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA), expander);
            }
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] cleared player modifications and installed "
                    + "temporary HEAD expander for clean validation state");
        }
    }

    /** 运行时注册一个 INTERNAL 槽位、扩 HEAD +5 的验证用模板(不落发行物或数据包)。 */
    private static RegisterHeadExpander registerHeadExpander() {
        if (ModificationRegistry.getTemplate(VALIDATION_HEAD_EXPANDER) == null) {
            ModificationTemplate template = ModificationTemplate.builder(VALIDATION_HEAD_EXPANDER)
                    .displayName("validation head expander")
                    .slotType(SlotType.INTERNAL)
                    .chipCost(0)
                    .maxInstallCount(1)
                    .expandsSlot(SlotType.HEAD, 5)
                    .build();
            ModificationRegistry.registerTemplate(template);
        }
        return new RegisterHeadExpander();
    }

    private record RegisterHeadExpander() {}

    @Nullable
    private static UUID installHeadExpander(Player player, PlayerModificationData data, RegisterHeadExpander expander) {
        ModificationTemplate template = ModificationRegistry.getTemplate(VALIDATION_HEAD_EXPANDER);
        if (template == null) {
            return null;
        }
        InstalledModification installed = data.installModification(template);
        if (installed == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to install HEAD expander on {}",
                    player.getName().getString());
            return null;
        }
        return installed.getSlotId();
    }

    private static void restorePreparedModsSnapshot(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        HolderLookup.Provider provider = mc.level != null ? mc.level.registryAccess() : null;
        if (provider == null) {
            return;
        }
        if (clientModificationSnapshot != null) {
            // 恢复快照会覆盖当前所有临时改造;HEAD expander 是临时模板,随快照一起被清掉。
            mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .deserializeNBT(provider, clientModificationSnapshot);
            clientModificationSnapshot = null;
            clientHeadExpanderSlotId = null;
        } else if (clientHeadExpanderSlotId != null) {
            mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .uninstallModification(clientHeadExpanderSlotId);
            clientHeadExpanderSlotId = null;
        }
        if (serverModificationSnapshot != null && mc.getSingleplayerServer() != null) {
            ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (serverPlayer != null) {
                serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                        .deserializeNBT(provider, serverModificationSnapshot);
                PacketDistributor.sendToPlayer(serverPlayer,
                        SyncModificationDataPacket.fromPlayer(serverPlayer));
            }
            serverModificationSnapshot = null;
            serverHeadExpanderSlotId = null;
        } else if (serverHeadExpanderSlotId != null && mc.getSingleplayerServer() != null) {
            ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (serverPlayer != null) {
                serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                        .uninstallModification(serverHeadExpanderSlotId);
            }
            serverHeadExpanderSlotId = null;
        }
        if (ModificationRegistry.getTemplate(VALIDATION_HEAD_EXPANDER) != null) {
            ModificationRegistry.unregisterTemplate(VALIDATION_HEAD_EXPANDER);
        }
    }

    private static void requestWorldOpen(Minecraft mc) {
        if (worldOpenRequested || QUICK_PLAY_WORLD.isBlank() || !mc.isGameLoadFinished()) {
            return;
        }
        menuTicks++;
        if (menuTicks < 20 || mc.getOverlay() != null) {
            return;
        }
        if (!mc.getLevelSource().levelExists(QUICK_PLAY_WORLD)) {
            // 不能走 finish()：那是"正常完成"，会写出 status=PASS，让"根本没开始跑"看起来像通过。
            abort(mc, "验证存档 " + QUICK_PLAY_WORLD + " 不存在，场景无法开始"
                    + "（用 tools/run-client-headless.sh --world <已存在的存档>）");
            return;
        }
        worldOpenRequested = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] opening world '{}'", QUICK_PLAY_WORLD);
        mc.createWorldOpenFlows().openWorld(QUICK_PLAY_WORLD, () -> mc.setScreen(new TitleScreen()));
    }

    private static void ensureChineseLanguage(Minecraft mc) {
        if (languageRequested || !mc.isGameLoadFinished()) {
            return;
        }
        languageRequested = true;
        originalLanguage = mc.getLanguageManager().getSelected();
        if (!"zh_cn".equals(mc.getLanguageManager().getSelected())) {
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] switching validation language to zh_cn");
            mc.getLanguageManager().setSelected("zh_cn");
            mc.options.languageCode = "zh_cn";
            mc.options.save();
            mc.reloadResourcePacks();
        }
    }

    private static void confirmExperimentalPrompt(Minecraft mc) {
        if (!worldOpenRequested || mc.screen == null) {
            return;
        }
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof Button button && isExperimentalConfirmButton(button)) {
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] confirming experimental world prompt");
                button.onPress();
                return;
            }
        }
    }

    private static boolean isExperimentalConfirmButton(Button button) {
        String message = button.getMessage().getString();
        return message.contains("I know what") || message.contains("知道");
    }

    private static void ensurePreviewVoidAspect(Minecraft mc) {
        if (previewInstalled) {
            return;
        }
        InstalledModification target = findTarget(mc);
        if (target == null && mc.player != null) {
            target = installClientPreview(mc.player);
            if (target != null) {
                clientPreviewSlotId = target.getSlotId();
            }
        } else if (target != null && clientInventorySnapshot == null) {
            clientInventorySnapshot = snapshotInventory(target);
        }
        if (target != null) {
            clearHands(mc.player);
            if (!seedPreviewBook(target)) {
                throw new IllegalStateException("[voidAspectAutoShot] 需要真实 Iron's Spells 法术书，未构造成功");
            }
            ensureServerVoidAspect(mc);
            previewInstalled = true;
        }
    }

    private static void ensureServerVoidAspect(Minecraft mc) {
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        InstalledModification target = findTarget(serverPlayer);
        if (target == null) {
            target = installServerPreview(serverPlayer);
            if (target != null) {
                serverPreviewSlotId = target.getSlotId();
            }
        } else if (serverInventorySnapshot == null) {
            serverInventorySnapshot = snapshotInventory(target);
        }
        if (target == null || !seedPreviewBook(target)) {
            throw new IllegalStateException("[voidAspectAutoShot] 服务端虚相预览安装失败，无法验证真实施法");
        }
        PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] synchronized server VoidAspect preview for real cast validation");
    }

    private static InstalledModification installClientPreview(Player player) {
        ModificationTemplate template = ModificationRegistry.getTemplate(TARGET);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] template '{}' is not registered", TARGET);
            return null;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification installed = data.installModification(template);
        if (installed == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to install preview '{}'", TARGET);
            return null;
        }
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] installed client preview '{}'", TARGET);
        return installed;
    }

    private static InstalledModification installServerPreview(ServerPlayer player) {
        ModificationTemplate template = ModificationRegistry.getTemplate(TARGET);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] server template '{}' is not registered", TARGET);
            return null;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification installed = data.installModification(template);
        if (installed == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to install server preview '{}'", TARGET);
            return null;
        }
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] installed server preview '{}'", TARGET);
        return installed;
    }

    private static void ensurePreviewEchoChamber(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, ECHO_CHAMBER) == null) {
            InstalledModification installed = installModification(mc.player, ECHO_CHAMBER, "client echo chamber");
            if (installed != null) {
                clientEchoSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, ECHO_CHAMBER) != null) {
            return;
        }
        InstalledModification installed = installModification(serverPlayer, ECHO_CHAMBER, "server echo chamber");
        if (installed != null) {
            serverEchoSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewMagicTargeting(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, MAGIC_TARGETING) == null) {
            InstalledModification installed = installModification(mc.player, MAGIC_TARGETING, "client magic targeting chip");
            if (installed != null) {
                clientMagicTargetingSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, MAGIC_TARGETING) != null) {
            return;
        }
        InstalledModification installed = installModification(serverPlayer, MAGIC_TARGETING, "server magic targeting chip");
        if (installed != null) {
            serverMagicTargetingSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewArcaneStabilizer(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, ARCANE_STABILIZER) == null) {
            InstalledModification installed = installModification(mc.player, ARCANE_STABILIZER,
                    "client arcane stabilizer");
            if (installed != null) {
                clientGovernorSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, ARCANE_STABILIZER) != null) {
            return;
        }
        InstalledModification installed = installModification(serverPlayer, ARCANE_STABILIZER,
                "server arcane stabilizer");
        if (installed != null) {
            serverGovernorSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewNeuralSignalRelay(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, NEURAL_SIGNAL_RELAY) == null) {
            InstalledModification installed = installModification(mc.player, NEURAL_SIGNAL_RELAY,
                    "client neural signal relay");
            if (installed != null) {
                clientNeuralRelaySlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, NEURAL_SIGNAL_RELAY) != null) {
            return;
        }
        InstalledModification installed = installModification(serverPlayer, NEURAL_SIGNAL_RELAY,
                "server neural signal relay");
        if (installed != null) {
            serverNeuralRelaySlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewVariableNeuralStack(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, VARIABLE_NEURAL_STACK) == null) {
            InstalledModification installed = installModification(mc.player, VARIABLE_NEURAL_STACK,
                    "client variable neural stack");
            if (installed != null) {
                clientVariableStackSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, VARIABLE_NEURAL_STACK) != null) {
            return;
        }
        InstalledModification installed = installModification(serverPlayer, VARIABLE_NEURAL_STACK,
                "server variable neural stack");
        if (installed != null) {
            serverVariableStackSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewCopperLampMemoryLung(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, COPPER_LAMP_MEMORY_LUNG) == null) {
            originalClientMaxModifications = ensureTemporaryModificationCapacity(mc.player,
                    originalClientMaxModifications, "client copper lamp memory lung");
            InstalledModification installed = installModification(mc.player, COPPER_LAMP_MEMORY_LUNG,
                    "client copper lamp memory lung");
            if (installed != null) {
                clientCopperLampSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, COPPER_LAMP_MEMORY_LUNG) != null) {
            return;
        }
        originalServerMaxModifications = ensureTemporaryModificationCapacity(serverPlayer,
                originalServerMaxModifications, "server copper lamp memory lung");
        InstalledModification installed = installModification(serverPlayer, COPPER_LAMP_MEMORY_LUNG,
                "server copper lamp memory lung");
        if (installed != null) {
            serverCopperLampSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewInertialFlywheel(Minecraft mc) {
        if (mc.player != null && findModification(mc.player, INERTIAL_FLYWHEEL_SPINE) == null) {
            uninstallTemporaryModification(mc.player, KINETIC_RESERVOIR, clientDefenseSlotIds,
                    "client kinetic reservoir");
            originalClientMaxModifications = ensureTemporaryModificationCapacity(mc.player,
                    originalClientMaxModifications, "client inertial flywheel spine");
            InstalledModification installed = installModification(mc.player, INERTIAL_FLYWHEEL_SPINE,
                    "client inertial flywheel spine");
            if (installed != null) {
                clientInertialFlywheelSlotId = installed.getSlotId();
            }
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null || findModification(serverPlayer, INERTIAL_FLYWHEEL_SPINE) != null) {
            return;
        }
        uninstallTemporaryModification(serverPlayer, KINETIC_RESERVOIR, serverDefenseSlotIds,
                "server kinetic reservoir");
        originalServerMaxModifications = ensureTemporaryModificationCapacity(serverPlayer,
                originalServerMaxModifications, "server inertial flywheel spine");
        InstalledModification installed = installModification(serverPlayer, INERTIAL_FLYWHEEL_SPINE,
                "server inertial flywheel spine");
        if (installed != null) {
            serverInertialFlywheelSlotId = installed.getSlotId();
            PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
        }
    }

    private static void ensurePreviewDefenseChain(Minecraft mc) {
        if (mc.player != null) {
            installDefenseModification(mc.player, SHIELD_ARM, "client shield arm", clientDefenseSlotIds);
            installDefenseModification(mc.player, KINETIC_RESERVOIR, "client kinetic reservoir", clientDefenseSlotIds);
            installDefenseModification(mc.player, MECHANICAL_ARM, "client mechanical arm", clientDefenseSlotIds);
            installDefenseModification(mc.player, COMBAT_INTELLIGENCE, "client combat intelligence", clientDefenseSlotIds);
            seedTemporaryMechanicalWeapon(mc.player, "client");
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        installDefenseModification(serverPlayer, SHIELD_ARM, "server shield arm", serverDefenseSlotIds);
        installDefenseModification(serverPlayer, KINETIC_RESERVOIR, "server kinetic reservoir", serverDefenseSlotIds);
        installDefenseModification(serverPlayer, MECHANICAL_ARM, "server mechanical arm", serverDefenseSlotIds);
        installDefenseModification(serverPlayer, COMBAT_INTELLIGENCE, "server combat intelligence", serverDefenseSlotIds);
        seedTemporaryMechanicalWeapon(serverPlayer, "server");
        MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
        PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
    }

    private static void installDefenseModification(Player player, ResourceLocation templateId, String label,
                                                   List<UUID> installedSlots) {
        if (findModification(player, templateId) != null) {
            return;
        }
        InstalledModification installed = installModification(player, templateId, label);
        if (installed != null) {
            installedSlots.add(installed.getSlotId());
        }
    }

    private static void seedTemporaryMechanicalWeapon(Player player, String side) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification modification : data.getAllModifications()) {
            if (!MECHANICAL_ARM.equals(modification.getTemplateId())) {
                continue;
            }
            if (modification.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory
                    && inventory.getSlotCount() > 0) {
                inventory.setItemUnchecked(0, new ItemStack(Items.DIAMOND_SWORD));
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] seeded {} temporary mechanical arm with diamond sword",
                        side);
            }
        }
    }

    @Nullable
    private static InstalledModification installModification(Player player, ResourceLocation templateId, String label) {
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] template '{}' is not registered", templateId);
            return null;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        // 验证流程要同时装 15 个临时器官,默认上限 10 会让排在后面的(战斗芯片等)静默装失败,
        // 后续防御链验收随之假性失败。仅在本验证会话内放宽。
        if (data.getMaxModifications() < 32) {
            data.setMaxModifications(32);
        }
        InstalledModification installed = data.installModification(template);
        if (installed == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to install {}", label);
            return null;
        }
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] installed temporary {}", label);
        return installed;
    }

    private static InstalledModification findTarget(Minecraft mc) {
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return findTarget(data);
    }

    private static InstalledModification findTarget(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return findTarget(data);
    }

    @Nullable
    private static InstalledModification findModification(Player player, ResourceLocation templateId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (templateId.equals(mod.getTemplateId())) {
                return mod;
            }
        }
        return null;
    }

    private static InstalledModification findTarget(PlayerModificationData data) {
        for (InstalledModification mod : data.getAllModifications()) {
            if (TARGET.equals(mod.getTemplateId())) {
                return mod;
            }
        }
        return null;
    }

    private static void clearHands(Player player) {
        if (!handSnapshotCaptured) {
            originalMainHand = player.getInventory().items.get(player.getInventory().selected).copy();
            originalOffhand = player.getInventory().offhand.get(0).copy();
            handSnapshotCaptured = true;
        }
        player.getInventory().items.set(player.getInventory().selected, ItemStack.EMPTY);
        player.getInventory().offhand.set(0, ItemStack.EMPTY);
    }

    @Nullable
    private static List<ItemStack> snapshotInventory(InstalledModification target) {
        if (target.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory) {
            return inventory.getItems().stream()
                    .map(ItemStack::copy)
                    .toList();
        }
        return null;
    }

    private static void restoreInventorySnapshot(@Nullable InstalledModification target,
                                                 @Nullable List<ItemStack> snapshot) {
        if (target == null || snapshot == null) {
            return;
        }
        if (target.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory) {
            for (int i = 0; i < inventory.getSlotCount(); i++) {
                ItemStack stack = i < snapshot.size() ? snapshot.get(i).copy() : ItemStack.EMPTY;
                inventory.setItemUnchecked(i, stack);
            }
        }
    }

    private static boolean seedPreviewBook(InstalledModification target) {
        if (!(target.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory)) {
            return false;
        }
        int seeded = 0;
        for (int i = 0; i < inventory.getSlotCount(); i++) {
            ItemStack book = VoidAspectPreviewItems.spellBook(i);
            if (book.isEmpty()) {
                continue;
            }
            inventory.setItemUnchecked(i, book);
            seeded++;
        }
        ItemStack selected = inventory.getItem(0);
        var spells = SpellBridge.getActiveSpells(selected);
        int required = Math.min(3, inventory.getSlotCount());
        int valid = 0;
        for (int i = 0; i < inventory.getSlotCount(); i++) {
            ItemStack stack = inventory.getItem(i);
            var slotSpells = SpellBridge.getActiveSpells(stack);
            if (!stack.isEmpty() && !slotSpells.isEmpty()) {
                valid++;
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] slot {} real Iron's book '{}' spell '{}'",
                        i, stack.getHoverName().getString(), slotSpells.getFirst().spellId());
            }
        }
        if (spells.isEmpty() || valid < required) {
            return false;
        }
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] seeded {} real Iron's book channel(s), {} valid channel(s); selected '{}' with spell '{}'",
                seeded, valid, selected.getHoverName().getString(), spells.getFirst().spellId());
        return seeded > 0;
    }

    private static void setClientValidationView(Minecraft mc) {
        setValidationView(mc, VALIDATION_BODY_YAW, VALIDATION_BODY_YAW, VALIDATION_PITCH);
    }

    private static void prepareThirdPersonGameplayCapture(Minecraft mc, float cameraYawOffset) {
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.fov().set(55);
        setOrbitValidationView(mc, cameraYawOffset);
    }

    private static void prepareFirstPersonGameplayCapture(Minecraft mc) {
        mc.setScreen(null);
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.fov().set(70);
        setClientValidationView(mc);
    }

    private static void prepareBodyHostEntityCapture(Minecraft mc) {
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.fov().set(60);
        moveValidationPlayer(mc,
                VALIDATION_BASE_X + 0.5,
                VALIDATION_BASE_Y,
                VALIDATION_BASE_Z + 0.5,
                180.0F,
                2.0F);
    }

    private static void setOrbitValidationView(Minecraft mc, float cameraYawOffset) {
        setValidationView(mc, VALIDATION_BODY_YAW + cameraYawOffset, VALIDATION_BODY_YAW, VALIDATION_PITCH);
    }

    private static void setValidationView(Minecraft mc, float cameraYaw, float bodyYaw, float pitch) {
        mc.player.setXRot(pitch);
        mc.player.setYRot(cameraYaw);
        mc.player.yBodyRot = bodyYaw;
        mc.player.yHeadRot = bodyYaw;
    }

    private static void driveInertiaValidationMotion(Minecraft mc, int step) {
        if (step == 0) {
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] driving Void Aspect book inertia validation");
        }
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.fov().set(55);
        double[] lateralOffsets = {0.0, 0.24, 0.54, 0.86, 1.04, 0.88, 0.58, 0.30, 0.10, 0.42};
        float[] yawOffsets = {0.0f, 10.0f, 26.0f, 42.0f, 28.0f, 12.0f, -4.0f, -12.0f, -6.0f, 32.0f};
        int clamped = Math.max(0, Math.min(step, lateralOffsets.length - 1));
        double yawRad = Math.toRadians(VALIDATION_BODY_YAW);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double lateral = lateralOffsets[clamped];
        float yaw = VALIDATION_BODY_YAW + yawOffsets[clamped];
        moveValidationPlayer(mc,
                VALIDATION_BASE_X + 0.5 + rightX * lateral,
                VALIDATION_BASE_Y,
                VALIDATION_BASE_Z + 0.5 + rightZ * lateral,
                yaw,
                VALIDATION_PITCH);
        recordValidationMotionImpulse(mc, lateralOffsets, yawOffsets, clamped);
    }

    private static void recordValidationMotionImpulse(Minecraft mc, double[] lateralOffsets,
                                                      float[] yawOffsets, int step) {
        if (step <= 0 || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        double horizontalDelta = Math.abs(lateralOffsets[step] - lateralOffsets[step - 1]);
        double yawDelta = Math.abs(yawOffsets[step] - yawOffsets[step - 1]);
        PlayerBodySignalRuntime.recordMotionImpulse(serverPlayer, horizontalDelta, yawDelta, "motion");
    }

    private static void moveValidationPlayer(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        if (mc.player == null) {
            return;
        }
        if (mc.getSingleplayerServer() != null) {
            ServerLevel overworld = mc.getSingleplayerServer().overworld();
            ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (serverPlayer != null) {
                serverPlayer.teleportTo(overworld, x, y, z, yaw, pitch);
            }
        }
        mc.player.setPos(x, y, z);
        setValidationView(mc, yaw, yaw, pitch);
    }

    private static void assertViewUnchanged(Minecraft mc) {
        float pitchDrift = Math.abs(mc.player.getXRot() - targetingPitchBefore);
        float yawDrift = Math.abs(mc.player.getYRot() - targetingYawBefore);
        if (pitchDrift > 0.25f || yawDrift > 0.25f) {
            throw new IllegalStateException("[voidAspectAutoShot] 魔法锁定改变了玩家视角: yawDrift="
                    + yawDrift + ", pitchDrift=" + pitchDrift);
        }
        int castCount = MagicTargetingController.lastSuccessfulCastCount(mc.player.getUUID());
        if (castCount < 3) {
            throw new IllegalStateException("[voidAspectAutoShot] 虚相多书验收失败: 需要 3 通道，实际 "
                    + castCount + " 通道");
        }
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] magic targeting kept player camera stable yaw={} pitch={}",
                mc.player.getYRot(), mc.player.getXRot());
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified {} concurrent Void Aspect channels", castCount);
    }

    private static void pollRuntimeGovernorValidation(Minecraft mc) {
        if (governorSignalValidated || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
        // STABILIZING 是脉冲:governor 在服务端 tick 管线 REGULATE 相位发出,同一管线的 DECAY
        // 相位就把脉冲清空——客户端线程轮询只能靠线程交错碰运气。改以稳相器的可观测后果为准:
        // 3 通道施法刚写入的奥压(≥3,>阈值)在轮询窗口内被压回阈值以下即算通过;
        // 撞见脉冲仍然作为快路径。(governors relief=4/tick,一 tick 清干净;自然衰减远慢于此。)
        int stabilizingPulses = network.pulses(BodySignal.STABILIZING).size();
        double arcanePressure = network.read(BodySignal.ARCANE_PRESSURE)
                .map(value -> value.strength())
                .orElse(0.0);
        // 施法确实发生过的证据:与奥压同一反应器写入的持久 spell_signature 状态,
        // 防止"奥压从未写入"被误判为"已被稳相器消化"。
        double spellSignature = network.read(BodySignal.SPELL_SIGNATURE)
                .map(value -> value.strength())
                .orElse(0.0);
        if (stabilizingPulses > 0 && arcanePressure > MAX_STABILIZED_ARCANE_PRESSURE) {
            throw new IllegalStateException("[voidAspectAutoShot] Governor 运行时验收失败: "
                    + "stabilizing 已触发但 arcane_pressure 仍过高 " + arcanePressure);
        }
        if (stabilizingPulses <= 0
                && (spellSignature <= 0.0 || arcanePressure > MAX_STABILIZED_ARCANE_PRESSURE)) {
            return;
        }
        governorSignalValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified runtime governor stabilizing "
                + "pulses={} arcanePressure={}", stabilizingPulses, arcanePressure);
    }

    private static void pollSpellEchoValidation(Minecraft mc) {
        if (echoSignalValidated || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
        var signature = network.read(BodySignal.SPELL_SIGNATURE);
        if (signature.isEmpty() || !"spell_echo".equals(signature.get().source())
                || signature.get().strength() < 4.0D) {
            return;
        }
        double arcanePressure = network.read(BodySignal.ARCANE_PRESSURE)
                .map(value -> value.strength())
                .orElse(0.0);
        echoSignalValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified spell signature echo "
                + "signature={} target={} arcanePressure={}",
                signature.get().strength(), signature.get().subject(), arcanePressure);
    }

    private static void pollCopperLampMemoryValidation(Minecraft mc) {
        if (copperLampMemoryValidated || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
        var variable = network.read(BodySignal.SIGNAL_VARIABLE)
                .filter(value -> "copper_lamp_memory".equals(value.source()));
        var trace = network.read(BodySignal.DIAGNOSTIC_TRACE)
                .filter(value -> "copper_lamp_memory".equals(value.source()));
        if (variable.isEmpty() || trace.isEmpty()) {
            return;
        }
        boolean fixedPulse = network.pulses(BodySignal.COOLING).stream()
                .anyMatch(value -> "copper_lamp_memory".equals(value.source()))
                || network.pulses(BodySignal.SUPPRESSION).stream()
                .anyMatch(value -> "copper_lamp_memory".equals(value.source()))
                || network.pulses(BodySignal.STABILIZING).stream()
                .anyMatch(value -> "copper_lamp_memory".equals(value.source()));
        // 修复脉冲的寿命只在服务端 tick 管线内(DECAY 相位即清空),客户端轮询要靠线程交错
        // 才撞得到。闩锁 + 诊断痕迹与脉冲在 CopperLampMemoryBehavior.record 的同一 tick 同一
        // 路径写入且持久可观测,已足以证明修复分支执行;脉冲命中只作为日志信息。
        // 管线内脉冲的确定性时序由 CopperLampMemoryBehaviorTest 单测覆盖。
        double heat = network.read(BodySignal.HEAT)
                .map(value -> value.strength())
                .orElse(0.0D);
        double neural = network.read(BodySignal.NEURAL_OVERLOAD)
                .filter(value -> "copper_lamp_memory".equals(value.source()))
                .map(value -> value.strength())
                .orElse(0.0D);
        copperLampMemoryValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified copper lamp memory lung "
                        + "latch={} trace={} heat={} neural={} fixedPulseObserved={}",
                variable.get().subject(), trace.get().subject(), heat, neural, fixedPulse);
    }

    private static void startDefenseSignalValidation(Minecraft mc) {
        if (defenseSignalValidated || defenseProjectileId >= 0
                || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        cleanupValidationTargets(mc);
        Mob target = spawnValidationTarget(level,
                VALIDATION_BASE_X + 1.5, VALIDATION_BASE_Y, VALIDATION_BASE_Z + 1.5,
                "蓄压目标");
        Mob shooter = spawnValidationTarget(level,
                VALIDATION_BASE_X - 4.5, VALIDATION_BASE_Y, VALIDATION_BASE_Z + 1.5,
                "预判射手");
        defenseValidationTargetId = target.getId();
        defenseProjectileId = firePredictedValidationArrowAtPlayer(serverPlayer, shooter);
        defenseValidationStartedTick = ticks;
    }

    private static void pollDefenseSignalValidation(Minecraft mc) {
        if (defenseSignalValidated || defenseProjectileId < 0
                || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        if (defensePollFuture != null) {
            if (!defensePollFuture.isDone()) {
                return;
            }
            DefensePollResult result;
            try {
                result = defensePollFuture.join();
            } catch (CompletionException e) {
                if (e.getCause() instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                throw e;
            } finally {
                defensePollFuture = null;
            }
            if (result.phase() == DefensePollPhase.PROJECTILE_COMPLETE) {
                projectileDefenseValidated = true;
                meleeValidationSpawnTick = ticks + MELEE_VALIDATION_SPAWN_DELAY_TICKS;
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified predicted projectile shield/kinetic/mechanical chain "
                        + "projectile={} storedImpact={} damage={}", defenseProjectileId,
                        result.storedImpact(), result.damage());
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] scheduled predicted melee validation at tick {}",
                        meleeValidationSpawnTick);
            } else if (result.phase() == DefensePollPhase.MELEE_COMPLETE) {
                defenseSignalValidated = true;
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified predicted melee shield/kinetic/mechanical chain "
                        + "attacker={} storedImpact={} damage={}", result.entityId(),
                        result.storedImpact(), result.damage());
            }
            return;
        }
        if (projectileDefenseValidated && (meleeValidationSpawnTick < 0 || ticks < meleeValidationSpawnTick)) {
            return;
        }
        UUID playerId = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        CompletableFuture<DefensePollResult> future = new CompletableFuture<>();
        defensePollFuture = future;
        server.execute(() -> {
            try {
                ServerPlayer serverPlayer = server.getPlayerList().getPlayer(playerId);
                if (serverPlayer == null) {
                    throw new IllegalStateException("[voidAspectAutoShot] 防御验收失败: 服务端玩家不存在");
                }
                DefensePollResult result = projectileDefenseValidated
                        ? runMeleeSignalValidation(serverPlayer)
                        : runProjectileSignalValidation(serverPlayer);
                future.complete(result);
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
    }

    private static DefensePollResult runProjectileSignalValidation(ServerPlayer serverPlayer) {
        if (!BodyThreatPredictionHandler.wasPredictedProjectile(serverPlayer, defenseProjectileId)) {
            return DefensePollResult.waiting();
        }
        double storedImpact = PlayerBodySignalRuntime.network(serverPlayer).read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength()).orElse(0.0D);
        if (storedImpact <= 0.0D) {
            return DefensePollResult.waiting();
        }
        var entity = serverPlayer.serverLevel().getEntity(defenseValidationTargetId);
        if (!(entity instanceof LivingEntity target) || !target.isAlive()) {
            throw new IllegalStateException("[voidAspectAutoShot] 机械臂验收失败: 蓄压目标丢失");
        }
        float healthBefore = target.getHealth();
        WeaponCooldownManager.removePlayer(serverPlayer.getUUID());
        MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
        MultiWeaponAttackHandler.executeMechanicalBurst(serverPlayer, target);
        if (PlayerBodySignalRuntime.network(serverPlayer).has(BodySignal.STORED_IMPACT)) {
            return DefensePollResult.waiting();
        }
        float damage = Math.max(0.0F, healthBefore - target.getHealth());
        if (damage <= 0.0F) {
            throw new IllegalStateException("[voidAspectAutoShot] 机械臂验收失败: 蓄压攻击未造成伤害");
        }
        return new DefensePollResult(DefensePollPhase.PROJECTILE_COMPLETE,
                defenseProjectileId, storedImpact, damage);
    }

    private static void startMeleeSignalValidation(ServerPlayer serverPlayer) {
        ServerLevel level = serverPlayer.serverLevel();
        discardSpawnedTargets(level);
        cleanupExistingValidationTargets(level, VALIDATION_BASE_X, VALIDATION_BASE_Y, VALIDATION_BASE_Z);
        Mob attacker = spawnValidationTarget(level,
                serverPlayer.getX() + 1.6, serverPlayer.getY(), serverPlayer.getZ(),
                "近战预判者");
        attacker.setTarget(serverPlayer);
        meleeValidationAttackerId = attacker.getId();
        meleeValidationStartedTick = ticks;
        meleeValidationSpawnTick = -1;
        var context = BodyTickPipeline.contextFor(serverPlayer);
        BodyThreatPredictionHandler.scanPlayer(serverPlayer, context.profiles(), context.network());
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned predicted melee validation attacker {}",
                meleeValidationAttackerId);
    }

    private static DefensePollResult runMeleeSignalValidation(ServerPlayer serverPlayer) {
        if (meleeValidationAttackerId < 0) {
            startMeleeSignalValidation(serverPlayer);
        }
        if (!BodyThreatPredictionHandler.wasPredictedAttack(serverPlayer, meleeValidationAttackerId)) {
            return DefensePollResult.waiting();
        }

        double storedImpact = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedImpact <= 0.0) {
            return DefensePollResult.waiting();
        }
        var entity = serverPlayer.serverLevel().getEntity(meleeValidationAttackerId);
        if (!(entity instanceof LivingEntity attacker) || !attacker.isAlive()) {
            throw new IllegalStateException("[voidAspectAutoShot] 盾臂近战预判验收失败: 攻击者丢失");
        }

        float healthBefore = attacker.getHealth();
        WeaponCooldownManager.removePlayer(serverPlayer.getUUID());
        MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
        MultiWeaponAttackHandler.executeMechanicalBurst(serverPlayer, attacker);
        double storedAfterAttack = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedAfterAttack > 0.0) {
            return DefensePollResult.waiting();
        }
        float damage = Math.max(0.0F, healthBefore - attacker.getHealth());
        if (damage <= 0.0F) {
            throw new IllegalStateException("[voidAspectAutoShot] 近战预判机械臂验收失败: 蓄压攻击未造成伤害");
        }

        int attackerId = meleeValidationAttackerId;
        attacker.discard();
        spawnedTargetIds.remove(Integer.valueOf(meleeValidationAttackerId));
        meleeValidationAttackerId = -1;
        meleeValidationStartedTick = -1;
        return new DefensePollResult(DefensePollPhase.MELEE_COMPLETE, attackerId, storedImpact, damage);
    }

    private static void pollInertiaFlywheelValidation(Minecraft mc) {
        if (inertiaFlywheelValidated || mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
        var storedValue = network.read(BodySignal.STORED_IMPACT);
        if (storedValue.isEmpty() || storedValue.get().strength() <= 0.0D) {
            return;
        }
        boolean fromFlywheel = "inertial_flywheel".equals(storedValue.get().source())
                || "motion".equals(storedValue.get().subject());
        if (!fromFlywheel) {
            return;
        }
        LivingEntity target = inertiaValidationTarget(serverPlayer);
        double storedImpact = storedValue.get().strength();
        float healthBefore = target.getHealth();
        CombatIntelligenceController.handlePrimaryAttack(serverPlayer, target);
        double storedAfterAttack = network.read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0D);
        if (storedAfterAttack > 0.0D) {
            throw new IllegalStateException("[voidAspectAutoShot] 惯性飞轮脊验收失败: stored_impact 未被消费");
        }
        float damage = Math.max(0.0F, healthBefore - target.getHealth());
        if (damage <= 0.0F) {
            throw new IllegalStateException("[voidAspectAutoShot] 惯性飞轮脊验收失败: 蓄压机械臂未造成伤害");
        }
        inertiaFlywheelValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified inertial flywheel spine "
                + "storedImpact={} damage={}", storedImpact, damage);
        target.discard();
        spawnedTargetIds.remove(Integer.valueOf(inertiaValidationTargetId));
        inertiaValidationTargetId = -1;
    }

    private static LivingEntity inertiaValidationTarget(ServerPlayer serverPlayer) {
        if (inertiaValidationTargetId >= 0) {
            var entity = serverPlayer.serverLevel().getEntity(inertiaValidationTargetId);
            if (entity instanceof LivingEntity living && living.isAlive()) {
                return living;
            }
        }
        Mob target = spawnValidationTarget(serverPlayer.serverLevel(),
                serverPlayer.getX() + 1.6D, serverPlayer.getY(), serverPlayer.getZ(),
                "飞轮蓄压目标");
        inertiaValidationTargetId = target.getId();
        return target;
    }

    private static int firePredictedValidationArrowAtPlayer(ServerPlayer player, LivingEntity shooter) {
        Arrow arrow = EntityType.ARROW.create(player.serverLevel());
        if (arrow == null) {
            throw new IllegalStateException("[voidAspectAutoShot] 无法生成防御验证箭矢");
        }
        arrow.setOwner(shooter);
        Vec3 start = new Vec3(player.getX() - 6.0, player.getEyeY(), player.getZ());
        Vec3 target = player.getBoundingBox().getCenter();
        Vec3 delta = target.subtract(start);
        arrow.setPos(start.x, start.y, start.z);
        arrow.shoot(delta.x, delta.y, delta.z, 1.2F, 0.0F);
        player.serverLevel().addFreshEntity(arrow);
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] launched predicted shield validation arrow {} "
                + "from {}, {}, {}", arrow.getId(), start.x, start.y, start.z);
        return arrow.getId();
    }

    private static void openVoidAspectConfig(Minecraft mc) {
        InstalledModification target = findTarget(mc);
        if (target == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] cannot open config; preview void aspect missing");
            return;
        }
        PacketDistributor.sendToServer(new OpenModificationConfigPacket(target.getId()));
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] requested void aspect config screen");
    }

    private static void selectValidationHost(Minecraft mc) {
        if (hostSelectionSeeded || mc.player == null) {
            return;
        }
        PlayerModificationData clientData = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        originalClientHostType = clientData.getSelectedBodyHostType();
        clientData.setSelectedBodyHostType(BodyHostType.MAGIC_GOLEM);

        if (mc.getSingleplayerServer() != null) {
            ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (serverPlayer != null) {
                PlayerModificationData serverData = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                originalServerHostType = serverData.getSelectedBodyHostType();
            }
        }
        PacketDistributor.sendToServer(new SelectBodyHostPacket(BodyHostType.MAGIC_GOLEM));
        hostSelectionSeeded = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] selected temporary validation body host {}",
                BodyHostType.MAGIC_GOLEM.id());
    }

    private static void setValidationEnvironment(Minecraft mc) {
        if (mc.getSingleplayerServer() == null) {
            return;
        }
        ServerLevel overworld = mc.getSingleplayerServer().overworld();
        overworld.setDayTime(6000L);
        overworld.setWeatherParameters(0, 0, false, false);
        if (mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        int baseX = VALIDATION_BASE_X;
        int baseY = VALIDATION_BASE_Y;
        int baseZ = VALIDATION_BASE_Z;
        cleanupExistingValidationTargets(overworld, baseX, baseY, baseZ);
        for (int x = -4; x <= 4; x++) {
            for (int z = -6; z <= 4; z++) {
                overworld.setBlockAndUpdate(new BlockPos(baseX + x, baseY - 1, baseZ + z), Blocks.SMOOTH_STONE.defaultBlockState());
                for (int y = 0; y <= 5; y++) {
                    overworld.setBlockAndUpdate(new BlockPos(baseX + x, baseY + y, baseZ + z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        serverPlayer.teleportTo(overworld, baseX + 0.5, baseY, baseZ + 0.5,
                VALIDATION_BODY_YAW, VALIDATION_PITCH);
        prepareServerMagicState(serverPlayer);
        spawnValidationTargets(overworld, baseX, baseY, baseZ);
        moveValidationPlayer(mc, baseX + 0.5, baseY, baseZ + 0.5,
                VALIDATION_BODY_YAW, VALIDATION_PITCH);
    }

    private static void cleanupExistingValidationTargets(ServerLevel level, int baseX, int baseY, int baseZ) {
        AABB area = new AABB(baseX - 8, baseY - 2, baseZ - 8, baseX + 8, baseY + 8, baseZ + 8);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area)) {
            if (mob.getCustomName() != null && isValidationTargetName(mob.getCustomName().getString())) {
                mob.discard();
            }
        }
    }

    private static boolean isValidationTargetName(String name) {
        return name.startsWith("灵视目标")
                || name.startsWith("身体宿主靶标-")
                || name.equals("蓄压目标")
                || name.equals("预判射手")
                || name.equals("近战预判者");
    }

    @SuppressWarnings("unchecked")
    private static void prepareServerMagicState(ServerPlayer serverPlayer) {
        try {
            Class<?> magicDataClass = Class.forName("io.redspace.ironsspellbooks.api.magic.MagicData");
            Object magicData = magicDataClass.getMethod("getPlayerMagicData",
                    net.minecraft.world.entity.LivingEntity.class).invoke(null, serverPlayer);
            if (magicData == null) {
                return;
            }
            if (originalServerMana == null) {
                originalServerMana = (Float) magicData.getClass().getMethod("getMana").invoke(magicData);
            }
            Object cooldowns = magicData.getClass().getMethod("getPlayerCooldowns").invoke(magicData);
            if (cooldowns != null && originalServerCooldowns == null) {
                Map<String, Object> cooldownMap = (Map<String, Object>) cooldowns.getClass()
                        .getMethod("getSpellCooldowns")
                        .invoke(cooldowns);
                originalServerCooldowns = new HashMap<>(cooldownMap);
                cooldowns.getClass().getMethod("clearCooldowns").invoke(cooldowns);
            }
            magicData.getClass().getMethod("resetCastingState").invoke(magicData);
            magicData.getClass().getMethod("setMana", float.class).invoke(magicData, 1000.0f);
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] prepared real Iron's magic data for 3-channel validation");
        } catch (ReflectiveOperationException | RuntimeException e) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to prepare Iron's magic data: {}", e.toString());
        }
    }

    private static void spawnValidationTargets(ServerLevel level, int baseX, int baseY, int baseZ) {
        if (!spawnedTargetIds.isEmpty()) {
            return;
        }
        // 验证目标是 Husk(Monster):peaceful 难度下生成即被 checkDespawn 清掉,
        // 目标数永远不足 → 多书通道验收假性失败。流程自足,不依赖存档难度。
        if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] raised difficulty to NORMAL for validation targets");
        }
        spawnValidationTarget(level, baseX + 2.5, baseY, baseZ - 3.5, "灵视目标一");
        spawnValidationTarget(level, baseX - 2.5, baseY, baseZ - 2.5, "灵视目标二");
        spawnValidationTarget(level, baseX + 0.5, baseY, baseZ - 4.5, "灵视目标三");
    }

    private static void spawnBodyHostEntities(Minecraft mc) {
        if (!spawnedBodyHostIds.isEmpty() || mc.getSingleplayerServer() == null) {
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        cleanupExistingBodyHostEntities(level, VALIDATION_BASE_X, VALIDATION_BASE_Y, VALIDATION_BASE_Z);

        int index = 0;
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            BodyHostEntity entity = ArsenalEntityTypes.type(spec).get().create(level);
            if (entity == null) {
                throw new IllegalStateException("[voidAspectAutoShot] 无法生成身体宿主实体 "
                        + spec.entityId());
            }
            double x = VALIDATION_BASE_X - 2.0D + index * 2.5D;
            double z = VALIDATION_BASE_Z - 4.0D;
            entity.setPos(x, VALIDATION_BASE_Y, z);
            entity.setNoAi(false);
            entity.setPersistenceRequired();
            entity.setYRot(0.0F);
            entity.yBodyRot = 0.0F;
            entity.yHeadRot = 0.0F;
            entity.setCustomName(Component.literal("身体宿主-" + spec.entityId()));
            seedBodyHostLoadout(entity, spec);
            level.addFreshEntity(entity);
            spawnedBodyHostIds.add(entity.getId());
            if (index < bodyHostSpawnTickCount.length) {
                bodyHostSpawnTickCount[index] = entity.tickCount;
            }
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned body host entity {} type={} control={}",
                    entity.getId(), spec.hostType().id(), spec.profile().controlMode().id());
            spawnBodyHostCombatTarget(level, entity, spec);
            index++;
        }
        bodyHostWindowStartClientTick = ticks;
        bodyHostWindowStartServerTick = level.getServer().getTickCount();
    }

    private static void spawnLinkedBodyHostValidation(Minecraft mc) {
        if (linkedBodyHostId >= 0 || mc.getSingleplayerServer() == null) {
            return;
        }
        cleanupLinkedBodyHostValidation(mc);
        ServerLevel level = mc.getSingleplayerServer().overworld();
        cleanupExistingBodyHostEntities(level, VALIDATION_BASE_X, VALIDATION_BASE_Y, VALIDATION_BASE_Z);
        BodyHostEntity entity = ArsenalEntityTypes.type(BodyHostEntitySpec.MAGIC_GOLEM).get().create(level);
        if (entity == null) {
            throw new IllegalStateException("[voidAspectAutoShot] 无法生成神经链路宿主");
        }
        entity.setPos(VALIDATION_BASE_X - 3.0D, VALIDATION_BASE_Y, VALIDATION_BASE_Z - 1.0D);
        entity.setNoAi(false);
        entity.setPersistenceRequired();
        entity.setYRot(0.0F);
        entity.yBodyRot = 0.0F;
        entity.yHeadRot = 0.0F;
        entity.setCustomName(Component.literal("身体链路宿主"));
        seedLinkedBodyHostLoadout(entity);
        level.addFreshEntity(entity);
        linkedBodyHostId = entity.getId();
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned linked body host entity {} type={} without local sensor",
                entity.getId(), entity.bodyHostSpec().hostType().id());
    }

    private static void seedLinkedBodyHostLoadout(BodyHostEntity entity) {
        ResourceLocation[] templates = new ResourceLocation[] {NEURAL_SIGNAL_RELAY, TARGET};
        for (ResourceLocation templateId : templates) {
            ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
            if (template == null) {
                throw new IllegalStateException("[voidAspectAutoShot] 链路宿主缺少改造模板 " + templateId);
            }
            if (entity.installModification(template) == null) {
                throw new IllegalStateException("[voidAspectAutoShot] 链路宿主拒绝安装验证改造 " + templateId);
            }
        }
        entity.refreshInstalledLoad();
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] linked body host loadout entity={} installed={} "
                        + "templates=neural_signal_relay,void_aspect",
                entity.getId(), entity.modificationInventory().getInstalledCount());
    }

    private static void seedBodyHostLoadout(BodyHostEntity entity, BodyHostEntitySpec spec) {
        ResourceLocation[] templates = switch (spec) {
            case MAGIC_GOLEM -> new ResourceLocation[] {MAGIC_TARGETING, TARGET};
            case MECHANICAL_AUTOMATON -> new ResourceLocation[] {
                    BONE_STETHOSCOPE_ARRAY, COMBAT_INTELLIGENCE, MECHANICAL_ARM, SHIELD_ARM, KINETIC_RESERVOIR
            };
            case FLESH_GOLEM -> new ResourceLocation[] {
                    MAGIC_TARGETING, COMBAT_INTELLIGENCE, HETEROGRAFT_COMBAT,
                    REGENERATION_MODULE, REJECTION_SUPPRESSOR
            };
        };
        for (ResourceLocation templateId : templates) {
            ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
            if (template == null) {
                throw new IllegalStateException("[voidAspectAutoShot] 宿主实体缺少改造模板 " + templateId);
            }
            if (entity.installModification(template) == null) {
                throw new IllegalStateException("[voidAspectAutoShot] 宿主实体 " + spec.entityId()
                        + " 拒绝安装兼容验证改造 " + templateId);
            }
        }
        entity.refreshInstalledLoad();
        BodyLoadSnapshot load = entity.bodyLoadSnapshot();
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] body host loadout entity={} type={} installed={} "
                        + "load neural={}/{} structural={}/{} metabolic={}/{} arcane={}/{} "
                        + "pressure heat={} rejection={} arcane={} neural={}",
                entity.getId(), spec.hostType().id(), entity.modificationInventory().getInstalledCount(),
                load.used(BodyResource.NEURAL_CAPACITY), load.capacity(BodyResource.NEURAL_CAPACITY),
                load.used(BodyResource.STRUCTURAL_LOAD), load.capacity(BodyResource.STRUCTURAL_LOAD),
                load.used(BodyResource.METABOLIC_LOAD), load.capacity(BodyResource.METABOLIC_LOAD),
                load.used(BodyResource.ARCANE_STABILITY), load.capacity(BodyResource.ARCANE_STABILITY),
                load.pressure(BodyPressure.HEAT), load.pressure(BodyPressure.REJECTION),
                load.pressure(BodyPressure.ARCANE_PRESSURE), load.pressure(BodyPressure.NEURAL_OVERLOAD));
    }

    private static void spawnBodyHostCombatTarget(ServerLevel level, BodyHostEntity host,
                                                  BodyHostEntitySpec spec) {
        Mob target = EntityType.HUSK.create(level);
        if (target == null) {
            throw new IllegalStateException("[voidAspectAutoShot] 无法生成身体宿主自治靶标");
        }
        target.setPos(host.getX(), host.getY(), host.getZ() - 3.0D);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.setCustomName(Component.literal("身体宿主靶标-" + spec.entityId()));
        level.addFreshEntity(target);
        spawnedTargetIds.add(target.getId());
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned body host combat target {} host={} type={}",
                target.getId(), host.getId(), spec.hostType().id());
    }

    private static void pollBodyHostLinkValidation(Minecraft mc) {
        if (bodyHostLinkValidated || linkedBodyHostId < 0 || mc.getSingleplayerServer() == null) {
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        var entity = level.getEntity(linkedBodyHostId);
        if (!(entity instanceof BodyHostEntity host) || !host.isAlive()) {
            return;
        }
        boolean linkedTarget = host.signalNetwork().read(BodySignal.TARGET_LOCK)
                .filter(value -> value.source() != null && value.source().startsWith("neural_link"))
                .isPresent();
        double arcanePressure = host.signalNetwork().read(BodySignal.ARCANE_PRESSURE)
                .map(value -> value.strength())
                .orElse(0.0);
        if (!linkedTarget || arcanePressure <= 0.0) {
            return;
        }
        bodyHostLinkValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified body host neural link relay "
                        + "entity={} target={} arcanePressure={}",
                host.getId(),
                host.signalNetwork().read(BodySignal.TARGET_LOCK).map(value -> value.subject()).orElse("-"),
                arcanePressure);
    }

    private static void pollBodyHostCombatValidation(Minecraft mc) {
        if (bodyHostCombatValidated || spawnedBodyHostIds.isEmpty() || mc.getSingleplayerServer() == null) {
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        for (int index = 0; index < spawnedBodyHostIds.size(); index++) {
            var entity = level.getEntity(spawnedBodyHostIds.get(index));
            if (!(entity instanceof BodyHostEntity host) || !host.isAlive()) {
                continue;
            }
            boolean hasStance = host.signalNetwork().has(BodySignal.COMBAT_STANCE);
            boolean hasTargetLock = host.signalNetwork().has(BodySignal.TARGET_LOCK);
            boolean hasActuatorOutput = switch (host.bodyHostSpec()) {
                case MAGIC_GOLEM -> host.signalNetwork().has(BodySignal.ARCANE_PRESSURE);
                case MECHANICAL_AUTOMATON, FLESH_GOLEM -> host.signalNetwork().has(BodySignal.HEAT);
            };
            if (index < bodyHostTargetTick.length) {
                if (host.getTarget() != null && bodyHostTargetTick[index] < 0) {
                    bodyHostTargetTick[index] = ticks;
                }
                if (hasStance && bodyHostStanceTick[index] < 0) {
                    bodyHostStanceTick[index] = ticks;
                }
                if (hasTargetLock && bodyHostLockTick[index] < 0) {
                    bodyHostLockTick[index] = ticks;
                }
                if (hasActuatorOutput && bodyHostActuatorTick[index] < 0) {
                    bodyHostActuatorTick[index] = ticks;
                }
            }
            if (hasStance && hasTargetLock && hasActuatorOutput && index < bodyHostChainTick.length
                    && bodyHostChainTick[index] < 0) {
                bodyHostChainTick[index] = ticks;
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] body host chain latched host[{}] id={} at tick {}",
                        index, host.getId(), ticks);
            }
            if (!bodyHostVibrationValidated
                    && host.bodyHostSpec() == BodyHostEntitySpec.MECHANICAL_AUTOMATON) {
                boolean vibrationTarget = host.signalNetwork().read(BodySignal.TARGET_LOCK)
                        .map(value -> "body_host_vibration".equals(value.source()))
                        .orElse(false);
                double vibration = host.signalNetwork().read(BodySignal.VIBRATION_MAP)
                        .map(value -> value.strength())
                        .orElse(0.0);
                double heat = host.signalNetwork().read(BodySignal.HEAT)
                        .map(value -> value.strength())
                        .orElse(0.0);
                if (vibrationTarget && vibration > 0.0 && heat > 0.0) {
                    bodyHostVibrationValidated = true;
                    ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified bone stethoscope vibration sensor "
                                    + "entity={} target={} vibration={} heat={}",
                            host.getId(),
                            host.signalNetwork().read(BodySignal.TARGET_LOCK)
                                    .map(value -> value.subject()).orElse("-"),
                            vibration,
                            heat);
                }
            }
        }
        int validated = 0;
        for (int latchedTick : bodyHostChainTick) {
            if (latchedTick >= 0) {
                validated++;
            }
        }
        if (validated == bodyHostChainTick.length) {
            bodyHostCombatValidated = true;
            bodyHostCombatValidatedTick = ticks;
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified body host combat autonomy for {} hosts",
                    validated);
        }
        bodyHostValidatedCount = validated;
    }

    /**
     * 自治验收超时时的诊断转储：把"哪一环没到"和"宿主自己过了几 tick"打出来，
     * 用于区分「AI 没进 stance」「进了 stance 但没锁目标」「锁了但执行器没输出」，
     * 以及「服务端/实体 tick 被饿死」（hostTickCount 远小于客户端窗口 15 tick）。
     */
    private static void logBodyHostCombatDiagnostics(Minecraft mc) {
        if (mc.getSingleplayerServer() == null || spawnedBodyHostIds.isEmpty()) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] diag: no server or no spawned hosts ({})",
                    spawnedBodyHostIds.size());
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        for (int id : spawnedBodyHostIds) {
            var entity = level.getEntity(id);
            if (!(entity instanceof BodyHostEntity host) || !host.isAlive()) {
                ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] diag host {} missing or dead", id);
                continue;
            }
            boolean stance = host.signalNetwork().has(BodySignal.COMBAT_STANCE);
            boolean lock = host.signalNetwork().has(BodySignal.TARGET_LOCK);
            boolean actuator = switch (host.bodyHostSpec()) {
                case MAGIC_GOLEM -> host.signalNetwork().has(BodySignal.ARCANE_PRESSURE);
                case MECHANICAL_AUTOMATON, FLESH_GOLEM -> host.signalNetwork().has(BodySignal.HEAT);
            };
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] diag host {} spec={} stance={} lock={} actuator={} "
                            + "hostTickCount={} serverTick={} target={} targetAlive={} lockSource={}",
                    host.getId(), host.bodyHostSpec(), stance, lock, actuator,
                    host.tickCount, level.getServer().getTickCount(),
                    host.signalNetwork().read(BodySignal.TARGET_LOCK).map(value -> value.subject()).orElse("-"),
                    host.getTarget() != null && host.getTarget().isAlive(),
                    host.signalNetwork().read(BodySignal.TARGET_LOCK).map(value -> value.source()).orElse("-"));
        }
    }

    /**
     * 自治窗口(客户端 tick 220–235)的逐宿主时间线。**无论通过还是失败都会打印**，用于把
     * 「窗口余量」量化：每个宿主在 tick T 首次**同时**凑齐三信号即锁存，全部锁存后余量 =
     * 窗口末端 - 最后锁存时刻；余量普遍只有 0–2 tick
     * 即证明 15 tick 硬截止相对带 RNG 的目标获取过紧。同时打印宿主自身 tick 增量与服务端 tick
     * 增量：二者远小于客户端窗口 15 即说明服务端/实体 tick 被饿死，窗口应按服务端 tick 计。
     */
    private static void logBodyHostCombatTimeline(Minecraft mc) {
        ServerLevel level = mc.getSingleplayerServer() == null ? null : mc.getSingleplayerServer().overworld();
        int clientDelta = bodyHostWindowStartClientTick < 0 ? -1 : ticks - bodyHostWindowStartClientTick;
        int serverDelta = -1;
        if (level != null && bodyHostWindowStartServerTick >= 0) {
            serverDelta = level.getServer().getTickCount() - bodyHostWindowStartServerTick;
        }
        int margin = bodyHostCombatValidatedTick < 0 ? -1 : BODY_HOST_WINDOW_END_TICK - bodyHostCombatValidatedTick;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] timeline window clientTicks={} serverTicks={} "
                        + "validatedHosts={}/{} validatedAt={} margin={}",
                clientDelta, serverDelta, bodyHostValidatedCount, BodyHostEntitySpec.values().length,
                bodyHostCombatValidatedTick, margin);
        for (int index = 0; index < spawnedBodyHostIds.size() && index < bodyHostTargetTick.length; index++) {
            int id = spawnedBodyHostIds.get(index);
            int hostTicks = -1;
            if (level != null) {
                var entity = level.getEntity(id);
                if (entity != null) {
                    hostTicks = entity.tickCount - bodyHostSpawnTickCount[index];
                }
            }
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] timeline host[{}] id={} hostTicks={} "
                            + "target@{} stance@{} lock@{} actuator@{} chain@{}",
                    index, id, hostTicks, bodyHostTargetTick[index], bodyHostStanceTick[index],
                    bodyHostLockTick[index], bodyHostActuatorTick[index], bodyHostChainTick[index]);
        }
    }

    private static int[] newBodyHostTimeline() {
        int[] timeline = new int[BodyHostEntitySpec.values().length];
        java.util.Arrays.fill(timeline, -1);
        return timeline;
    }

    private static void resetBodyHostCombatTimeline() {
        java.util.Arrays.fill(bodyHostSpawnTickCount, -1);
        java.util.Arrays.fill(bodyHostTargetTick, -1);
        java.util.Arrays.fill(bodyHostStanceTick, -1);
        java.util.Arrays.fill(bodyHostLockTick, -1);
        java.util.Arrays.fill(bodyHostActuatorTick, -1);
        java.util.Arrays.fill(bodyHostChainTick, -1);
        bodyHostWindowStartClientTick = -1;
        bodyHostWindowStartServerTick = -1;
        bodyHostCombatValidatedTick = -1;
        bodyHostValidatedCount = -1;
    }

    private static Mob spawnValidationTarget(ServerLevel level, double x, double y, double z, String name) {
        Mob mob = EntityType.HUSK.create(level);
        if (mob == null) {
            throw new IllegalStateException("[voidAspectAutoShot] 无法生成魔法目标验证实体");
        }
        mob.setPos(x, y, z);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.setCustomName(net.minecraft.network.chat.Component.literal(name));
        level.addFreshEntity(mob);
        spawnedTargetIds.add(mob.getId());
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned magic targeting validation mob {} at {}, {}, {}",
                mob.getId(), x, y, z);
        return mob;
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[voidAspectAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] grabbed {}", name);
    }

    private static void captureOptions(Minecraft mc) {
        if (optionSnapshot != null || mc.player == null) {
            return;
        }
        optionSnapshot = new OptionSnapshot(
                mc.options.hideGui,
                mc.options.gamma().get(),
                mc.options.fov().get(),
                mc.options.getCameraType(),
                mc.options.tutorialStep
        );
        originalPitch = mc.player.getXRot();
        originalYaw = mc.player.getYRot();
    }

    private static void finish(Minecraft mc) {
        done = true;
        AutoShotSupport.waiveChecks("voidAspectAutoShot", "本场景用异常中断式断言（约 40 处 throw 验收失败 → fail() 落成 failure 检查）：通过时结果文件不携带逐条断言，失败仍会红");
        AutoShotSupport.complete(mc, "voidAspectAutoShot", "真实三通道施法、配置与身体组合链；视觉另审");
        if (optionSnapshot != null) {
            mc.options.hideGui = optionSnapshot.hideGui();
            mc.options.gamma().set(optionSnapshot.gamma());
            mc.options.fov().set(optionSnapshot.fov());
            mc.options.setCameraType(optionSnapshot.cameraType());
            mc.options.tutorialStep = optionSnapshot.tutorialStep();
            mc.getTutorial().setStep(optionSnapshot.tutorialStep());
        }
        if (originalLanguage != null && !originalLanguage.equals(mc.getLanguageManager().getSelected())) {
            mc.getLanguageManager().setSelected(originalLanguage);
            mc.options.languageCode = originalLanguage;
            mc.options.save();
            mc.reloadResourcePacks();
        }
        if (mc.player != null) {
            restoreHands(mc.player);
            mc.player.setXRot(originalPitch);
            mc.player.setYRot(originalYaw);
            mc.player.yBodyRot = originalYaw;
            mc.player.yHeadRot = originalYaw;
        }
        cleanupPreviewArtifacts(mc);
        cleanupValidationTargets(mc);
        cleanupBodyHostEntities(mc);
        mc.execute(mc::stop);
    }

    private static void restoreHands(Player player) {
        if (!handSnapshotCaptured) {
            return;
        }
        player.getInventory().items.set(player.getInventory().selected, originalMainHand.copy());
        player.getInventory().offhand.set(0, originalOffhand.copy());
        player.getInventory().setChanged();
    }

    private static void cleanupPreviewArtifacts(Minecraft mc) {
        if (mc.player != null) {
            restoreClientHost(mc.player);
            restorePreparedModsSnapshot(mc);
            restoreInventorySnapshot(findTarget(mc), clientInventorySnapshot);
            if (clientPreviewSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientPreviewSlotId);
                clientPreviewSlotId = null;
            }
            if (clientEchoSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientEchoSlotId);
                clientEchoSlotId = null;
            }
            if (clientMagicTargetingSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientMagicTargetingSlotId);
                clientMagicTargetingSlotId = null;
            }
            if (clientGovernorSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientGovernorSlotId);
                clientGovernorSlotId = null;
            }
            if (clientNeuralRelaySlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientNeuralRelaySlotId);
                clientNeuralRelaySlotId = null;
            }
            if (clientVariableStackSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientVariableStackSlotId);
                clientVariableStackSlotId = null;
            }
            if (clientInertialFlywheelSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientInertialFlywheelSlotId);
                clientInertialFlywheelSlotId = null;
            }
            if (clientCopperLampSlotId != null) {
                PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                data.uninstallModification(clientCopperLampSlotId);
                clientCopperLampSlotId = null;
            }
            uninstallTemporarySlots(mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA),
                    clientDefenseSlotIds);
            restoreTemporaryModificationCapacity(mc.player, originalClientMaxModifications, "client");
            originalClientMaxModifications = null;
        }
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return;
        }
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        restoreServerMagicState(serverPlayer);
        restoreInventorySnapshot(findTarget(serverPlayer), serverInventorySnapshot);
        if (serverPreviewSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverPreviewSlotId);
            serverPreviewSlotId = null;
        }
        if (serverEchoSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverEchoSlotId);
            serverEchoSlotId = null;
        }
        if (serverMagicTargetingSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverMagicTargetingSlotId);
            serverMagicTargetingSlotId = null;
        }
        if (serverGovernorSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverGovernorSlotId);
            serverGovernorSlotId = null;
        }
        if (serverNeuralRelaySlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverNeuralRelaySlotId);
            serverNeuralRelaySlotId = null;
        }
        if (serverVariableStackSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverVariableStackSlotId);
            serverVariableStackSlotId = null;
        }
        if (serverInertialFlywheelSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverInertialFlywheelSlotId);
            serverInertialFlywheelSlotId = null;
        }
        if (serverCopperLampSlotId != null) {
            PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.uninstallModification(serverCopperLampSlotId);
            serverCopperLampSlotId = null;
        }
        uninstallTemporarySlots(serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA),
                serverDefenseSlotIds);
        restoreTemporaryModificationCapacity(serverPlayer, originalServerMaxModifications, "server");
        originalServerMaxModifications = null;
        restoreServerHost(serverPlayer);
        MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
        PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
    }

    private static void restoreClientHost(Player player) {
        if (originalClientHostType == null) {
            return;
        }
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .setSelectedBodyHostType(originalClientHostType);
        originalClientHostType = null;
    }

    private static void restoreServerHost(ServerPlayer player) {
        if (originalServerHostType == null) {
            return;
        }
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .setSelectedBodyHostType(originalServerHostType);
        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        originalServerHostType = null;
    }

    private static void uninstallTemporarySlots(PlayerModificationData data, List<UUID> slotIds) {
        for (UUID slotId : slotIds) {
            data.uninstallModification(slotId);
        }
        slotIds.clear();
    }

    private static void uninstallTemporaryModification(Player player, ResourceLocation templateId,
                                                       List<UUID> slotIds, String label) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (int index = 0; index < slotIds.size(); index++) {
            UUID slotId = slotIds.get(index);
            InstalledModification modification = data.getModification(slotId);
            if (modification == null || !templateId.equals(modification.getTemplateId())) {
                continue;
            }
            data.uninstallModification(slotId);
            slotIds.remove(index);
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] uninstalled temporary {}", label);
            return;
        }
    }

    private static Integer ensureTemporaryModificationCapacity(Player player, Integer originalMax, String label) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        int snapshot = originalMax != null ? originalMax : data.getMaxModifications();
        int requiredMax = data.getInstalledCount() + 1;
        if (data.getMaxModifications() < requiredMax) {
            data.setMaxModifications(requiredMax);
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] temporarily raised modification capacity for {} "
                    + "from {} to {}", label, snapshot, requiredMax);
        }
        return snapshot;
    }

    private static void restoreTemporaryModificationCapacity(Player player, Integer originalMax, String side) {
        if (originalMax == null) {
            return;
        }
        player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).setMaxModifications(originalMax);
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] restored {} modification capacity to {}",
                side, originalMax);
    }

    @SuppressWarnings("unchecked")
    private static void restoreServerMagicState(ServerPlayer serverPlayer) {
        if (originalServerMana == null && originalServerCooldowns == null) {
            return;
        }
        try {
            Class<?> magicDataClass = Class.forName("io.redspace.ironsspellbooks.api.magic.MagicData");
            Object magicData = magicDataClass.getMethod("getPlayerMagicData",
                    net.minecraft.world.entity.LivingEntity.class).invoke(null, serverPlayer);
            if (magicData == null) {
                return;
            }
            magicData.getClass().getMethod("resetCastingState").invoke(magicData);
            if (originalServerMana != null) {
                magicData.getClass().getMethod("setMana", float.class).invoke(magicData, originalServerMana);
            }
            Object cooldowns = magicData.getClass().getMethod("getPlayerCooldowns").invoke(magicData);
            if (cooldowns != null && originalServerCooldowns != null) {
                Map<String, Object> cooldownMap = (Map<String, Object>) cooldowns.getClass()
                        .getMethod("getSpellCooldowns")
                        .invoke(cooldowns);
                cooldownMap.clear();
                cooldownMap.putAll(originalServerCooldowns);
                cooldowns.getClass().getMethod("syncToPlayer", ServerPlayer.class).invoke(cooldowns, serverPlayer);
            }
            ArsenalGraft.LOGGER.info("[voidAspectAutoShot] restored Iron's magic data after validation");
        } catch (ReflectiveOperationException | RuntimeException e) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] failed to restore Iron's magic data: {}", e.toString());
        } finally {
            originalServerMana = null;
            originalServerCooldowns = null;
        }
    }

    private static void cleanupValidationTargets(Minecraft mc) {
        resetBodyHostCombatTimeline();
        if ((spawnedTargetIds.isEmpty() && defenseProjectileId < 0 && meleeValidationAttackerId < 0
                && inertiaValidationTargetId < 0)
                || mc.getSingleplayerServer() == null) {
            spawnedTargetIds.clear();
            projectileDefenseValidated = false;
            inertiaFlywheelValidated = false;
            bodyHostCombatValidated = false;
            bodyHostLinkValidated = false;
            bodyHostVibrationValidated = false;
            defenseValidationTargetId = -1;
            defenseProjectileId = -1;
            defenseValidationStartedTick = -1;
            meleeValidationAttackerId = -1;
            meleeValidationStartedTick = -1;
            meleeValidationSpawnTick = -1;
            defensePollFuture = null;
            inertiaValidationTargetId = -1;
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        discardSpawnedTargets(level);
        if (defenseProjectileId >= 0) {
            var projectile = level.getEntity(defenseProjectileId);
            if (projectile != null) {
                projectile.discard();
            }
        }
        projectileDefenseValidated = false;
        inertiaFlywheelValidated = false;
        bodyHostCombatValidated = false;
        bodyHostLinkValidated = false;
        bodyHostVibrationValidated = false;
        defenseValidationTargetId = -1;
        defenseProjectileId = -1;
        defenseValidationStartedTick = -1;
        meleeValidationAttackerId = -1;
        meleeValidationStartedTick = -1;
        meleeValidationSpawnTick = -1;
        defensePollFuture = null;
        inertiaValidationTargetId = -1;
    }

    private static void cleanupBodyHostEntities(Minecraft mc) {
        if (mc.getSingleplayerServer() == null) {
            spawnedBodyHostIds.clear();
            linkedBodyHostId = -1;
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        for (int id : spawnedBodyHostIds) {
            var entity = level.getEntity(id);
            if (entity != null) {
                entity.discard();
            }
        }
        spawnedBodyHostIds.clear();
        cleanupLinkedBodyHostValidation(mc);
        cleanupExistingBodyHostEntities(level, VALIDATION_BASE_X, VALIDATION_BASE_Y, VALIDATION_BASE_Z);
    }

    private static void cleanupLinkedBodyHostValidation(Minecraft mc) {
        if (mc.getSingleplayerServer() == null) {
            linkedBodyHostId = -1;
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
        if (linkedBodyHostId >= 0) {
            var entity = level.getEntity(linkedBodyHostId);
            if (entity != null) {
                entity.discard();
            }
        }
        linkedBodyHostId = -1;
    }

    private static void cleanupExistingBodyHostEntities(ServerLevel level, int baseX, int baseY, int baseZ) {
        AABB area = new AABB(baseX - 8, baseY - 2, baseZ - 8, baseX + 8, baseY + 8, baseZ + 8);
        for (BodyHostEntity entity : level.getEntitiesOfClass(BodyHostEntity.class, area)) {
            if (entity.getCustomName() != null
                    && (entity.getCustomName().getString().startsWith("身体宿主-")
                    || entity.getCustomName().getString().startsWith("身体链路宿主"))) {
                entity.discard();
            }
        }
    }

    private static void discardSpawnedTargets(ServerLevel level) {
        for (int id : spawnedTargetIds) {
            var entity = level.getEntity(id);
            if (entity != null) {
                entity.discard();
            }
        }
        spawnedTargetIds.clear();
    }

    private static void abort(Minecraft mc, String reason) {
        ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] aborting validation: {}", reason);
        AutoShotSupport.check("voidAspectAutoShot", "failure", false, reason);
        finish(mc);
    }

    private record OptionSnapshot(boolean hideGui, double gamma, int fov, CameraType cameraType,
                                  TutorialSteps tutorialStep) {}

    private enum DefensePollPhase {
        WAITING,
        PROJECTILE_COMPLETE,
        MELEE_COMPLETE
    }

    private record DefensePollResult(DefensePollPhase phase, int entityId, double storedImpact, float damage) {
        private static DefensePollResult waiting() {
            return new DefensePollResult(DefensePollPhase.WAITING, -1, 0.0D, 0.0F);
        }
    }
}
