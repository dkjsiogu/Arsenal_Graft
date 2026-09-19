package com.arsenalgraft.entity;

import com.arsenalgraft.realm.RealmGatePlacement;
import com.arsenalgraft.realm.RealmRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.Optional;
import java.util.UUID;

/** 私人界门的改造轮廓；真实门视图由可选透视门实现，缺少依赖时提供明确的交互入口。 */
public final class RealmGateEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(RealmGateEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> PROGRESS = SynchedEntityData.defineId(RealmGateEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> READY = SynchedEntityData.defineId(RealmGateEntity.class, EntityDataSerializers.BOOLEAN);

    public RealmGateEntity(EntityType<? extends RealmGateEntity> type, Level level) { super(type, level); noPhysics = true; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty()); builder.define(PROGRESS, 0); builder.define(READY, false);
    }

    public void configure(UUID owner, RealmGatePlacement at) {
        entityData.set(OWNER, Optional.of(owner));
        setPos(at.center().add(0, -2.5, 0)); setYRot(at.normal().toYRot());
    }
    public boolean visibleTo(UUID player) { return entityData.get(OWNER).filter(player::equals).isPresent(); }
    public int progress() { return entityData.get(PROGRESS); }
    public boolean ready() { return entityData.get(READY); }
    public void state(int progress, boolean ready) {
        entityData.set(PROGRESS, progress); entityData.set(READY, ready);
    }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(3, 1, 3); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 96 * 96; }
    @Override public boolean isPickable() { return true; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (!visibleTo(player.getUUID())) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer && ready())
            RealmRuntime.get(serverPlayer.server).gates().enter(serverPlayer, getUUID());
        return InteractionResult.sidedSuccess(level().isClientSide());
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
