package com.arsenalgraft.block;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.ClinicalSurgeryRitual;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.item.SealedGraftPodItem;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.progression.ArsenalProgression;
import com.arsenalgraft.rift.conquest.ConquestSacrifices;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** 临床手术台：持密封培养舱右键植入、持空舱或潜行空手右键挑选要拆的改造、空手右键进入工坊整备。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public class ClinicalSurgicalTableBlock extends Block implements EntityBlock {

    public static final int SURGERY_LINK_RADIUS = 8;
    private static final int SURGERY_LINK_VERTICAL = 4;
    private static final VoxelShape SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 12.0D, 16.0D);

    public ClinicalSurgicalTableBlock(Properties properties) {
        super(properties);
    }

    public static boolean hasNearbyTable(@Nullable Player player, int radius) {
        if (player == null) {
            return false;
        }
        Level level = player.level();
        BlockPos origin = player.blockPosition();
        int dy = Math.min(SURGERY_LINK_VERTICAL, radius);
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-radius, -dy, -radius),
                origin.offset(radius, dy, radius))) {
            if (level.getBlockState(pos).getBlock() instanceof ClinicalSurgicalTableBlock) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!(stack.getItem() instanceof SealedGraftPodItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide || !(player instanceof ServerPlayer serverPlayer)) {
            return ItemInteractionResult.SUCCESS;
        }
        ResourceLocation templateId = SealedGraftPodItem.templateId(stack);
        if (templateId == null) {
            openExtraction(serverPlayer);
            return ItemInteractionResult.CONSUME;
        }
        implantFromPod(serverPlayer, pos, stack, templateId);
        return ItemInteractionResult.CONSUME;
    }

    private static void implantFromPod(ServerPlayer player, BlockPos pos, ItemStack stack, ResourceLocation templateId) {
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            return;
        }
        if (!template.hasRequiredMods()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.requires_mods"));
            return;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.slotUsage(template.getSlotType()) >= data.effectiveSlotCapacity(template.getSlotType())) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.slot_full",
                    Component.translatable(template.getSlotType().getTranslationKey())));
            return;
        }
        InstalledModification installed = SealedGraftPodItem.hasInstance(stack)
                ? restoreFromPod(player, data, stack)
                : manufactureFromPod(player, stack, templateId);
        if (installed == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.install_failed"));
            return;
        }
        if (!player.isCreative() || !installed.worldPart().isEmpty()) {
            stack.shrink(1);
        }
        alignOnTable(player, pos);
        ClinicalSurgeryRitual.trigger(player, true);
        ArsenalProgression.recordSurgicalHub(player);
        com.arsenalgraft.rift.conquest.ConquestRuntime.sync(player);
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.implanted",
                template.getDisplayName()));
    }

    @Nullable
    private static InstalledModification restoreFromPod(ServerPlayer player, PlayerModificationData data, ItemStack stack) {
        InstalledModification carried = SealedGraftPodItem.instance(stack, player.registryAccess());
        if (carried == null || data.getOwnedModification(carried.getSlotId()) != null) {
            return null;
        }
        data.storeManufactured(carried);
        InstalledModification installed = ModificationRegistry.equipStored(player, carried.getSlotId());
        if (installed == null) {
            data.takeStored(carried.getSlotId());
            return null;
        }
        ConquestSacrifices.markInPod(player, carried, false);
        ArsenalProgression.recordInstallation(player, installed.getTemplate());
        return installed;
    }

    @Nullable
    private static InstalledModification manufactureFromPod(ServerPlayer player, ItemStack stack, ResourceLocation templateId) {
        int podLevel = SealedGraftPodItem.level(stack);
        InstalledModification installed = ModificationRegistry.grantModification(player, templateId);
        if (installed != null && podLevel > 1) {
            installed.setLevel(podLevel);
            installed.refreshLevelAttributes(player);
            com.arsenalgraft.combat.CombatSurvivalScaling.apply(player);
            com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "手术台培养舱植入");
        }
        return installed;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (level.isClientSide || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        ArsenalProgression.recordSurgicalHub(serverPlayer);
        if (player.isShiftKeyDown()) {
            openExtraction(serverPlayer);
            return InteractionResult.CONSUME;
        }
        BodySignalEventPacket.send(serverPlayer, BodySignalEventPacket.EventKind.CLINICAL_TABLE_OPEN, 0.0F);
        return InteractionResult.CONSUME;
    }

    /** 潜行右键手术台且主手为空/非方块/空培养舱时强制截获，避免被副手盾牌或火把吃掉交互。 */
    @SubscribeEvent
    public static void onSneakRightClickTable(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = event.getEntity();
        if (player.isSpectator() || !player.isShiftKeyDown()) return;
        Level level = event.getLevel();
        if (!(level.getBlockState(event.getPos()).getBlock() instanceof ClinicalSurgicalTableBlock)) return;
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean isOffhandFilledPod = off.getItem() instanceof SealedGraftPodItem && !isEmptyPod(off);
        if (main.isEmpty() && isOffhandFilledPod) {
            return;
        }
        boolean isEmptyPod = isEmptyPod(main);
        boolean isFilledPod = main.getItem() instanceof SealedGraftPodItem && !isEmptyPod;
        if (isFilledPod || (!main.isEmpty() && !isEmptyPod && main.getItem() instanceof BlockItem)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            ArsenalProgression.recordSurgicalHub(serverPlayer);
            openExtraction(serverPlayer);
        }
    }

    private static boolean hasRemovableModification(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getAllModifications().stream().anyMatch(mod -> !mod.isAssimilated());
    }

    private static void openExtraction(ServerPlayer player) {
        if (!hasRemovableModification(player)) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.surgery.empty_pod_hint"), true);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.empty_pod_hint"));
            BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.CLINICAL_TABLE_OPEN, 0.0F);
            return;
        }
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.choose_extraction"));
        BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.CLINICAL_TABLE_EXTRACT, 0.0F);
    }

    /** 把玩家指定的那一件搬进一枚空培养舱;空舱优先取手上的。 */
    public static boolean extractToPod(ServerPlayer player, UUID instanceId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification target = data.getModification(instanceId);
        if (target == null || target.isAssimilated()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.nothing_to_extract"));
            return false;
        }
        ItemStack pod = findEmptyPod(player);
        if (pod.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.need_empty_pod"));
            return false;
        }
        if (!data.canUninstallModification(instanceId)) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.uninstall_blocked_by_capacity"));
            return false;
        }
        if (!ModificationRegistry.removeModification(player, target.getId())) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.uninstall_failed"));
            return false;
        }
        InstalledModification carried = data.takeStored(instanceId);
        if (carried == null) {
            return false;
        }
        SealedGraftPodItem.writeInstance(pod, carried, player.registryAccess());
        ConquestSacrifices.markInPod(player, carried, true);
        com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "手术台拆入培养舱");
        ClinicalSurgeryRitual.trigger(player, false);
        ArsenalProgression.recordSurgicalHub(player);
        ModificationTemplate template = carried.getTemplate();
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.extracted",
                template != null ? template.getDisplayName() : Component.literal(carried.getTemplateId().toString())));
        return true;
    }

    public static ItemStack findEmptyPod(Player player) {
        for (ItemStack held : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            if (isEmptyPod(held)) return held;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (isEmptyPod(stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean isEmptyPod(ItemStack stack) {
        return stack.getItem() instanceof SealedGraftPodItem && !SealedGraftPodItem.isFilled(stack);
    }

    private static void alignOnTable(ServerPlayer player, BlockPos pos) {
        Level level = player.level();
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                || !level.getBlockState(pos.above(2)).getCollisionShape(level, pos.above(2)).isEmpty()) {
            return;
        }
        player.teleportTo(pos.getX() + 0.5D, pos.getY() + 0.78D, pos.getZ() + 0.5D);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ClinicalSurgicalTableBlockEntity(pos, state);
    }
}
