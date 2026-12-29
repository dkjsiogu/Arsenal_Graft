package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.block.CorePartBlock;
import com.arsenalgraft.block.RiftHostDeploymentNodeBlock;
import com.arsenalgraft.block.RiftMechanicalAltarBlock;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 巨构镇守机制考题：超频残影猎手、岩壳谐振信标、区块环境异化场、搬山投炉精炼、祭坛实物定标与巨构直投副体傀儡。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestEncounterMechanics {

    public static final String AFFIX_KEY = "ConquestAffix";
    public static final String SHIELD_BROKEN_KEY = "ConquestPulseBrokenUntil";
    public static final String GRAVITY_LOCKED_UNTIL_KEY = "ArsenalGravityFieldUntil";

    public static final int PULSE_SCAN_INTERVAL = 80;
    public static final int RESONANCE_PERIOD = 200;
    public static final int RESONANCE_OVERLOAD_START = 120;
    public static final int ANOMALY_ROTATE_TICKS = 300;
    public static final double PULSE_SPEED_THRESHOLD = 0.075D;
    public static final int HYPOXIC_DRAIN_PER_TICK = 6;
    private static final double MOTION_SMOOTHING = 0.8D;
    private static final double MAX_SAMPLED_STEP = 1.0D;

    private static final ResourceLocation GRAVITY_BOG_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "conquest_gravity_bog");
    public static final ResourceLocation VOID_PHASE_SHEAR_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "conquest_void_phase_shear");

    private static final Map<UUID, MotionSample> MOTION = new ConcurrentHashMap<>();
    private static final Set<UUID> HYPOXIC = ConcurrentHashMap.newKeySet();

    private static final class MotionSample {
        Vec3 last;
        double speed;
    }

    public enum Affix {
        NONE,
        PULSE_HUNTER,
        RESONANCE_BEACON
    }

    public enum AnomalyKind {
        NONE,
        HYPOXIC_PRESSURE,
        GRAVITY_BOG
    }

    private ConquestEncounterMechanics() {}

    public static Affix assignAffix(int stage, int wave, int spawned) {
        if (stage < 2 || wave == 3) return Affix.NONE;
        if (spawned % 5 == 1) return Affix.PULSE_HUNTER;
        if (spawned % 5 == 3) return Affix.RESONANCE_BEACON;
        return Affix.NONE;
    }

    public static void tagMob(Mob mob, Affix affix, int stage) {
        if (affix == Affix.NONE) return;
        mob.getPersistentData().putString(AFFIX_KEY, affix.name());
        mob.getPersistentData().putInt("ConquestStage", stage);
        String key = affix == Affix.PULSE_HUNTER
                ? "entity.arsenalgraft.conquest_pulse_hunter"
                : "entity.arsenalgraft.conquest_resonance_beacon";
        mob.setCustomName(Component.translatable(key, stage, mob.getType().getDescription()));
        mob.setCustomNameVisible(true);
    }

    public static Affix readAffix(@Nullable Mob mob) {
        if (mob == null) return Affix.NONE;
        String raw = mob.getPersistentData().getString(AFFIX_KEY);
        if (raw.isEmpty()) return Affix.NONE;
        try {
            return Affix.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return Affix.NONE;
        }
    }

    /** 高频脉冲猎手判定：高速移动或高频挥击触发穿透扫描；静默潜伏或开启局部缓时场可规避。 */
    public static boolean pulseHunterHits(double horizontalSpeed, boolean recentlyAttacked,
                                          boolean silentStealth, boolean timeFieldActive) {
        if (silentStealth || timeFieldActive) return false;
        return horizontalSpeed > PULSE_SPEED_THRESHOLD || recentlyAttacked;
    }

    /** 谐振相位信标承伤倍率：常态 90% 减伤（0.10x），相位过载或破壳窗口期暴露 2.50x 弱点。 */
    public static double resonanceDamageMultiplier(int ageTicks) {
        int phase = Math.floorMod(ageTicks, RESONANCE_PERIOD);
        return phase >= RESONANCE_OVERLOAD_START ? 2.50D : 0.10D;
    }

    public static boolean isResonanceOverloaded(int ageTicks) {
        return Math.floorMod(ageTicks, RESONANCE_PERIOD) >= RESONANCE_OVERLOAD_START;
    }

    public static boolean isShieldBroken(Mob mob) {
        return mob != null && mob.level() != null
                && mob.level().getGameTime() <= mob.getPersistentData().getLong(SHIELD_BROKEN_KEY);
    }

    /** 物理破盾：虚影砸山、天坠术式、重砸/蒸汽爆破或金刚石相变镀层重击直接击碎谐振岩壳与脉冲护盾。 */
    public static boolean shatterEliteShield(Mob victim, @Nullable LivingEntity breaker, int durationTicks) {
        if (victim == null || !(victim.level() instanceof ServerLevel serverLevel)) return false;
        long now = serverLevel.getGameTime();
        long previous = victim.getPersistentData().getLong(SHIELD_BROKEN_KEY);
        boolean newlyBroken = now > previous;
        victim.getPersistentData().putLong(SHIELD_BROKEN_KEY, Math.max(previous, now + durationTicks));

        Affix affix = readAffix(victim);
        if (affix == Affix.RESONANCE_BEACON && newlyBroken) {
            int stage = Math.max(2, victim.getPersistentData().getInt("ConquestStage"));
            victim.setGlowingTag(true);
            victim.setCustomName(Component.translatable("entity.arsenalgraft.conquest_resonance_beacon_overload", stage, victim.getType().getDescription()));
            Vec3 center = victim.getBoundingBox().getCenter();
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z,
                    24, 0.5, 0.6, 0.5, 0.15);
            serverLevel.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z,
                    18, 0.45, 0.5, 0.45, 0.2);
            serverLevel.playSound(null, victim.blockPosition(), SoundEvents.GLASS_BREAK,
                    SoundSource.HOSTILE, 1.1F, 0.85F);
            serverLevel.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_PLACE,
                    SoundSource.HOSTILE, 0.8F, 1.4F);
            if (breaker instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.beacon_shattered"), true);
            }
            return true;
        } else if (affix == Affix.PULSE_HUNTER && newlyBroken) {
            serverLevel.playSound(null, victim.blockPosition(), SoundEvents.GLASS_BREAK,
                    SoundSource.HOSTILE, 0.85F, 1.45F);
            return true;
        }
        return newlyBroken;
    }

    /** 先于 ConquestEvents.encounterDamageOnMob (HIGH) 执行：处理超频残影猎手闪避与重击物理破盾。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEliteIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob mob)) return;
        if (!(mob.level() instanceof ServerLevel serverLevel)) return;
        DamageSource source = event.getSource();
        LivingEntity attacker = resolveLivingAttacker(serverLevel, source.getEntity());

        // 维度排异晶核：重型结构破坏手段（砸山、天坠、超频震地、蒸汽爆破、金刚石重击、基因重拳）造成 2.5 倍破晶伤害
        if (mob.getPersistentData().getBoolean(ConquestBattle.ANCHOR_TAG)) {
            if (isHeavyStructuralBreaker(source, attacker)) {
                event.setAmount(event.getAmount() * 2.5F);
                Vec3 c = mob.getBoundingBox().getCenter();
                serverLevel.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 16, 0.4, 0.4, 0.4, 0.2);
                serverLevel.playSound(null, mob.blockPosition(), SoundEvents.ANVIL_PLACE,
                        SoundSource.HOSTILE, 0.75F, 1.5F);
            }
            return;
        }

        // 85% 临界维度统御排异体：在场仍有排异晶核存活时受晶链护持（减伤 65%）
        if (mob.getPersistentData().getBoolean(ConquestBattle.APEX_TAG)) {
            ConquestBattle battle = ConquestRuntime.battleForUnit(mob.getUUID());
            if (battle != null && battle.hasActiveAnchors()) {
                event.setAmount(event.getAmount() * 0.35F);
                if (attacker instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable(
                            "message.arsenalgraft.conquest.apex_warded_by_anchor"), true);
                }
            }
        }

        Affix affix = readAffix(mob);
        if (affix == Affix.NONE) return;

        if (affix == Affix.PULSE_HUNTER) {
            if (!isShieldBroken(mob) && isEvadableNonAoeMeleeHit(source)) {
                boolean inTimeField = AetherPhaseTimeFieldRuntime.timeScaleFor(mob) < 0.95D;
                boolean inGravityField = ArcaneRuntime.isInsideGravityField(mob);
                boolean sneakingStrike = attacker != null && attacker.isShiftKeyDown();
                if (!inTimeField && !inGravityField && !sneakingStrike
                        && mob.getRandom().nextFloat() < 0.75F) {
                    event.setCanceled(true);
                    Vec3 center = mob.getBoundingBox().getCenter();
                    serverLevel.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z,
                            20, 0.35, 0.55, 0.35, 0.25);
                    serverLevel.playSound(null, mob.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                            SoundSource.HOSTILE, 0.75F, 1.6F);
                    double angle = mob.getRandom().nextDouble() * Math.PI * 2.0D;
                    Vec3 nudge = new Vec3(Math.cos(angle) * 0.42D, 0.05D, Math.sin(angle) * 0.42D);
                    if (serverLevel.noCollision(mob, mob.getBoundingBox().move(nudge))) {
                        mob.setPos(mob.getX() + nudge.x, mob.getY() + nudge.y, mob.getZ() + nudge.z);
                    }
                    if (attacker instanceof ServerPlayer sp) {
                        sp.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_sidestep"), true);
                    }
                    return;
                }
            }
        } else if (affix == Affix.RESONANCE_BEACON && !isShieldBroken(mob)) {
            if (isHeavyStructuralBreaker(source, attacker)) {
                shatterEliteShield(mob, attacker, 120);
            }
        }
    }

    private static boolean isEvadableNonAoeMeleeHit(DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.SONIC_BOOM)
                || source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(ArsenalDamageTypes.ARCANE)) {
            return false;
        }
        return source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(ArsenalDamageTypes.KINETIC) || source.is(ArsenalDamageTypes.FLESH);
    }

    private static boolean isHeavyStructuralBreaker(DamageSource source, @Nullable LivingEntity attacker) {
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.SONIC_BOOM)) {
            return true;
        }
        if (attacker != null && WorldPartBenefits.active(attacker, "diamond_vein")) {
            return true;
        }
        if (attacker instanceof ServerPlayer sp) {
            if (sp.fallDistance > 0.45F || (!sp.onGround() && sp.getDeltaMovement().y < -0.25D)) {
                return true;
            }
            if (GeneticRuntime.component(sp, GeneticComponent.Kind.MUSCLE) != null
                    && (sp.isSprinting() || sp.fallDistance > 0.3F) && sp.getAttackStrengthScale(0.5F) >= 0.85F) {
                return true;
            }
            BodySignalNetwork network = PlayerBodySignalRuntime.network(sp);
            if (network != null) {
                double steam = network.read(BodySignal.STEAM_CHARGE).map(v -> v.strength()).orElse(0.0D);
                double impact = network.read(BodySignal.STORED_IMPACT).map(v -> v.strength()).orElse(0.0D);
                if (steam >= 6.0D || impact >= 10.0D) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static LivingEntity resolveLivingAttacker(ServerLevel level, @Nullable Entity raw) {
        if (raw instanceof LivingEntity living) return living;
        UUID ownerId = ConquestPvP.attacker(raw);
        return ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
    }

    /** 搬山投炉、巨构直投副体傀儡、潜行祭坛实物母本定标，以及镇守战内手持山体右键地面触发虚影砸山。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;

        BlockPos pos = event.getPos();
        Block clicked = event.getLevel().getBlockState(pos).getBlock();
        boolean isAltar = clicked instanceof RiftMechanicalAltarBlock;
        boolean isCoreBlock = isAltar || clicked instanceof CorePartBlock;

        // 1. 手持压缩山体：右键祭坛或巨构构件执行搬山投炉（含自动地层母本定标），或在战斗中右键地面触发虚影砸山
        if (stack.is(ArsenalGraft.COMPRESSED_STRUCTURE.get())) {
            if (isCoreBlock) {
                if (event.getLevel().isClientSide) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                    return;
                }
                if (!(event.getEntity() instanceof ServerPlayer serverPlayer)) return;
                CoreRecord core = resolveReadyCore(serverPlayer, pos);
                if (core != null || isAltar) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                    feedMountainToMegastructure(serverPlayer, pos, stack);
                }
                return;
            }
            if (!event.getLevel().isClientSide && event.getEntity() instanceof ServerPlayer serverPlayer
                    && ConquestRuntime.battle(serverPlayer.getUUID()) != null) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                ArcaneRuntime.tacticalMountainSmashAt(serverPlayer, Vec3.atBottomCenterOf(pos.above()));
            }
            return;
        }

        if (!isCoreBlock) return;

        // 2. 手持副体宿主适配器右键巨构构件或祭坛：直接在节点甲板部署机械人/魔像战友并绑定归属
        if (RiftHostDeploymentNodeBlock.specForItem(stack) != null) {
            if (event.getLevel().isClientSide) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            if (event.getEntity() instanceof ServerPlayer serverPlayer
                    && (isAltar || resolveReadyCore(serverPlayer, pos) != null)
                    && RiftHostDeploymentNodeBlock.trySpawnHostFromHand(serverPlayer, event.getLevel(), pos)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                serverPlayer.serverLevel().playSound(null, pos, SoundEvents.BEACON_ACTIVATE,
                        SoundSource.BLOCKS, 0.9F, 1.35F);
                serverPlayer.displayClientMessage(Component.translatable(
                        "message.arsenalgraft.conquest.host_deployed"), true);
            }
            return;
        }

        // 3. 潜行 + 手持未定标实物右键祭坛或巨构构件：奉纳 1 件母本直接解锁维度物质扫荡频段
        if (event.getEntity().isShiftKeyDown()) {
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!"minecraft".equals(itemId.getNamespace())) return;
            if (!event.getLevel().isClientSide && event.getEntity() instanceof ServerPlayer serverPlayer) {
                ConquestSavedData data = ConquestSavedData.get(serverPlayer.server);
                ResourceLocation dimId = serverPlayer.level().dimension().location();
                if (!MaterialPayment.fungible(stack)) {
                    if (ConquestInventory.calibrateEquipment(data, dimId, stack)) {
                        event.setCanceled(true);
                        event.setCancellationResult(InteractionResult.SUCCESS);
                        ConquestInventory.tellEquipmentCalibrated(serverPlayer, stack);
                        ConquestRuntime.sync(serverPlayer);
                    }
                    return;
                }
                if (data.seedSampleAcrossDimensions(dimId, itemId)) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.SUCCESS);
                    Component itemName = stack.getHoverName().copy();
                    if (!serverPlayer.isCreative()) {
                        stack.shrink(1);
                    }
                    ResourceAccount account = data.account(serverPlayer.getUUID()).copy();
                    account.credit(itemId, 1);
                    data.replaceAccount(serverPlayer.getUUID(), account);
                    ConquestRuntime.sync(serverPlayer);
                    ServerLevel level = serverPlayer.serverLevel();
                    Vec3 center = Vec3.atCenterOf(pos);
                    level.sendParticles(ParticleTypes.ENCHANT, center.x, center.y + 0.9, center.z,
                            24, 0.45, 0.45, 0.45, 0.3);
                    level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_HIT,
                            SoundSource.BLOCKS, 1.1F, 1.3F);
                    serverPlayer.displayClientMessage(Component.translatable(
                            "message.arsenalgraft.conquest.sample_calibrated_single", itemName)
                            .withStyle(ChatFormatting.GREEN), true);
                }
            }
        }
    }

    @Nullable
    private static CoreRecord resolveReadyCore(ServerPlayer player, BlockPos clickedPos) {
        CoreRecord core = ConquestRuntime.core(player);
        if (core != null && core.ready()) return core;
        ResourceLocation dim = player.level().dimension().location();
        for (CoreRecord candidate : ConquestSavedData.get(player.server).cores()) {
            if (candidate.dimension().equals(dim) && candidate.ready()
                    && (candidate.placed.containsKey(clickedPos.asLong()) || candidate.seed().equals(clickedPos)
                    || candidate.layout().challengeBounds().contains(Vec3.atCenterOf(clickedPos)))) {
                return candidate;
            }
        }
        return null;
    }

    public static int readMountainBlocks(ItemStack stack) {
        int rawBlocks = 500;
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData != null) {
            CompoundTag tag = customData.copyTag();
            if (tag.contains("blocks", Tag.TAG_ANY_NUMERIC)) {
                rawBlocks = tag.getInt("blocks");
            } else if (tag.contains("mountain_data", Tag.TAG_BYTE_ARRAY)) {
                rawBlocks = Math.max(500, tag.getByteArray("mountain_data").length * 2);
            }
        }
        return Math.clamp(rawBlocks <= 0 ? 500 : rawBlocks, 1, 60_000);
    }

    private static void feedMountainToMegastructure(ServerPlayer player, BlockPos altarPos, ItemStack stack) {
        int blocks = Math.max(200, readMountainBlocks(stack));
        stack.shrink(1);

        ResourceLocation dimId = player.level().dimension().location();
        String dim = dimId.toString();
        Map<ResourceLocation, Long> yields = new LinkedHashMap<>();
        long oreTotal = 0L;

        if ("minecraft:the_nether".equals(dim)) {
            yields.put(ResourceLocation.withDefaultNamespace("netherrack"), (long) blocks);
            yields.put(ResourceLocation.withDefaultNamespace("blackstone"), (long) Math.max(16, blocks / 5));
            long quartz = Math.max(6, blocks / 18);
            long gold = Math.max(3, blocks / 28);
            long scrap = blocks >= 1800 ? blocks / 1800 : 0L;
            yields.put(ResourceLocation.withDefaultNamespace("quartz"), quartz);
            yields.put(ResourceLocation.withDefaultNamespace("gold_ingot"), gold);
            if (scrap > 0) yields.put(ResourceLocation.withDefaultNamespace("netherite_scrap"), scrap);
            oreTotal = quartz + gold + scrap;
        } else if ("minecraft:the_end".equals(dim)) {
            yields.put(ResourceLocation.withDefaultNamespace("end_stone"), (long) blocks);
            long obsidian = Math.max(4, blocks / 24);
            long chorus = Math.max(4, blocks / 30);
            long pearl = Math.max(2, blocks / 45);
            yields.put(ResourceLocation.withDefaultNamespace("obsidian"), obsidian);
            yields.put(ResourceLocation.withDefaultNamespace("chorus_fruit"), chorus);
            yields.put(ResourceLocation.withDefaultNamespace("ender_pearl"), pearl);
            oreTotal = obsidian + chorus + pearl;
        } else {
            yields.put(ResourceLocation.withDefaultNamespace("cobblestone"), Math.max(1L, Math.round(blocks * 0.65D)));
            yields.put(ResourceLocation.withDefaultNamespace("cobbled_deepslate"), Math.max(1L, Math.round(blocks * 0.35D)));
            long coal = Math.max(6, blocks / 20);
            long copper = Math.max(6, blocks / 22);
            long iron = Math.max(4, blocks / 26);
            long redstone = Math.max(3, blocks / 35);
            long lapis = Math.max(2, blocks / 45);
            long gold = Math.max(2, blocks / 60);
            long amethyst = blocks >= 500 ? Math.max(2, blocks / 110) : 0L;
            long diamond = Math.max(1, blocks / 220);
            yields.put(ResourceLocation.withDefaultNamespace("coal"), coal);
            yields.put(ResourceLocation.withDefaultNamespace("copper_ingot"), copper);
            yields.put(ResourceLocation.withDefaultNamespace("iron_ingot"), iron);
            yields.put(ResourceLocation.withDefaultNamespace("redstone"), redstone);
            yields.put(ResourceLocation.withDefaultNamespace("lapis_lazuli"), lapis);
            yields.put(ResourceLocation.withDefaultNamespace("gold_ingot"), gold);
            if (amethyst > 0) yields.put(ResourceLocation.withDefaultNamespace("amethyst_shard"), amethyst);
            yields.put(ResourceLocation.withDefaultNamespace("diamond"), diamond);
            oreTotal = coal + copper + iron + redstone + lapis + gold + amethyst + diamond;
        }

        ConquestSavedData data = ConquestSavedData.get(player.server);
        data.settleAll();
        data.dimension(dimId).recordMountainFeed();
        ResourceAccount account = data.account(player.getUUID()).copy();
        long totalDeposited = 0L;
        int calibratedCount = 0;
        for (Map.Entry<ResourceLocation, Long> entry : yields.entrySet()) {
            long amount = entry.getValue();
            if (amount > 0L) {
                account.credit(entry.getKey(), amount);
                totalDeposited += amount;
                if (data.seedSampleAcrossDimensions(dimId, entry.getKey())) {
                    calibratedCount++;
                }
            }
        }
        data.replaceAccount(player.getUUID(), account);
        ConquestRuntime.sync(player);

        ServerLevel level = player.serverLevel();
        Vec3 center = Vec3.atCenterOf(altarPos);
        int rockVariant = "minecraft:the_nether".equals(dim) ? 1 : ("minecraft:the_end".equals(dim) ? 2 : 0);
        com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                com.arsenalgraft.network.WorldVfxPacket.Kind.MOUNTAIN_FURNACE_FEED,
                center.x, center.y, center.z,
                0.0F, 1.0F, 0.0F, 4.5F, 1.0F, 0xFFB248, rockVariant, 28);
        level.sendParticles(ParticleTypes.LAVA, center.x, center.y + 0.7, center.z, 8, 0.45, 0.35, 0.45, 0.04);
        level.playSound(null, altarPos, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1.4F, 0.75F);
        level.playSound(null, altarPos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.95F, 0.75F);

        ConquestBattle activeBattle = ConquestRuntime.battle(player.getUUID());
        int before = activeBattle == null ? 0 : activeBattle.extractionPermille();
        if (activeBattle != null && !activeBattle.done() && activeBattle.injectMountainBallast(blocks)) {
            int deltaPermille = activeBattle.extractionPermille() - before;
            Component msg = deltaPermille > 0
                    ? Component.translatable("message.arsenalgraft.mountain.battle_ballast_surge",
                            String.format(java.util.Locale.ROOT, "%.1f", deltaPermille / 10.0))
                    : Component.translatable("message.arsenalgraft.mountain.battle_ballast_surge_no_gain");
            ConquestRuntime.tell(player, msg.copy().withStyle(ChatFormatting.AQUA));
        }
        player.displayClientMessage(Component.translatable(
                "message.arsenalgraft.mountain.fed_megastructure", blocks, totalDeposited, oreTotal), true);
        if (calibratedCount > 0) {
            ConquestRuntime.tell(player, Component.translatable(
                    "message.arsenalgraft.mountain.seeded_strata", calibratedCount)
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    public static AnomalyKind activeAnomaly(int stage, int elapsedTicks) {
        if (stage < 3 || elapsedTicks < 40) return AnomalyKind.NONE;
        int phase = (elapsedTicks / ANOMALY_ROTATE_TICKS) % 2;
        return phase == 0 ? AnomalyKind.HYPOXIC_PRESSURE : AnomalyKind.GRAVITY_BOG;
    }

    /** 水平速度的指数平滑：服务端玩家的 deltaMovement 不随移动包更新，只能按相邻 tick 的位置差估算。 */
    public static double smoothedSpeed(double previous, double displacement) {
        double step = Math.min(Math.max(0.0D, displacement), MAX_SAMPLED_STEP);
        return previous * MOTION_SMOOTHING + step * (1.0D - MOTION_SMOOTHING);
    }

    /** 缺氧场每 tick 的氧气：原版水外每 tick 回 4 点，扣得比回得多才会真正见底。 */
    public static int hypoxicAir(int air) {
        return Math.max(-20, air - HYPOXIC_DRAIN_PER_TICK);
    }

    public static boolean anomalyMitigated(AnomalyKind kind, Collection<String> installedPaths, Collection<String> tags) {
        if (kind == AnomalyKind.NONE) return true;
        if (kind == AnomalyKind.HYPOXIC_PRESSURE) {
            return installedPaths.contains("tidal_lung")
                    || installedPaths.contains("subdermal_pressure_membrane")
                    || installedPaths.contains("governor_amplifier")
                    || installedPaths.contains("chemical_liver_lobe")
                    || tags.contains("sustain")
                    || tags.contains("respiration");
        }
        return installedPaths.contains("speed_boost")
                || installedPaths.contains("pneumatic_lung_sac")
                || installedPaths.contains("wing_membrane_scapula")
                || installedPaths.contains("momentum_burn_gland")
                || installedPaths.contains("arcane_sprint")
                || tags.contains("mobility");
    }

    public static void tickBattle(ConquestBattle battle, Collection<Mob> units) {
        int elapsed = battle.elapsed();
        var participants = battle.participants();
        if (participants.isEmpty()) return;

        for (ServerPlayer player : participants) {
            sampleMotion(player);
            if (HYPOXIC.contains(player.getUUID())) {
                player.setAirSupply(hypoxicAir(player.getAirSupply()));
            }
        }

        for (Mob mob : units) {
            if (mob == null || !mob.isAlive() || mob.isRemoved()) continue;
            Affix affix = readAffix(mob);
            if (affix == Affix.PULSE_HUNTER) {
                int mod = elapsed % PULSE_SCAN_INTERVAL;
                if (mod == PULSE_SCAN_INTERVAL - 20) {
                    telegraphPulseHunter(battle, mob, participants);
                } else if (mod == 0) {
                    runPulseHunterScan(battle, mob, participants);
                }
            } else if (affix == Affix.RESONANCE_BEACON && elapsed % 20 == 0) {
                runResonanceBeaconTick(battle, mob, units, participants);
            }
            if (mob == null || !mob.isAlive() || mob.isRemoved()) continue;
        }

        AnomalyKind anomaly = activeAnomaly(battle.stage(), elapsed);
        if (elapsed % 20 == 0) {
            if (anomaly != AnomalyKind.NONE && (elapsed % ANOMALY_ROTATE_TICKS) < 20) {
                String key = anomaly == AnomalyKind.HYPOXIC_PRESSURE
                        ? "message.arsenalgraft.conquest.anomaly_hypoxic"
                        : "message.arsenalgraft.conquest.anomaly_gravity";
                for (ServerPlayer player : participants) {
                    player.displayClientMessage(Component.translatable(key), true);
                }
            }
            for (ServerPlayer player : participants) {
                applyAnomalyToPlayer(battle, player, anomaly);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayerAnomaly(player);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayerAnomaly(player);
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayerAnomaly(player);
    }

    public static void clearPlayer(ServerPlayer player) {
        if (player != null) clearPlayerAnomaly(player);
    }

    public static void clearBattleEffects(Collection<ServerPlayer> participants) {
        for (ServerPlayer player : participants) {
            clearPlayerAnomaly(player);
        }
    }

    private static void sampleMotion(ServerPlayer player) {
        MotionSample sample = MOTION.computeIfAbsent(player.getUUID(), id -> new MotionSample());
        Vec3 now = player.position();
        double displacement = sample.last == null ? 0.0D : Math.hypot(now.x - sample.last.x, now.z - sample.last.z);
        sample.speed = smoothedSpeed(sample.speed, displacement);
        sample.last = now;
    }

    private static double horizontalSpeed(ServerPlayer player) {
        MotionSample sample = MOTION.get(player.getUUID());
        return sample == null ? 0.0D : sample.speed;
    }

    private static void clearPlayerAnomaly(ServerPlayer player) {
        HYPOXIC.remove(player.getUUID());
        MOTION.remove(player.getUUID());
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(GRAVITY_BOG_ID);
            speed.removeModifier(VOID_PHASE_SHEAR_ID);
        }
    }

    /** 下界裂隙常态热流压制豁免检定：具备散热/冷凝器官或远古残骸/烈焰生命世界部件适应。 */
    public static boolean netherThermalMitigated(Collection<String> installedPaths, Collection<String> tags) {
        return installedPaths.contains("cooling_module")
                || installedPaths.contains("condensate_return")
                || installedPaths.contains("cryo_halo")
                || installedPaths.contains("adaptive_epidermis")
                || tags.contains("cooling");
    }

    /** 末地虚空相位剪切豁免检定：开启时间缓滞场、重力场锚定或装备以太/虚空相位稳定器官。 */
    public static boolean voidPhaseShearMitigated(Collection<String> installedPaths, Collection<String> tags,
                                                  boolean timeFieldActive, boolean gravityAnchored) {
        if (timeFieldActive || gravityAnchored) return true;
        return installedPaths.contains("aether_phase_engine")
                || installedPaths.contains("gravitic_lattice")
                || installedPaths.contains("void_aspect")
                || installedPaths.contains("void_wings")
                || tags.contains("phase");
    }

    private static void telegraphPulseHunter(ConquestBattle battle, Mob hunter, Collection<ServerPlayer> participants) {
        battle.level().playSound(null, hunter.blockPosition(), SoundEvents.WARDEN_TENDRIL_CLICKS,
                SoundSource.HOSTILE, 0.9F, 1.5F);
        for (ServerPlayer player : participants) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_telegraph"), true);
        }
    }

    public static float adjustIncomingDamageOnMob(Mob victim, float amount) {
        Affix affix = readAffix(victim);
        if (affix == Affix.RESONANCE_BEACON) {
            if (isShieldBroken(victim)) {
                return (float) (amount * 2.50D);
            }
            return (float) (amount * resonanceDamageMultiplier(victim.tickCount));
        }
        if (affix == Affix.PULSE_HUNTER) {
            if (isShieldBroken(victim)) {
                return amount * 1.50F;
            }
        }
        return amount;
    }

    private static void runPulseHunterScan(ConquestBattle battle, Mob hunter, Collection<ServerPlayer> participants) {
        battle.level().playSound(null, hunter.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE,
                SoundSource.HOSTILE, 0.85F, 1.45F);
        for (ServerPlayer player : participants) {
            double horizontalSpeed = horizontalSpeed(player);
            boolean recentAttack = !PlayerBodySignalRuntime.network(player).pulses(BodySignal.ATTACK_REQUEST).isEmpty()
                    || player.swinging;
            boolean silentStealth = hasStealthOrgan(player) && (player.isShiftKeyDown() || horizontalSpeed < PULSE_SPEED_THRESHOLD);
            boolean inTimeField = AetherPhaseTimeFieldRuntime.hasActiveFieldFor(player)
                    || AetherPhaseTimeFieldRuntime.timeScaleFor(hunter) < 0.95D;
            if (pulseHunterHits(horizontalSpeed, recentAttack, silentStealth, inTimeField)) {
                float pulseDmg = battle.budget().rawHit(false, battle.difficulty()) * 0.65F;
                player.hurt(battle.level().damageSources().sonicBoom(hunter), pulseDmg);
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_hit"), true);
            } else if (inTimeField || hunter.distanceToSqr(player) <= 49.0D) {
                hunter.getPersistentData().putLong(SHIELD_BROKEN_KEY, battle.level().getGameTime() + 60L);
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_evaded"), true);
            }
        }
    }

    private static void runResonanceBeaconTick(ConquestBattle battle, Mob beacon,
                                               Collection<Mob> allies, Collection<ServerPlayer> participants) {
        boolean shattered = isShieldBroken(beacon);
        boolean overloaded = shattered || isResonanceOverloaded(beacon.tickCount);
        beacon.setGlowingTag(overloaded);
        beacon.setCustomName(Component.translatable(overloaded
                ? "entity.arsenalgraft.conquest_resonance_beacon_overload"
                : "entity.arsenalgraft.conquest_resonance_beacon_shield", battle.stage(), beacon.getType().getDescription()));
        if (!overloaded) {
            for (Mob ally : allies) {
                if (ally.isAlive() && ally != beacon && ally.getHealth() < ally.getMaxHealth()) {
                    ally.heal(ally.getMaxHealth() * 0.025F);
                }
            }
        } else if (!shattered && Math.floorMod(beacon.tickCount, RESONANCE_PERIOD) < RESONANCE_OVERLOAD_START + 20) {
            battle.level().playSound(null, beacon.blockPosition(), SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.HOSTILE, 1.0F, 1.6F);
            for (ServerPlayer player : participants) {
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.beacon_overload"), true);
            }
        }
    }

    private static void applyAnomalyToPlayer(ConquestBattle battle, ServerPlayer player, AnomalyKind anomaly) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(GRAVITY_BOG_ID);
        HYPOXIC.remove(player.getUUID());
        if (anomaly == AnomalyKind.NONE) return;

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Set<String> paths = new LinkedHashSet<>();
        Set<String> tags = new LinkedHashSet<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            paths.add(mod.getTemplateId().getPath());
            ModificationTemplate template = mod.getTemplate();
            if (template != null) tags.addAll(template.getTags());
        }
        if (anomalyMitigated(anomaly, paths, tags)) return;

        if (anomaly == AnomalyKind.HYPOXIC_PRESSURE) {
            HYPOXIC.add(player.getUUID());
            if (player.getAirSupply() <= 0) {
                player.hurt(battle.level().damageSources().drown(),
                        Math.max(2.0F, battle.budget().rawHit(false, battle.difficulty()) * 0.15F));
            }
        } else if (anomaly == AnomalyKind.GRAVITY_BOG && speed != null) {
            speed.addTransientModifier(new AttributeModifier(GRAVITY_BOG_ID, -0.45D,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static boolean hasStealthOrgan(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            String path = mod.getTemplateId().getPath();
            if (path.equals("silent_veil") || path.equals("earth_vein_drill_spine")) {
                return true;
            }
        }
        return false;
    }
}
