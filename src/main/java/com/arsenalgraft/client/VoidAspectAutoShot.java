package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.combat.BodyThreatPredictionHandler;
import com.arsenalgraft.combat.CombatIntelligenceController;
import com.arsenalgraft.combat.MagicTargetingController;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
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

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class VoidAspectAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.voidAspectAutoShot");
    private static final ResourceLocation TARGET =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_aspect");
    private static final ResourceLocation ECHO_CHAMBER =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "hex_core_echo_chamber");
    private static final ResourceLocation MAGIC_TARGETING =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_targeting_circuit");
    private static final ResourceLocation SHIELD_ARM =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "shield_arm");
    private static final ResourceLocation KINETIC_RESERVOIR =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "kinetic_reservoir");
    private static final ResourceLocation MECHANICAL_ARM =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "mechanical_arm");
    private static final ResourceLocation COMBAT_INTELLIGENCE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "combat_intelligence");
    private static final String QUICK_PLAY_WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "");
    private static final int VALIDATION_BASE_X = 8;
    private static final int VALIDATION_BASE_Y = 96;
    private static final int VALIDATION_BASE_Z = 8;
    private static final float VALIDATION_BODY_YAW = 210.0f;
    private static final float VALIDATION_PITCH = 10.0f;
    private static final int MELEE_VALIDATION_SPAWN_DELAY_TICKS = 12;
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
    private static final List<UUID> clientDefenseSlotIds = new ArrayList<>();
    private static final List<UUID> serverDefenseSlotIds = new ArrayList<>();
    private static List<ItemStack> clientInventorySnapshot = null;
    private static List<ItemStack> serverInventorySnapshot = null;
    private static final List<Integer> spawnedTargetIds = new ArrayList<>();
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
    private static boolean projectileDefenseValidated = false;
    private static int defenseValidationTargetId = -1;
    private static int defenseProjectileId = -1;
    private static int defenseValidationStartedTick = -1;
    private static int meleeValidationAttackerId = -1;
    private static int meleeValidationStartedTick = -1;
    private static int meleeValidationSpawnTick = -1;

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
                ensurePreviewVoidAspect(mc);
                ensurePreviewEchoChamber(mc);
                ensurePreviewMagicTargeting(mc);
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
                targetingPitchBefore = mc.player.getXRot();
                targetingYawBefore = mc.player.getYRot();
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] sending real magic targeting hold packet for validation");
                PacketDistributor.sendToServer(MagicTargetingPacket.create(-1, true, true, false));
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
            if (ticks == 180) {
                PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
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
            if (ticks == 232) {
                selectValidationHost(mc);
            }
            if (ticks == 236) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.HOSTS);
            }
            if (ticks == 276) {
                grab(mc, "void_aspect_hosts");
            }
            if (ticks == 286) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.MECHANICAL);
            }
            if (ticks == 326) {
                grab(mc, "void_aspect_mechanical");
            }
            if (ticks == 336) {
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.MAGIC);
            }
            if (ticks == 376) {
                grab(mc, "void_aspect_magic");
            }
            if (ticks == 386) {
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.CATALOG);
            }
            if (ticks == 426) {
                grab(mc, "void_aspect_catalog");
            }
            if (ticks == 436) {
                openVoidAspectConfig(mc);
            }
            if (ticks == 550) {
                grab(mc, "void_aspect_config");
            }
            if (ticks >= 558 && ticks <= 566) {
                driveInertiaValidationMotion(mc, ticks - 558);
            }
            if (ticks == 567) {
                grab(mc, "void_aspect_inertia_turn");
            }
            if (ticks == 574) {
                finish(mc);
            }
            if (ticks > 620) {
                ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] timed out");
                finish(mc);
            }
        } catch (RuntimeException e) {
            abort(mc, e.getMessage());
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
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] world '{}' does not exist", QUICK_PLAY_WORLD);
            finish(mc);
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

    private static void ensurePreviewDefenseChain(Minecraft mc) {
        if (mc.player != null) {
            installDefenseModification(mc.player, SHIELD_ARM, "client shield arm", clientDefenseSlotIds);
            installDefenseModification(mc.player, KINETIC_RESERVOIR, "client kinetic reservoir", clientDefenseSlotIds);
            installDefenseModification(mc.player, MECHANICAL_ARM, "client mechanical arm", clientDefenseSlotIds);
            installDefenseModification(mc.player, COMBAT_INTELLIGENCE, "client combat intelligence", clientDefenseSlotIds);
            seedTemporaryMechanicalWeapon(mc.player, clientDefenseSlotIds, "client");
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
        seedTemporaryMechanicalWeapon(serverPlayer, serverDefenseSlotIds, "server");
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

    private static void seedTemporaryMechanicalWeapon(Player player, List<UUID> installedSlots, String side) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (UUID slotId : installedSlots) {
            InstalledModification modification = data.getModification(slotId);
            if (modification == null || !MECHANICAL_ARM.equals(modification.getTemplateId())) {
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
        double[] lateralOffsets = {0.0, 0.24, 0.54, 0.86, 1.04, 0.88, 0.58, 0.30, 0.10};
        float[] yawOffsets = {0.0f, 10.0f, 26.0f, 42.0f, 28.0f, 12.0f, -4.0f, -12.0f, -6.0f};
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
        ServerPlayer serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (serverPlayer == null) {
            return;
        }
        if (projectileDefenseValidated) {
            pollMeleeSignalValidation(mc, serverPlayer);
            return;
        }
        if (!BodyThreatPredictionHandler.wasPredictedProjectile(serverPlayer, defenseProjectileId)) {
            if (defenseValidationStartedTick >= 0 && ticks - defenseValidationStartedTick > 24) {
                throw new IllegalStateException("[voidAspectAutoShot] 盾臂预判验收失败: projectile="
                        + defenseProjectileId + " 未被预判扫描器处理");
            }
            return;
        }

        double storedImpact = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedImpact <= 0.0) {
            throw new IllegalStateException("[voidAspectAutoShot] 盾臂/蓄压器预判验收失败: 未产生 stored_impact");
        }
        LivingEntity target = null;
        if (defenseValidationTargetId >= 0) {
            var entity = serverPlayer.serverLevel().getEntity(defenseValidationTargetId);
            if (entity instanceof LivingEntity living && living.isAlive()) {
                target = living;
            }
        }
        if (target == null) {
            throw new IllegalStateException("[voidAspectAutoShot] 机械臂验收失败: 蓄压目标丢失");
        }

        float healthBefore = target.getHealth();
        CombatIntelligenceController.handlePrimaryAttack(serverPlayer, target);
        double storedAfterAttack = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedAfterAttack > 0.0) {
            throw new IllegalStateException("[voidAspectAutoShot] 机械臂验收失败: stored_impact 未被消费");
        }
        float damage = Math.max(0.0F, healthBefore - target.getHealth());
        if (damage <= 0.0F) {
            throw new IllegalStateException("[voidAspectAutoShot] 机械臂验收失败: 蓄压攻击未造成伤害");
        }

        projectileDefenseValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified predicted projectile shield/kinetic/mechanical chain "
                + "projectile={} storedImpact={} damage={}", defenseProjectileId, storedImpact, damage);
        meleeValidationSpawnTick = ticks + MELEE_VALIDATION_SPAWN_DELAY_TICKS;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] scheduled predicted melee validation at tick {}",
                meleeValidationSpawnTick);
    }

    private static void startMeleeSignalValidation(Minecraft mc, ServerPlayer serverPlayer) {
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
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] spawned predicted melee validation attacker {}",
                meleeValidationAttackerId);
    }

    private static void pollMeleeSignalValidation(Minecraft mc, ServerPlayer serverPlayer) {
        if (meleeValidationAttackerId < 0) {
            if (meleeValidationSpawnTick >= 0 && ticks >= meleeValidationSpawnTick) {
                startMeleeSignalValidation(mc, serverPlayer);
            }
            return;
        }
        if (!BodyThreatPredictionHandler.wasPredictedAttack(serverPlayer, meleeValidationAttackerId)) {
            if (meleeValidationStartedTick >= 0 && ticks - meleeValidationStartedTick > 24) {
                throw new IllegalStateException("[voidAspectAutoShot] 盾臂近战预判验收失败: attacker="
                        + meleeValidationAttackerId + " 未被预判扫描器处理");
            }
            return;
        }

        double storedImpact = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedImpact <= 0.0) {
            throw new IllegalStateException("[voidAspectAutoShot] 盾臂近战预判验收失败: 未产生 stored_impact");
        }
        var entity = serverPlayer.serverLevel().getEntity(meleeValidationAttackerId);
        if (!(entity instanceof LivingEntity attacker) || !attacker.isAlive()) {
            throw new IllegalStateException("[voidAspectAutoShot] 盾臂近战预判验收失败: 攻击者丢失");
        }

        float healthBefore = attacker.getHealth();
        CombatIntelligenceController.handlePrimaryAttack(serverPlayer, attacker);
        double storedAfterAttack = PlayerBodySignalRuntime.network(serverPlayer)
                .read(BodySignal.STORED_IMPACT)
                .map(value -> value.strength())
                .orElse(0.0);
        if (storedAfterAttack > 0.0) {
            throw new IllegalStateException("[voidAspectAutoShot] 近战预判机械臂验收失败: stored_impact 未被消费");
        }
        float damage = Math.max(0.0F, healthBefore - attacker.getHealth());
        if (damage <= 0.0F) {
            throw new IllegalStateException("[voidAspectAutoShot] 近战预判机械臂验收失败: 蓄压攻击未造成伤害");
        }

        defenseSignalValidated = true;
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] verified predicted melee shield/kinetic/mechanical chain "
                + "attacker={} storedImpact={} damage={}", meleeValidationAttackerId, storedImpact, damage);
        attacker.discard();
        spawnedTargetIds.remove(Integer.valueOf(meleeValidationAttackerId));
        meleeValidationAttackerId = -1;
        meleeValidationStartedTick = -1;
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
        spawnValidationTarget(level, baseX + 2.5, baseY, baseZ - 3.5, "灵视目标一");
        spawnValidationTarget(level, baseX - 2.5, baseY, baseZ - 2.5, "灵视目标二");
        spawnValidationTarget(level, baseX + 0.5, baseY, baseZ - 4.5, "灵视目标三");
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
            uninstallTemporarySlots(mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA),
                    clientDefenseSlotIds);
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
        uninstallTemporarySlots(serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA),
                serverDefenseSlotIds);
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
        if ((spawnedTargetIds.isEmpty() && defenseProjectileId < 0 && meleeValidationAttackerId < 0)
                || mc.getSingleplayerServer() == null) {
            spawnedTargetIds.clear();
            projectileDefenseValidated = false;
            defenseValidationTargetId = -1;
            defenseProjectileId = -1;
            defenseValidationStartedTick = -1;
            meleeValidationAttackerId = -1;
            meleeValidationStartedTick = -1;
            meleeValidationSpawnTick = -1;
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
        defenseValidationTargetId = -1;
        defenseProjectileId = -1;
        defenseValidationStartedTick = -1;
        meleeValidationAttackerId = -1;
        meleeValidationStartedTick = -1;
        meleeValidationSpawnTick = -1;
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
        finish(mc);
    }

    private record OptionSnapshot(boolean hideGui, double gamma, int fov, CameraType cameraType,
                                  TutorialSteps tutorialStep) {}
}
