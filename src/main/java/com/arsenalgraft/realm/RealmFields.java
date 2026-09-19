package com.arsenalgraft.realm;

import com.arsenalgraft.body.genetic.GeneticMovement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** 家园的局部重力与定向流；离开区域后只清除本系统自己的属性来源。 */
public final class RealmFields {
    public static final ResourceLocation GRAVITY = ResourceLocation.parse("arsenalgraft:realm_gravity");
    public static final ResourceLocation JUMP = ResourceLocation.parse("arsenalgraft:realm_jump");

    private RealmFields() {}

    public record Field(BlockPos anchor, String mode, Direction direction) {
        public Field {
            anchor = anchor.immutable();
            if (!java.util.Set.of("light", "heavy", "flow").contains(mode) || direction == null || direction.getAxis().isVertical())
                throw new IllegalArgumentException("无效的家园移动区域");
        }
        public boolean contains(BlockPos pos) {
            return pos.getX() >= anchor.getX() && pos.getX() < anchor.getX() + 16
                    && pos.getZ() >= anchor.getZ() && pos.getZ() < anchor.getZ() + 16
                    && pos.getY() >= anchor.getY() + 3 && pos.getY() < anchor.getY() + 35;
        }
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag(); tag.putLong("Anchor", anchor.asLong());
            tag.putString("Mode", mode); tag.putString("Direction", direction.getName()); return tag;
        }
        public static Field load(CompoundTag tag) {
            return new Field(BlockPos.of(tag.getLong("Anchor")), tag.getString("Mode"), Direction.byName(tag.getString("Direction")));
        }
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            RealmRecord record = RealmSavedData.get(server).get(player.level().dimension().location());
            Field field = record == null || !player.isAlive() || player.isSpectator() ? null : record.field(player.blockPosition());
            String mode = field == null ? "" : field.mode();
            GeneticMovement.update(player.getAttribute(Attributes.GRAVITY), GRAVITY,
                    mode.equals("light") ? -0.65 : mode.equals("heavy") ? 1.25 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            GeneticMovement.update(player.getAttribute(Attributes.JUMP_STRENGTH), JUMP,
                    mode.equals("heavy") ? -0.2 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            if (mode.equals("flow") && server.getTickCount() % 4 == 0 && !player.isPassenger() && !player.getAbilities().flying) {
                Vec3 direction = Vec3.atLowerCornerOf(field.direction().getNormal());
                Vec3 current = player.getDeltaMovement();
                double impulse = Math.max(0, Math.min(0.055, 0.28 - current.dot(direction)));
                if (impulse > 0) {
                    player.setDeltaMovement(current.add(direction.scale(impulse)));
                    player.connection.send(new ClientboundSetEntityMotionPacket(player));
                }
            }
            if (field != null && server.getTickCount() % 20 == 0) outline(player, field.anchor(), 0.25);
        }
    }

    static void outline(ServerPlayer player, BlockPos anchor, double height) {
        var level = player.serverLevel();
        for (int offset = 0; offset <= 16; offset += 4) {
            for (int side : new int[]{0, 16}) {
                level.sendParticles(player, ParticleTypes.END_ROD, false, anchor.getX() + offset, anchor.getY() + 3 + height,
                        anchor.getZ() + side, 1, 0, 0, 0, 0);
                if (offset > 0 && offset < 16) level.sendParticles(player, ParticleTypes.END_ROD, false, anchor.getX() + side,
                        anchor.getY() + 3 + height, anchor.getZ() + offset, 1, 0, 0, 0, 0);
            }
        }
    }
}
