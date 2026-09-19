package com.arsenalgraft.magic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyCastEvents;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import com.arsenalgraft.network.ArcaneStatePacket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 服务端独占法术与投影的活动记录，所有施法直接消费本体魔能及原实例恢复期。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ArcaneRuntime {
    private static final Map<UUID, ArcaneIncarnationEntity> PROJECTIONS = new HashMap<>();
    private static final Map<UUID, Set<ArcaneSpellEntity>> SPELLS = new HashMap<>();

    private ArcaneRuntime() {}

    public record Aim(Vec3 position, LivingEntity target) {}

    public static boolean castSelected(ServerPlayer player) {
        var selection = ArcaneArts.selected(player);
        if (selection == null || selection.entry() == null) return false;
        var entry = selection.entry();
        if (!player.isAlive() || player.isSpectator()) return true;
        if (entry.art().kind() == ArcaneArtComponent.Kind.INCARNATION && projection(player.getUUID()) != null) {
            projection(player.getUUID()).command(ArcaneIncarnationEntity.Command.RETURN, player.blockPosition(), null);
            return true;
        }
        if (!entry.art().ready()) { message(player, "message.arsenalgraft.arcane.recovering"); return true; }
        if (ArcaneEnergy.current(player) < entry.art().mana()) { message(player, "message.arsenalgraft.arcane.no_energy"); return true; }
        boolean success = entry.art().kind() == ArcaneArtComponent.Kind.INCARNATION
                ? summon(player, entry) : cast(player, player, entry, aim(player, 40 + entry.level() * 4), false);
        if (!success) message(player, "message.arsenalgraft.arcane.no_space");
        return true;
    }

    public static boolean cast(ServerPlayer owner, LivingEntity caster, ArcaneArts.Entry entry, Aim aim, boolean projected) {
        if (!entry.art().ready() || owner.isSpectator() || !owner.isAlive() || owner.level() != caster.level()) return false;
        boolean lance = entry.art().kind() == ArcaneArtComponent.Kind.INCARNATION;
        float cost = lance ? 12 : entry.art().mana();
        if (ArcaneEnergy.current(owner) < cost || activeSpells(owner.getUUID()) >= 6) return false;
        var spellKind = lance ? ArcaneSpellEntity.Spell.LANCE : entry.art().kind() == ArcaneArtComponent.Kind.CATACLYSM
                ? ArcaneSpellEntity.Spell.CATACLYSM : ArcaneSpellEntity.Spell.GRAVITY;
        if (SPELLS.getOrDefault(owner.getUUID(), Set.of()).stream().anyMatch(spell -> !spell.isRemoved()
                && spell.sourceId().equals(entry.modification().getSlotId()))) return false;
        if (!owner.serverLevel().hasChunkAt(BlockPos.containing(aim.position()))
                || caster.getEyePosition().distanceToSqr(aim.position()) > 64 * 64) return false;
        ArcaneSpellEntity spell = new ArcaneSpellEntity(ArsenalEntityTypes.ARCANE_SPELL.get(), owner.level());
        spell.configure(owner, caster, entry.modification().getSlotId(), spellKind, aim.position(),
                aim.target(), entry.level(), entry.damage(), !projected || caster instanceof ArcaneIncarnationEntity projection
                        && projection.command() == ArcaneIncarnationEntity.Command.FOCUS);
        if (!owner.serverLevel().addFreshEntity(spell)) return false;
        SPELLS.computeIfAbsent(owner.getUUID(), id -> new HashSet<>()).add(spell);
        ArcaneEnergy.consume(owner, cost);
        entry.art().spend(lance ? 32 : entry.art().recovery());
        PacketDistributor.sendToPlayer(owner, ArcaneStatePacket.from(owner));
        if (caster instanceof ArcaneIncarnationEntity projection) projection.beginCast(spellKind.windup());
        signal(owner, aim.target());
        owner.serverLevel().playSound(null, caster.blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK,
                SoundSource.PLAYERS, 0.8f, spellKind == ArcaneSpellEntity.Spell.GRAVITY ? 0.65f : 1.15f);
        return true;
    }

    private static boolean summon(ServerPlayer owner, ArcaneArts.Entry entry) {
        if (projection(owner.getUUID()) != null) return false;
        var projection = new ArcaneIncarnationEntity(ArsenalEntityTypes.ARCANE_INCARNATION.get(), owner.level());
        projection.bind(owner, entry.modification().getSlotId(), entry.level());
        Vec3 forward = Vec3.directionFromRotation(0, owner.getYRot());
        boolean space = false;
        for (Vec3 offset : List.of(forward.scale(2), new Vec3(-forward.z, 0, forward.x).scale(2), forward.scale(-2))) {
            projection.setPos(owner.position().add(offset));
            if (owner.serverLevel().hasChunkAt(projection.blockPosition()) && owner.level().noCollision(projection)) {
                space = true; break;
            }
        }
        if (!space || !owner.serverLevel().addFreshEntity(projection)) return false;
        PROJECTIONS.put(owner.getUUID(), projection);
        ArcaneEnergy.consume(owner, entry.art().mana());
        entry.art().spend(entry.art().recovery());
        PacketDistributor.sendToPlayer(owner, ArcaneStatePacket.from(owner));
        signal(owner, null);
        owner.serverLevel().sendParticles(ParticleTypes.END_ROD, projection.getX(), projection.getY() + 1,
                projection.getZ(), 30, 0.4, 0.8, 0.4, 0.02);
        owner.serverLevel().playSound(null, projection.blockPosition(), SoundEvents.ILLUSIONER_PREPARE_MIRROR,
                SoundSource.PLAYERS, 1, 1.25f);
        return true;
    }

    public static Aim aim(ServerPlayer player, double distance) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(distance));
        var block = player.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        end = block.getLocation();
        double nearest = start.distanceToSqr(end);
        LivingEntity selected = null;
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(start, end).inflate(0.3), entity -> entity != player && entity.isAlive() && entity.isPickable())) {
            var hit = target.getBoundingBox().inflate(0.15).clip(start, end);
            if (hit.isPresent() && start.distanceToSqr(hit.get()) < nearest) {
                nearest = start.distanceToSqr(hit.get()); selected = target;
            }
        }
        if (selected != null) return new Aim(selected.position().add(0, 0.15, 0),
                RangedWeaponRuntime.canDamage(player, selected, true, true) ? selected : null);
        return new Aim(block.getType() == HitResult.Type.MISS ? end
                : end.add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(0.12)), null);
    }

    public static boolean clearLine(Entity caster, Vec3 from, Vec3 to) {
        return caster.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster)).getType() == HitResult.Type.MISS;
    }

    private static void signal(ServerPlayer owner, LivingEntity target) {
        PlayerBodySignalRuntime.refreshInstalledLoad(owner);
        var context = BodyTickPipeline.contextFor(owner);
        var cast = BodyCastEvents.begin(context, 1, target == null ? null : PlayerBodySignalRuntime.subject(target));
        BodyCastEvents.resolve(context, cast, 1);
    }

    public static ArcaneIncarnationEntity projection(UUID owner) {
        var projection = PROJECTIONS.get(owner);
        return projection == null || projection.isRemoved() || !projection.isAlive() ? null : projection;
    }

    public static int activeSpells(UUID owner) { return SPELLS.getOrDefault(owner, Set.of()).size(); }

    public static void removed(ArcaneSpellEntity spell) {
        var spells = SPELLS.get(spell.ownerId());
        if (spells != null) {
            spells.remove(spell);
            if (spells.isEmpty()) SPELLS.remove(spell.ownerId());
        }
    }

    public static void removed(ArcaneIncarnationEntity projection) {
        PROJECTIONS.remove(projection.ownerId(), projection);
    }

    public static void clearSource(UUID owner, UUID source) {
        var projection = projection(owner);
        if (projection != null && projection.sourceId().equals(source)) projection.discard();
        for (var spell : new ArrayList<>(SPELLS.getOrDefault(owner, Set.of())))
            if (spell.sourceId().equals(source)) spell.discard();
    }

    public static void clear(UUID owner) {
        var projection = PROJECTIONS.remove(owner);
        if (projection != null) projection.discard();
        var spells = SPELLS.remove(owner);
        if (spells != null) for (var spell : List.copyOf(spells)) spell.discard();
    }

    public static void message(ServerPlayer owner, String key) {
        owner.displayClientMessage(Component.translatable(key), true);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) clear(owner.getUUID());
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { PROJECTIONS.clear(); SPELLS.clear(); }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (var player : event.getServer().getPlayerList().getPlayers())
            if (!ArcaneArts.entries(player).isEmpty()) PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
    }
}
