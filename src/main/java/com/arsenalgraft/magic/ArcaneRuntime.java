package com.arsenalgraft.magic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyCastEvents;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.network.ArcaneStatePacket;
import com.arsenalgraft.rift.conquest.ConquestEncounterMechanics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 服务端法术、法身、流形几何裂变与虚影砸山运行时。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ArcaneRuntime {
    public static final ResourceLocation MANIFOLD_LATTICE_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_manifold_lattice");
    public static final double MAX_SPELL_LEVEL_GROWTH = 1.32D;
    private static final String MOUNTAIN_SMASH_READY_KEY = "ArsenalMountainSmashReadyAt";

    private static final Map<UUID, ArcaneIncarnationEntity> PROJECTIONS = new HashMap<>();
    private static final Map<UUID, Set<ArcaneSpellEntity>> SPELLS = new HashMap<>();
    private static final List<PendingMountainDrop> MOUNTAIN_DROPS = new ArrayList<>();

    private static final class PendingMountainDrop {
        final UUID ownerId;
        final ServerLevel level;
        final Vec3 target;
        final int blocks;
        final float damage;
        int tick;

        PendingMountainDrop(UUID ownerId, ServerLevel level, Vec3 target, int blocks, float damage) {
            this.ownerId = ownerId;
            this.level = level;
            this.target = target;
            this.blocks = blocks;
            this.damage = damage;
        }
    }

    private ArcaneRuntime() {}

    public record Aim(Vec3 position, LivingEntity target) {}

    /** 按压平后的 1.32^(level - 1) 计算术式伤害，杜绝旧版 7^(level - 1) 指数膨胀。 */
    public static float scaledArtDamage(ArcaneArts.Entry entry) {
        var template = entry.modification().getTemplate();
        double rawGrowth = template == null ? 1.0D : template.getLevelable().growth();
        double effectiveGrowth = rawGrowth > 1.0D ? Math.min(MAX_SPELL_LEVEL_GROWTH, rawGrowth) : 1.0D;
        return (float) (entry.art().damage() * Math.pow(effectiveGrowth, Math.max(0, entry.level() - 1)));
    }

    public static boolean hasManifoldLattice(ServerPlayer player) {
        return player != null && player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .hasActiveModification(MANIFOLD_LATTICE_ID);
    }

    /** 供 ConquestEncounterMechanics 判定目标是否正处于活跃引力织场内。 */
    public static boolean isInsideGravityField(LivingEntity target) {
        if (target == null || target.level() == null || target.level().isClientSide) return false;
        if (target.level().getGameTime() <= target.getPersistentData().getLong(ConquestEncounterMechanics.GRAVITY_LOCKED_UNTIL_KEY)) {
            return true;
        }
        for (Set<ArcaneSpellEntity> group : SPELLS.values()) {
            for (ArcaneSpellEntity spell : group) {
                if (spell.isRemoved() || spell.level() != target.level()) continue;
                if (spell.spell() == ArcaneSpellEntity.Spell.GRAVITY && spell.age() >= spell.spell().windup()) {
                    double r = spell.radius();
                    if (target.position().subtract(spell.position()).horizontalDistanceSqr() <= r * r
                            && Math.abs(target.getY() - spell.getY()) <= Math.max(5.0D, r)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean castSelected(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return true;
        // 手持压缩山体按施法键（R/G）：优先释放 3D 战术「虚影砸山」
        if (player.getMainHandItem().is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) {
            tacticalMountainSmash(player);
            return true;
        }
        var selection = ArcaneArts.selected(player);
        if (selection == null || selection.entry() == null) return false;
        var entry = selection.entry();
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

    /** 手持压缩山体朝空中/远处敌人右键时，直接触发虚影砸山。 */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!event.getItemStack().is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        HitResult blockCheck = player.pick(player.blockInteractionRange(), 0.0F, false);
        if (blockCheck.getType() != HitResult.Type.MISS) return;
        if (tacticalMountainSmash(player)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    public static boolean tacticalMountainSmash(ServerPlayer player) {
        return tacticalMountainSmashAt(player, aim(player, 32.0D).position());
    }

    public static boolean tacticalMountainSmashAt(ServerPlayer player, Vec3 targetPos) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) return false;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (now < player.getPersistentData().getLong(MOUNTAIN_SMASH_READY_KEY)) return false;
        if (!level.hasChunkAt(BlockPos.containing(targetPos))) return false;

        int blocks = ConquestEncounterMechanics.readMountainBlocks(held);
        float damage = 180.0F + Math.min(820.0F, (float) (Math.sqrt(blocks) * 4.5D));

        double availableMana = ArcaneEnergy.current(player);
        if (availableMana > 0.0D) {
            ArcaneEnergy.consume(player, Math.min(15.0D, availableMana));
        }
        held.shrink(1);
        player.getPersistentData().putLong(MOUNTAIN_SMASH_READY_KEY, now + 12L);

        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        if (network != null) {
            network.addDecayingState(BodySignal.ARCANE_PRESSURE, 4.0D, "tactical_mountain_smash", null);
        }
        signal(player, null);

        // 第 1 阶段立即在高空显化巨岩虚影并锁定落点
        PendingMountainDrop drop = new PendingMountainDrop(player.getUUID(), level, targetPos, blocks, damage);
        spawnMountainDescentStage(drop, 14.0D, 3.8D);
        level.playSound(null, BlockPos.containing(targetPos), SoundEvents.BEACON_DEACTIVATE,
                SoundSource.PLAYERS, 1.3F, 0.55F);
        MOUNTAIN_DROPS.add(drop);
        return true;
    }

    private static void tickMountainDrops() {
        if (MOUNTAIN_DROPS.isEmpty()) return;
        Iterator<PendingMountainDrop> it = MOUNTAIN_DROPS.iterator();
        while (it.hasNext()) {
            PendingMountainDrop drop = it.next();
            drop.tick++;
            if (drop.tick <= 4) {
                double height = 14.0D - drop.tick * 1.8D;
                spawnMountainDescentStage(drop, height, 3.5D);
            } else if (drop.tick < 8) {
                double height = Math.max(1.2D, 14.0D - drop.tick * 1.85D);
                spawnMountainDescentStage(drop, height, 2.8D);
                drop.level.sendParticles(ParticleTypes.CLOUD, drop.target.x, drop.target.y + height, drop.target.z,
                        10, 1.8, 0.3, 1.8, 0.04);
            } else {
                resolveMountainSmashImpact(drop);
                it.remove();
            }
        }
    }

    private static void spawnMountainDescentStage(PendingMountainDrop drop, double yOffset, double ringRadius) {
        ServerLevel level = drop.level;
        Vec3 pos = drop.target;
        BlockState primaryBlock = drop.blocks >= 8000 ? Blocks.OBSIDIAN.defaultBlockState()
                : drop.blocks >= 2500 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
        BlockParticleOption rockParticle = new BlockParticleOption(ParticleTypes.BLOCK, primaryBlock);
        BlockParticleOption slateParticle = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());

        double skyY = pos.y + yOffset;
        level.sendParticles(rockParticle, pos.x, skyY, pos.z, 26, ringRadius * 0.45, 1.1, ringRadius * 0.45, 0.15);
        for (int i = 0; i < 8; i++) {
            double angle = i * (Math.PI / 4.0D) + drop.tick * 0.25D;
            double rx = pos.x + Math.cos(angle) * ringRadius;
            double rz = pos.z + Math.sin(angle) * ringRadius;
            level.sendParticles(slateParticle, rx, skyY, rz, 4, 0.25, 0.45, 0.25, 0.08);
            level.sendParticles(ParticleTypes.END_ROD, pos.x + Math.cos(angle) * 6.0D, pos.y + 0.15,
                    pos.z + Math.sin(angle) * 6.0D, 1, 0.02, 0.02, 0.02, 0.0);
        }
    }

    private static void resolveMountainSmashImpact(PendingMountainDrop drop) {
        ServerLevel level = drop.level;
        Vec3 pos = drop.target;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(drop.ownerId);

        // 第 3 阶段：巨岩轰然砸地——碎岩柱 + 巨爆核心 + 6.5 格环形烟尘激波（不破坏任何真实方块或巨构）
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.x, pos.y + 0.6, pos.z, 2, 0.8, 0.3, 0.8, 0.0);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                pos.x, pos.y + 0.8, pos.z, 70, 2.6, 1.2, 2.6, 0.35);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState()),
                pos.x, pos.y + 1.0, pos.z, 55, 2.4, 1.3, 2.4, 0.32);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OBSIDIAN.defaultBlockState()),
                pos.x, pos.y + 1.2, pos.z, 30, 1.8, 1.0, 1.8, 0.25);

        for (int i = 0; i < 24; i++) {
            double angle = i * (Math.PI * 2.0D / 24.0D);
            double sx = pos.x + Math.cos(angle) * 6.2D;
            double sz = pos.z + Math.sin(angle) * 6.2D;
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, sx, pos.y + 0.35, sz,
                    2, 0.25, 0.15, 0.25, 0.015);
        }

        level.playSound(null, BlockPos.containing(pos), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.6F, 0.55F);
        level.playSound(null, BlockPos.containing(pos), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.8F, 0.68F);

        if (player == null || !player.isAlive() || player.level() != level) return;

        double radius = 6.5D;
        AABB impactBox = new AABB(pos, pos).inflate(radius, 5.0D, radius);
        int hitCount = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, impactBox,
                e -> e.isAlive() && e != player && RangedWeaponRuntime.canDamage(player, e, false, false))) {
            Vec3 delta = target.position().subtract(pos);
            if (delta.horizontalDistanceSqr() > radius * radius) continue;
            if (target instanceof Mob mob) {
                ConquestEncounterMechanics.shatterEliteShield(mob, player, 160);
            }
            if (RuleDamageDealer.dealWithOwnCooldown(player, target, ArsenalDamageTypes.KINETIC, drop.damage)) {
                hitCount++;
            }
            Vec3 dir = delta.horizontalDistanceSqr() < 1e-4 ? new Vec3(0, 1, 0) : delta.normalize();
            target.push(dir.x * 0.45D, 0.52D, dir.z * 0.45D);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 3, true, true));
            target.hurtMarked = true;
        }

        player.displayClientMessage(Component.translatable(
                "message.arsenalgraft.mountain.tactical_smash", drop.blocks, Math.round(drop.damage), hitCount), true);
    }

    public static boolean cast(ServerPlayer owner, LivingEntity caster, ArcaneArts.Entry entry, Aim aim, boolean projected) {
        if (!entry.art().ready() || owner.isSpectator() || !owner.isAlive() || owner.level() != caster.level()) return false;
        boolean lance = entry.art().kind() == ArcaneArtComponent.Kind.INCARNATION;
        float cost = lance ? 12 : entry.art().mana();
        if (ArcaneEnergy.current(owner) < cost || primaryActiveSpells(owner.getUUID()) >= 6) return false;
        var spellKind = lance ? ArcaneSpellEntity.Spell.LANCE : entry.art().kind() == ArcaneArtComponent.Kind.CATACLYSM
                ? ArcaneSpellEntity.Spell.CATACLYSM : ArcaneSpellEntity.Spell.GRAVITY;
        if (SPELLS.getOrDefault(owner.getUUID(), Set.of()).stream().anyMatch(spell -> !spell.isRemoved()
                && !spell.isSecondary() && spell.sourceId().equals(entry.modification().getSlotId()))) return false;
        if (!owner.serverLevel().hasChunkAt(BlockPos.containing(aim.position()))
                || caster.getEyePosition().distanceToSqr(aim.position()) > 64 * 64) return false;

        boolean manifold = hasManifoldLattice(owner);
        boolean manualFocus = !projected || caster instanceof ArcaneIncarnationEntity projection
                && projection.command() == ArcaneIncarnationEntity.Command.FOCUS;
        float baseDamage = scaledArtDamage(entry);

        if (spellKind == ArcaneSpellEntity.Spell.CATACLYSM && manifold) {
            double pressure = RangedWeaponRuntime.strength(PlayerBodySignalRuntime.network(owner), BodySignal.ARCANE_PRESSURE);
            int pillarCount = pressure >= 12.0D ? 5 : 3;
            double ringRadius = 4.5D;
            double baseAngle = Math.toRadians(caster.getYRot());
            boolean spawnedAny = false;
            for (int i = 0; i < pillarCount; i++) {
                double angle = baseAngle + (Math.PI * 2.0D * i) / pillarCount;
                Vec3 pillarPos = aim.position().add(Math.cos(angle) * ringRadius, 0.0D, Math.sin(angle) * ringRadius);
                if (!owner.serverLevel().hasChunkAt(BlockPos.containing(pillarPos))) continue;
                boolean secondary = i > 0;
                float pillarDmg = secondary ? baseDamage * 0.55F : baseDamage;
                ArcaneSpellEntity pillar = new ArcaneSpellEntity(ArsenalEntityTypes.ARCANE_SPELL.get(), owner.level());
                pillar.configure(owner, caster, entry.modification().getSlotId(), spellKind, pillarPos,
                        aim.target(), entry.level(), pillarDmg, manualFocus);
                pillar.setManifoldState(true, secondary);
                if (owner.serverLevel().addFreshEntity(pillar)) {
                    SPELLS.computeIfAbsent(owner.getUUID(), id -> new HashSet<>()).add(pillar);
                    spawnedAny = true;
                }
            }
            if (!spawnedAny) return false;
            if (pillarCount == 5) {
                owner.serverLevel().sendParticles(ParticleTypes.END_ROD, aim.position().x, aim.position().y + 0.35,
                        aim.position().z, 25, 2.2, 0.2, 2.2, 0.05);
            }
        } else {
            ArcaneSpellEntity spell = new ArcaneSpellEntity(ArsenalEntityTypes.ARCANE_SPELL.get(), owner.level());
            spell.configure(owner, caster, entry.modification().getSlotId(), spellKind, aim.position(),
                    aim.target(), entry.level(), baseDamage, manualFocus);
            if (manifold) {
                spell.setManifoldState(true, false);
            }
            if (!owner.serverLevel().addFreshEntity(spell)) return false;
            SPELLS.computeIfAbsent(owner.getUUID(), id -> new HashSet<>()).add(spell);
        }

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

    private static long primaryActiveSpells(UUID owner) {
        return SPELLS.getOrDefault(owner, Set.of()).stream()
                .filter(s -> !s.isRemoved() && !s.isSecondary())
                .count();
    }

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
        MOUNTAIN_DROPS.removeIf(drop -> drop.ownerId.equals(owner));
    }

    public static void message(ServerPlayer owner, String key) {
        owner.displayClientMessage(Component.translatable(key), true);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) clear(owner.getUUID());
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        PROJECTIONS.clear();
        SPELLS.clear();
        MOUNTAIN_DROPS.clear();
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        tickMountainDrops();
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (var player : event.getServer().getPlayerList().getPlayers())
            if (!ArcaneArts.entries(player).isEmpty()) PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
    }
}
