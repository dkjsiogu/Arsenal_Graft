package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.combat.MagicTargetingController;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.network.MagicTargetingPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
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
    private static final String QUICK_PLAY_WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "");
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
            if (ticks < 60) {
                setClientValidationView(mc);
            }
            ticks++;
            if (ticks == 5) {
                ensurePreviewVoidAspect(mc);
                ensurePreviewEchoChamber(mc);
                ensurePreviewMagicTargeting(mc);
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
            if (ticks == 55) {
                grab(mc, "void_aspect_back");
            }
            if (ticks == 64) {
                targetingPitchBefore = mc.player.getXRot();
                targetingYawBefore = mc.player.getYRot();
                ArsenalGraft.LOGGER.info("[voidAspectAutoShot] sending real magic targeting hold packet for validation");
                PacketDistributor.sendToServer(MagicTargetingPacket.create(-1, true, true, false));
            }
            if (ticks == 76) {
                grab(mc, "void_aspect_targeting");
            }
            if (ticks == 80) {
                assertViewUnchanged(mc);
            }
            if (ticks == 84) {
                PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
            }
            if (ticks == 90) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.options.fov().set(70);
            }
            if (ticks == 100) {
                mc.options.hideGui = false;
            }
            if (ticks == 118) {
                grab(mc, "void_aspect_first_person");
            }
            if (ticks == 138) {
                mc.options.hideGui = false;
                ArsenalTerminalScreen.open(ArsenalTerminalScreen.Tab.MAGIC);
            }
            if (ticks == 178) {
                grab(mc, "void_aspect_magic");
            }
            if (ticks == 188) {
                openVoidAspectConfig(mc);
            }
            if (ticks == 228) {
                grab(mc, "void_aspect_config");
                finish(mc);
            }
            if (ticks > 260) {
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
        mc.player.setXRot(10.0f);
        mc.player.setYRot(210.0f);
        mc.player.yBodyRot = 210.0f;
        mc.player.yHeadRot = 210.0f;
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

    private static void openVoidAspectConfig(Minecraft mc) {
        InstalledModification target = findTarget(mc);
        if (target == null) {
            ArsenalGraft.LOGGER.warn("[voidAspectAutoShot] cannot open config; preview void aspect missing");
            return;
        }
        PacketDistributor.sendToServer(new OpenModificationConfigPacket(target.getId()));
        ArsenalGraft.LOGGER.info("[voidAspectAutoShot] requested void aspect config screen");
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
        int baseX = 8;
        int baseY = 96;
        int baseZ = 8;
        cleanupExistingValidationTargets(overworld, baseX, baseY, baseZ);
        for (int x = -4; x <= 4; x++) {
            for (int z = -6; z <= 4; z++) {
                overworld.setBlockAndUpdate(new BlockPos(baseX + x, baseY - 1, baseZ + z), Blocks.SMOOTH_STONE.defaultBlockState());
                for (int y = 0; y <= 5; y++) {
                    overworld.setBlockAndUpdate(new BlockPos(baseX + x, baseY + y, baseZ + z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        serverPlayer.teleportTo(overworld, baseX + 0.5, baseY, baseZ + 0.5, 210.0f, 10.0f);
        prepareServerMagicState(serverPlayer);
        spawnValidationTargets(overworld, baseX, baseY, baseZ);
        mc.player.setPos(baseX + 0.5, baseY, baseZ + 0.5);
        mc.player.setYRot(210.0f);
        mc.player.setXRot(10.0f);
        mc.player.yBodyRot = 210.0f;
        mc.player.yHeadRot = 210.0f;
    }

    private static void cleanupExistingValidationTargets(ServerLevel level, int baseX, int baseY, int baseZ) {
        AABB area = new AABB(baseX - 8, baseY - 2, baseZ - 8, baseX + 8, baseY + 8, baseZ + 8);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area)) {
            if (mob.getCustomName() != null && mob.getCustomName().getString().startsWith("灵视目标")) {
                mob.discard();
            }
        }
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

    private static void spawnValidationTarget(ServerLevel level, double x, double y, double z, String name) {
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
        PacketDistributor.sendToPlayer(serverPlayer, SyncModificationDataPacket.fromPlayer(serverPlayer));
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
        if (spawnedTargetIds.isEmpty() || mc.getSingleplayerServer() == null) {
            spawnedTargetIds.clear();
            return;
        }
        ServerLevel level = mc.getSingleplayerServer().overworld();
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
