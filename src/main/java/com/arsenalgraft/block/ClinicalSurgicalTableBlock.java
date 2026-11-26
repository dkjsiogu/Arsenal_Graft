package com.arsenalgraft.block;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.ClinicalSurgeryRitual;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.item.SealedGraftPodItem;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.progression.ArsenalProgression;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 临床手术台：持密封培养舱右键植入、潜行空手右键拆卸回收培养舱、空手右键进入工坊整备。 */
public class ClinicalSurgicalTableBlock extends Block implements EntityBlock {

    private static final VoxelShape SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 12.0D, 16.0D);

    public ClinicalSurgicalTableBlock(Properties properties) {
        super(properties);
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
            extractIntoHeldPod(serverPlayer, pos, stack);
            return ItemInteractionResult.CONSUME;
        }
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            return ItemInteractionResult.CONSUME;
        }
        PlayerModificationData data = serverPlayer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.slotUsage(template.getSlotType()) >= data.effectiveSlotCapacity(template.getSlotType())) {
            serverPlayer.sendSystemMessage(Component.translatable("message.arsenalgraft.slot_full",
                    Component.translatable(template.getSlotType().getTranslationKey())));
            return ItemInteractionResult.CONSUME;
        }
        int podLevel = SealedGraftPodItem.level(stack);
        InstalledModification installed = ModificationRegistry.grantModification(serverPlayer, templateId);
        if (installed == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.arsenalgraft.install_failed"));
            return ItemInteractionResult.CONSUME;
        }
        if (podLevel > 1) {
            installed.setLevel(podLevel);
            com.arsenalgraft.combat.CombatSurvivalScaling.apply(serverPlayer);
            com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(serverPlayer, "手术台培养舱植入");
        }
        if (!serverPlayer.isCreative()) {
            stack.shrink(1);
        }
        alignOnTable(serverPlayer, pos);
        ClinicalSurgeryRitual.trigger(serverPlayer, true);
        ArsenalProgression.recordSurgicalHub(serverPlayer);
        serverPlayer.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.implanted",
                template.getDisplayName()));
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (level.isClientSide || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        ArsenalProgression.recordSurgicalHub(serverPlayer);
        if (player.isShiftKeyDown()) {
            extractLatestToPod(serverPlayer, pos);
            return InteractionResult.CONSUME;
        }
        BodySignalEventPacket.send(serverPlayer, BodySignalEventPacket.EventKind.CLINICAL_TABLE_OPEN, 0.0F);
        return InteractionResult.CONSUME;
    }

    private record Extracted(ResourceLocation templateId, int level, Component name) {}

    @Nullable
    private static Extracted extractLatest(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        List<InstalledModification> removable = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isAssimilated() && data.canUninstallModification(mod.getSlotId())) {
                removable.add(mod);
            }
        }
        if (removable.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.nothing_to_extract"));
            return null;
        }
        InstalledModification target = removable.getLast();
        ResourceLocation templateId = target.getTemplateId();
        int level = target.getLevel();
        if (!ModificationRegistry.removeModification(player, target.getId())) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.uninstall_failed"));
            return null;
        }
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        Component name = template != null ? template.getDisplayName() : Component.literal(templateId.toString());
        return new Extracted(templateId, level, name);
    }

    private static void finishExtraction(ServerPlayer player, BlockPos tablePos, Extracted extracted) {
        alignOnTable(player, tablePos);
        ClinicalSurgeryRitual.trigger(player, false);
        ArsenalProgression.recordSurgicalHub(player);
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.extracted", extracted.name()));
    }

    private static void extractIntoHeldPod(ServerPlayer player, BlockPos tablePos, ItemStack emptyPod) {
        Extracted extracted = extractLatest(player);
        if (extracted == null) return;
        SealedGraftPodItem.writePodData(emptyPod, extracted.templateId(), extracted.level());
        finishExtraction(player, tablePos, extracted);
    }

    private static void extractLatestToPod(ServerPlayer player, BlockPos tablePos) {
        Extracted extracted = extractLatest(player);
        if (extracted == null) return;
        ItemStack pod = SealedGraftPodItem.create(extracted.templateId(), extracted.level());
        if (!player.getInventory().add(pod)) {
            player.drop(pod, false);
        }
        finishExtraction(player, tablePos, extracted);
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
