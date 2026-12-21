package com.arsenalgraft.block;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.network.OpenHostConfigPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * 裂隙宿主部署点:宿主的生存入口。
 *
 * <p>右键手持宿主适配器(或宿主生成蛋)→ 在部署点上生成对应宿主并消耗道具;
 * 空手/手持其他物品右键 → 打开附近宿主的配置界面(装/拆改造)。
 *
 * <p>它是「宿主获得 → 宿主装备 → 宿主接入镇守链路」这条生存链的锚点:
 * 部署点本身也负责把宿主计入据点的 {@code hostCapacity}(见 RiftRitualStructure)。
 */
public class RiftHostDeploymentNodeBlock extends Block {

    private static final VoxelShape SHAPE = Block.box(0.5D, 0.0D, 0.5D, 15.5D, 12.0D, 15.5D);

    protected RiftHostDeploymentNodeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (trySpawnHostFromHand(serverPlayer, level, pos)) {
                return InteractionResult.sidedSuccess(false);
            }
            // 空手/非宿主道具 → 打开终端宿主标签(客户端随后请求刷新宿主列表)。
            PacketDistributor.sendToPlayer(serverPlayer, new OpenHostConfigPacket());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 手持宿主适配器/生成蛋时生成宿主、绑定控制权并消耗一个;否则返回 false。 */
    public static boolean trySpawnHostFromHand(ServerPlayer player, Level level, BlockPos pos) {
        ItemStack stack = player.getMainHandItem();
        BodyHostEntitySpec spec = specForItem(stack);
        if (spec == null || !(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        BodyHostEntity host = ArsenalEntityTypes.type(spec).get().create(serverLevel);
        if (host == null) {
            return false;
        }
        BlockPos spawnBlock = pos.above();
        if (!serverLevel.getBlockState(spawnBlock).getCollisionShape(serverLevel, spawnBlock).isEmpty()) {
            spawnBlock = spawnBlock.above();
        }
        double x = spawnBlock.getX() + 0.5D;
        double z = spawnBlock.getZ() + 0.5D;
        float yaw = yawToward(x, z, player.getX(), player.getZ());
        host.moveTo(x, spawnBlock.getY(), z, yaw, 0.0F);
        host.setYBodyRot(yaw);
        host.setYHeadRot(yaw);
        host.setPersistenceRequired();
        host.claimControl(player.getUUID());
        if (!serverLevel.addFreshEntity(host)) {
            return false;
        }
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        ArsenalGraft.LOGGER.info("[riftHostNode] spawned host type={} at {} by {}", spec.entityId(), pos,
                player.getGameProfile().getName());
        return true;
    }

    /** 适配器 item → 宿主 spec;宿主生成蛋 → 宿主 spec;其他返回 null。 */
    @Nullable
    public static BodyHostEntitySpec specForItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Item item = stack.getItem();
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            if (item == ArsenalGraft.MAGIC_GOLEM_ADAPTER.get() && spec == BodyHostEntitySpec.MAGIC_GOLEM
                    || item == ArsenalGraft.MECHANICAL_AUTOMATON_ADAPTER.get()
                    && spec == BodyHostEntitySpec.MECHANICAL_AUTOMATON
                    || item == ArsenalGraft.FLESH_GOLEM_ADAPTER.get() && spec == BodyHostEntitySpec.FLESH_GOLEM) {
                return spec;
            }
        }
        if (item instanceof SpawnEggItem egg) {
            EntityType<?> type = egg.getType(stack);
            for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
                if (type == ArsenalEntityTypes.type(spec).get()) {
                    return spec;
                }
            }
        }
        return null;
    }

    private static float yawToward(double x, double z, double targetX, double targetZ) {
        double dx = targetX - x;
        double dz = targetZ - z;
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
    }
}
