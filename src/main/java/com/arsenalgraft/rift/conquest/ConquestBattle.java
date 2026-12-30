package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.LocalText;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.entity.WildAnomalyEntity;
import com.arsenalgraft.entity.WildAnomalySpec;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 巨构维度同化抽吸 vs 三维度本土生态与天象反抗战。
 *
 * <p>每个维度以完全属于自身世界的生灵、怪物、地貌凝结物与自然天象拼死抵抗巨构的抽吸手术：
 * 主世界调动原野生灵（狼、蜂、羊、牛、雪熊、铁傀儡）与矿洞深暗生物配合山川落雷与盘根树瘤/紫晶/幽匿瘤；
 * 下界调动炽足兽、疣猪兽、猪灵蛮兵、烈焰人与恶魂配合熔岩间歇火柱与机体热压炙烤；
 * 末地调动末影螨、瞬移末影人、开壳失重潜影贝配合黑曜虚空水晶、龙息紫雾与紫颂空间折跃。
 * 且与【世界献祭】严密咬合：已被献祭的物种或法则将永久从该维度的反抗军与环境天灾中缺席。</p>
 */
public final class ConquestBattle {
    public static final String ENTITY_TAG = "arsenalgraft_conquest";
    public static final String ANCHOR_TAG = "ConquestAnchor";
    public static final String APEX_TAG = "ConquestApex";
    public static final int MAX_EXTRACTION_SUBUNITS = 100_000;
    public static final int COAGULATION_ONE_SUBUNITS = 30_000;
    public static final int COAGULATION_TWO_SUBUNITS = 60_000;
    public static final int CRITICAL_PHASE_SUBUNITS = 85_000;

    private static final TicketType<UUID> FRONT_TICKET = TicketType.create("arsenalgraft_conquest_front", UUID::compareTo, 40);
    private static final int CRYSTAL_BONUS = 7_500;
    private static final int RECALL_DROP = 8;
    private static final int FLYER_CEILING = 3;
    private static final double FLYER_LEASH = 8.0D;
    private static final int STALL_RECALL_TICKS = 600;
    private static final int ROTATE_INTERVAL_TICKS = 360;

    private final UUID id = UUID.randomUUID();
    private final CoreRecord core;
    private final ServerLevel level;
    private final List<UUID> party;
    private final Map<UUID, Integer> absent = new HashMap<>();
    private final Set<UUID> withdrawn = new LinkedHashSet<>();
    private final Map<UUID, Mob> units = new LinkedHashMap<>();
    private final Map<UUID, Mob> anchors = new LinkedHashMap<>();
    private UUID apexId;
    private final Set<Entity> projectiles = new LinkedHashSet<>();
    private final Set<ChunkPos> tickets = new LinkedHashSet<>();
    private final ConquestCombat.Budget budget;
    private final ConquestDimensions.Profile profile;
    private final DimensionalEcology.Kind ecologyKind;
    private final Map<UUID, Integer> heavyHits = new HashMap<>();
    private final OpeningDefense opening;
    private List<EntityType<?>> enemyTypes;

    private int elapsed;
    private int phase;
    private int frontRotation;
    private int spawned;
    private int resolved;
    private int prelude = 60;
    private int integrity = 100;
    private int extractionSubunits;
    private int extractionRatePct = 100;
    private int mountainInjections;
    private boolean triggered30;
    private boolean triggered60;
    private boolean triggered85;
    private boolean openingCounterHunterSpawned = false;
    private boolean midCounterHunterSpawned = false;
    private int[] jammedFronts = new int[0];

    // 维度专属天象预警与落点
    private Vec3 hazardPos;
    private int hazardCountdown;

    private int progressTick, progressResolved;
    private double progressHealth;
    private int recalledUnits;
    private boolean done;
    private boolean won;
    private String result = LocalText.encode("message.arsenalgraft.conquest.result_preparing");

    public ConquestBattle(CoreRecord core, ServerLevel level, int stage, List<UUID> party) {
        this.core = core;
        this.level = level;
        this.party = List.copyOf(party);
        DimensionConquest dimState = ConquestSavedData.get(level.getServer()).dimension(core.dimension());
        profile = dimState.profile();
        double rawDifficulty = profile == null ? 1.0D : profile.difficulty();
        budget = ConquestCombat.relayBudget(stage, rawDifficulty);
        opening = OpeningDefense.enabled(core.dimension(), stage) ? new OpeningDefense() : null;
        ecologyKind = DimensionalEcology.kindOf(dimState.source());
        announceFront();
    }

    public UUID id() { return id; }
    public CoreRecord core() { return core; }
    public ServerLevel level() { return level; }
    public List<UUID> party() { return party; }
    public int stage() { return budget.stage(); }
    public int wave() { return phase; }
    public int integrity() { return integrity; }
    public int elapsed() { return elapsed; }
    public int prelude() { return prelude; }
    public int extractionPermille() { return Math.clamp(extractionSubunits / 100, 0, 1000); }
    public void advanceToClimaxForValidation() {
        this.prelude = 0;
        this.triggered30 = true;
        this.triggered60 = true;
        advanceExtraction(CRITICAL_PHASE_SUBUNITS);
    }
    public int extractionRatePct() { return extractionRatePct; }
    public int activeAnchorCount() { return anchors.size(); }
    public boolean hasActiveAnchors() { return !anchors.isEmpty(); }
    public DimensionalEcology.Kind ecologyKind() { return ecologyKind; }
    public int remaining() { return anchors.isEmpty() ? units.size() : anchors.size(); }
    public boolean done() { return done; }
    public boolean won() { return won; }
    public String result() { return result; }
    public ConquestCombat.Budget budget() { return budget; }
    public int recalledUnits() { return recalledUnits; }
    public double difficulty() { return profile == null ? 1 : profile.difficulty(); }
    public Set<UUID> unitIds() { return Set.copyOf(units.keySet()); }
    public static WildAnomalySpec specForCounter(WildAnomalyEntity.CounterModule module) {
        return specForCounter(DimensionalEcology.Kind.OVERWORLD, module);
    }

    public static WildAnomalySpec specForCounter(DimensionalEcology.Kind ecologyKind,
                                                 WildAnomalyEntity.CounterModule module) {
        if (ecologyKind == DimensionalEcology.Kind.NETHER) return WildAnomalySpec.PYROCLAST_CRAB;
        if (ecologyKind == DimensionalEcology.Kind.END) return WildAnomalySpec.PHASE_RAY;
        if (module == null) return WildAnomalySpec.SCRAP_STRIDER;
        return switch (module) {
            case SHATTER_CLAMP -> WildAnomalySpec.SCRAP_STRIDER;
            case CLOT_NEEDLE -> WildAnomalySpec.OSSUARY_STALKER;
            case ARCANE_DAMPENER -> WildAnomalySpec.ASTROLABE_SENTINEL;
            case WING_SHEAR -> WildAnomalySpec.PHASE_RAY;
            case NONE -> WildAnomalySpec.SCRAP_STRIDER;
        };
    }

    public static WildAnomalySpec defaultSpecForEcology(DimensionalEcology.Kind ecologyKind) {
        if (ecologyKind == DimensionalEcology.Kind.NETHER) return WildAnomalySpec.PYROCLAST_CRAB;
        if (ecologyKind == DimensionalEcology.Kind.END) return WildAnomalySpec.PHASE_RAY;
        return WildAnomalySpec.SCRAP_STRIDER;
    }

    public static boolean shouldSpawnConquestCounterHunter(DimensionalEcology.Kind ecologyKind,
                                                           int stage, boolean alreadySpawned) {
        return (ecologyKind == DimensionalEcology.Kind.OVERWORLD
                || ecologyKind == DimensionalEcology.Kind.NETHER
                || ecologyKind == DimensionalEcology.Kind.END)
                && stage >= 1
                && !alreadySpawned;
    }

    public static double counterHunterMinHealth(double addHealth, double difficulty, int partySize, double waveMult) {
        return addHealth * 1.35D * difficulty * ConquestCombat.partyHealth(partySize) * waveMult;
    }

    public boolean heavyHit(ServerPlayer player) { return heavyHits.getOrDefault(player.getUUID(), 0) > 0; }

    private Set<String> worldLosses() {
        return ConquestSavedData.get(level.getServer()).dimension(core.dimension()).losses();
    }

    private DimensionalEcology.BlockerFlavor currentBlockerFlavor() {
        return DimensionalEcology.blockerFlavor(ecologyKind, stage(), worldLosses());
    }

    public void hitPlayer(ServerPlayer player, Mob source, boolean heavy) {
        if (heavy) heavyHits.merge(player.getUUID(), 1, Integer::sum);
        try {
            player.hurt(source.damageSources().mobAttack(source), budget.rawHit(heavy, difficulty()));
        } finally {
            if (heavy) heavyHits.computeIfPresent(player.getUUID(), (id, count) -> count > 1 ? count - 1 : null);
        }
    }

    public List<ServerPlayer> participants() {
        return party.stream().filter(id -> !withdrawn.contains(id)).map(level.getServer().getPlayerList()::getPlayer)
                .filter(player -> player != null && player.isAlive() && !player.isSpectator()
                        && player.serverLevel() == level).toList();
    }

    /** 按阶段与同化深度动态撕开 1~4 条维度反抗战线，告别单门排队刷怪。 */
    public int[] fronts() {
        int desired = desiredFrontCount(stage(), extractionSubunits, party.size());
        int base = 1 + Math.floorMod(frontRotation, 4);
        if (desired <= 1) return new int[]{base};
        if (desired == 2) return new int[]{base, 1 + (base + 1) % 4};
        if (desired == 3) {
            return new int[]{
                    base,
                    1 + base % 4,
                    1 + (base + 1) % 4
            };
        }
        return new int[]{1, 2, 3, 4};
    }

    /** 返回当前最需优先驰援的战线（优先尚存凝结封锁瘤的前线；若主前线已肃清则指向仍有守卫聚集的副前线）。 */
    public int priorityFront() {
        for (Mob blocker : anchors.values()) {
            if (blocker != null && blocker.isAlive() && !blocker.isRemoved()) {
                int af = blocker.getPersistentData().getInt("AnchorFront");
                if (af >= 1 && af <= 4) return af;
            }
        }
        int[] active = fronts();
        int primary = active[0];
        if (active.length <= 1) return primary;
        if (countMobsNearFront(primary) > 0) return primary;
        int bestFront = primary;
        int bestCount = 0;
        for (int i = 1; i < active.length; i++) {
            int c = countMobsNearFront(active[i]);
            if (c > bestCount) {
                bestCount = c;
                bestFront = active[i];
            }
        }
        return bestCount >= 2 ? bestFront : primary;
    }

    private int countMobsNearFront(int front) {
        Vec3 center = Vec3.atBottomCenterOf(core.layout().node(front));
        int count = 0;
        for (Mob mob : units.values()) {
            if (mob != null && mob.isAlive() && mob.position().distanceToSqr(center) <= 64.0D) count++;
        }
        return count;
    }

    static int desiredFrontCount(int stage, int subunits, int partySize) {
        int count;
        if (subunits >= CRITICAL_PHASE_SUBUNITS) {
            count = stage >= 5 ? 4 : stage >= 3 ? 3 : 2;
        } else if (subunits >= COAGULATION_TWO_SUBUNITS) {
            count = stage >= 5 ? 3 : stage >= 2 ? 2 : 1;
        } else if (subunits >= COAGULATION_ONE_SUBUNITS) {
            count = stage >= 2 ? 2 : 1;
        } else if (subunits >= 15_000) {
            count = stage >= 4 ? 2 : 1;
        } else {
            count = 1;
        }
        if (partySize >= 2) count = Math.max(2, count);
        return Math.clamp(count, 1, 4);
    }

    /**
     * 纯函数计算单 tick 抽吸增量（满值 100,000）：
     * 存在维度凝结封锁物时硬锁为 0；各前线按守卫占领堵塞与玩家/副体驻守状态折算效率。
     */
    static int computeExtractionStep(int stage, int activeAnchors, int[] enemyCountsOnFronts,
                                     boolean[] defenderOnFronts) {
        if (activeAnchors > 0 || enemyCountsOnFronts.length == 0) return 0;
        int baseDurationTicks = 1100 + Math.max(0, stage - 1) * 200;
        double basePerTick = (double) MAX_EXTRACTION_SUBUNITS / baseDurationTicks;
        double sumMult = 0.0D;
        for (int i = 0; i < enemyCountsOnFronts.length; i++) {
            int enemies = enemyCountsOnFronts[i];
            boolean guarded = i < defenderOnFronts.length && defenderOnFronts[i];
            double mult;
            if (enemies >= 2 && !guarded) mult = 0.15D;
            else if (enemies >= 2) mult = 0.65D;
            else if (enemies == 1) mult = guarded ? 0.90D : 0.72D;
            else mult = guarded ? 1.30D : 1.00D;
            sumMult += mult;
        }
        double avgMult = sumMult / enemyCountsOnFronts.length;
        return Math.max(1, (int) Math.round(basePerTick * avgMult));
    }

    public void tick() {
        if (done) return;
        elapsed++;
        pruneDeadUnits();
        if (done) return;
        for (UUID id : party) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            boolean inside = player != null && player.isAlive() && player.serverLevel() == level
                    && core.layout().challengeBounds().contains(player.position());
            if (!inside && player != null) ConquestEncounterMechanics.clearPlayer(player);
            int away = inside ? 0 : absent.getOrDefault(id, 0) + 1;
            absent.put(id, away);
            if (away >= ConquestCombat.LEAVE_TICKS) withdrawn.add(id);
        }
        if (party.stream().allMatch(id -> withdrawn.contains(id)
                || level.getServer().getPlayerList().getPlayer(id) != null
                && !level.getServer().getPlayerList().getPlayer(id).isAlive())) {
            finish(false, LocalText.encode("message.arsenalgraft.conquest.result_team_down"));
            return;
        }
        if (elapsed > budget.limitTicks()) {
            finish(false, LocalText.encode("message.arsenalgraft.conquest.result_timeout"));
            return;
        }
        if (!loadFronts()) return;

        projectiles.removeIf(entity -> {
            if (entity.tickCount > 100 || !core.layout().challengeBounds().contains(entity.position())) entity.discard();
            return entity.isRemoved();
        });
        units.values().forEach(mob -> {
            if (ecologyKind != DimensionalEcology.Kind.NETHER) mob.clearFire();
        });
        units.values().forEach(this::keepWithinReach);
        ConquestEncounterMechanics.tickBattle(this, List.copyOf(units.values()));
        for (ServerPlayer sp : participants()) {
            if (ecologyKind == DimensionalEcology.Kind.END) {
                MobEffectInstance lev = sp.getEffect(MobEffects.LEVITATION);
                if (lev != null && lev.getDuration() > 28) {
                    sp.removeEffect(MobEffects.LEVITATION);
                    sp.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 28, 0, false, true));
                }
            }
            if (!sp.getAbilities().flying && sp.getEffect(MobEffects.LEVITATION) == null) {
                Vec3 vel = sp.getDeltaMovement();
                if (vel.y > 0.43D) {
                    sp.setDeltaMovement(vel.x, 0.36D, vel.z);
                    sp.hurtMarked = true;
                }
            }
        }

        if (elapsed % 20 == 0) {
            recallStrayUnits();
            recallStalledUnits();
        }
        if (prelude > 0) {
            prelude--;
            result = LocalText.encode("message.arsenalgraft.conquest.result_next_front", frontLabel(), (prelude + 19) / 20);
            return;
        }
        if (shouldSpawnConquestCounterHunter(ecologyKind, stage(), openingCounterHunterSpawned)) {
            if (spawnConquestCounterHunter()) openingCounterHunterSpawned = true;
        }

        if (elapsed % ROTATE_INTERVAL_TICKS == 0 && fronts().length < 4 && anchors.isEmpty()) {
            frontRotation = (frontRotation + 1) % 4;
            announceFront();
        }

        if (opening != null && !anchors.isEmpty()) {
            Mob dismantled = opening.tick(this, anchors.values());
            if (dismantled != null) {
                killed(dismantled.getUUID());
                dismantled.discard();
                if (done) return;
            }
        }
        tickBlockersAndSovereign();
        tickDimensionalPhenomenon();
        tickAmbientDimensionPressure();
        advanceExtractionAndCheckMilestones();
        if (done) return;

        int spawnInterval = switch (phase) {
            case 0 -> 28;
            case 1 -> 22;
            case 2 -> 18;
            default -> 14;
        };
        int maxDefenders = Math.min(ConquestCombat.MAX_ADDS - 3, 4 + stage() + (party.size() - 1));
        int activeDefenders = Math.max(0, units.size() - anchors.size());
        if (elapsed % spawnInterval == 0 && activeDefenders < maxDefenders && units.size() < ConquestCombat.MAX_ADDS) {
            if (spawnWorldDefender()) spawned++;
        }

        updateStatusLine();
    }

    private void advanceExtractionAndCheckMilestones() {
        int[] activeFronts = fronts();
        int[] enemyCounts = new int[activeFronts.length];
        boolean[] guarded = new boolean[activeFronts.length];
        List<Integer> jammed = new ArrayList<>();
        List<ServerPlayer> players = participants();
        List<BodyHostEntity> squadHosts = level.getEntitiesOfClass(BodyHostEntity.class,
                core.layout().challengeBounds().inflate(16.0D), BodyHostEntity::isAlive);

        for (int i = 0; i < activeFronts.length; i++) {
            int front = activeFronts[i];
            Vec3 nodeCenter = Vec3.atBottomCenterOf(core.layout().node(front));
            int hostileNear = 0;
            for (Mob mob : units.values()) {
                if (anchors.containsKey(mob.getUUID())) continue;
                if (mob.position().distanceToSqr(nodeCenter) <= 23.04D) hostileNear++;
            }
            boolean hasDefender = players.stream().anyMatch(p -> p.position().distanceToSqr(nodeCenter) <= 90.25D)
                    || squadHosts.stream().anyMatch(h -> h.position().distanceToSqr(nodeCenter) <= 90.25D);
            enemyCounts[i] = hostileNear;
            guarded[i] = hasDefender;
            if (hostileNear >= 2 && !hasDefender) jammed.add(front);
        }
        jammedFronts = jammed.stream().mapToInt(Integer::intValue).toArray();

        int baseDurationTicks = 1100 + Math.max(0, stage() - 1) * 200;
        double nominalStep = (double) MAX_EXTRACTION_SUBUNITS / baseDurationTicks;
        int step = computeExtractionStep(stage(), anchors.size(), enemyCounts, guarded);
        extractionRatePct = anchors.isEmpty()
                ? (int) Math.round(step / Math.max(1.0D, nominalStep) * 100.0D)
                : 0;

        if (step > 0) advanceExtraction(step);
    }

    /** 主宰在场时，破晶、清怪与投炉共用半段临界进度，最后一段须坚守或斩首。 */
    static int bonusProgress(int current, int delta, boolean sovereignAlive) {
        int limit = sovereignAlive ? CRITICAL_PHASE_SUBUNITS + CRYSTAL_BONUS : MAX_EXTRACTION_SUBUNITS;
        return Math.clamp(delta, 0, Math.max(0, limit - current));
    }

    /** 破晶进账为 0 时改用无百分比文案，避免动作栏出现 +0.0%。 */
    static net.minecraft.network.chat.MutableComponent anchorBrokenMessage(int remainingAnchors, int gainSubunits) {
        if (gainSubunits <= 0) {
            return remainingAnchors == 0
                    ? Component.translatable("message.arsenalgraft.conquest.anchor_all_cleared_no_gain")
                    : Component.translatable("message.arsenalgraft.conquest.anchor_one_broken_no_gain", remainingAnchors);
        }
        String percent = String.format(java.util.Locale.ROOT, "%.1f", gainSubunits / 1000.0);
        return remainingAnchors == 0
                ? Component.translatable("message.arsenalgraft.conquest.anchor_all_cleared", percent)
                : Component.translatable("message.arsenalgraft.conquest.anchor_one_broken", percent, remainingAnchors);
    }

    private void addExtractionBonus(int delta) {
        advanceExtraction(bonusProgress(extractionSubunits, delta, apexId != null));
    }

    private void advanceExtraction(int delta) {
        if (done || delta <= 0) return;
        int next = extractionSubunits + delta;

        if (!triggered30 && next >= COAGULATION_ONE_SUBUNITS) {
            extractionSubunits = COAGULATION_ONE_SUBUNITS;
            triggered30 = true;
            phase = Math.max(phase, 1);
            triggerWorldBlockade(stage() >= 4 ? 2 : 1, false);
            return;
        }
        if (!triggered60 && next >= COAGULATION_TWO_SUBUNITS) {
            extractionSubunits = COAGULATION_TWO_SUBUNITS;
            triggered60 = true;
            phase = Math.max(phase, 2);
            triggerWorldBlockade(stage() >= 3 ? 2 : 1, false);
            if (stage() >= 2 && shouldSpawnConquestCounterHunter(ecologyKind, stage(), midCounterHunterSpawned)) {
                if (spawnConquestCounterHunter()) midCounterHunterSpawned = true;
            }
            return;
        }
        if (!triggered85 && next >= CRITICAL_PHASE_SUBUNITS) {
            extractionSubunits = CRITICAL_PHASE_SUBUNITS;
            triggered85 = true;
            phase = 3;
            triggerWorldBlockade(stage() >= 4 ? 2 : 1, true);
            spawnDimensionSovereign();
            return;
        }

        extractionSubunits = Math.min(MAX_EXTRACTION_SUBUNITS, next);
        if (extractionSubunits >= MAX_EXTRACTION_SUBUNITS) {
            unleashSuppressionVictory();
        }
    }

    private void triggerWorldBlockade(int count, boolean criticalClimax) {
        int[] active = fronts();
        int spawnedBlockers = 0;
        DimensionalEcology.BlockerFlavor flavor = currentBlockerFlavor();
        for (int i = 0; i < count; i++) {
            evictRegularDefenderForMilestoneIfFull();
            int front = active[i % active.length];
            if (spawnDimensionBlocker(front, flavor)) spawnedBlockers++;
        }
        int reserveForSovereign = criticalClimax ? 1 : 0;
        for (int i = 0; i < Math.min(3, 1 + stage() / 2) && units.size() < ConquestCombat.MAX_ADDS - reserveForSovereign; i++) {
            if (spawnWorldDefender()) spawned++;
        }
        Vec3 center = Vec3.atCenterOf(core.layout().center());
        var sound = switch (ecologyKind) {
            case OVERWORLD -> criticalClimax ? SoundEvents.WARDEN_ROAR : SoundEvents.TRIDENT_THUNDER.value();
            case NETHER -> criticalClimax ? SoundEvents.WITHER_SPAWN : SoundEvents.BLAZE_SHOOT;
            case END -> criticalClimax ? SoundEvents.ENDER_DRAGON_GROWL : SoundEvents.END_PORTAL_SPAWN;
            case CUSTOM -> SoundEvents.RESPAWN_ANCHOR_CHARGE;
        };
        level.playSound(null, core.layout().center(), sound, SoundSource.HOSTILE, 1.25F, criticalClimax ? 0.9F : 1.1F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y + 1.5, center.z,
                36, 1.4, 1.4, 1.4, 0.25);

        Component blockerName = Component.translatable(flavor.nameKey(), stage());
        String msgKey = criticalClimax
                ? "message.arsenalgraft.conquest.phase_critical_ecology"
                : "message.arsenalgraft.conquest.phase_blockade_ecology";
        for (ServerPlayer player : participants()) {
            Component msg = Component.translatable(msgKey, Math.max(1, spawnedBlockers), blockerName)
                    .withStyle(criticalClimax ? ChatFormatting.RED : ChatFormatting.GOLD);
            player.displayClientMessage(msg, true);
            player.sendSystemMessage(msg);
            if (opening != null && spawnedBlockers > 0) {
                player.sendSystemMessage(Component.translatable("opening.arsenalgraft.crystal").withStyle(ChatFormatting.AQUA));
            }
            ConquestRuntime.sync(player);
        }
    }

    /** 维度本土封锁物特效：主世界树根缠绕/幽匿失明、下界熔岩灼热抬升机体 HEAT、末地紫颂空间牵引。 */
    private void tickBlockersAndSovereign() {
        DimensionalEcology.BlockerFlavor flavor = currentBlockerFlavor();
        Set<String> losses = worldLosses();

        for (Mob blocker : List.copyOf(anchors.values())) {
            if (!blocker.isAlive() || blocker.isRemoved()) continue;
            Vec3 pos = blocker.position();
            if (elapsed % 8 == 0) {
                switch (flavor) {
                    case ROOT_TUMOR -> {
                        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.x, pos.y + 0.8, pos.z, 5, 0.55, 0.45, 0.55, 0.02);
                        level.sendParticles(ParticleTypes.CHERRY_LEAVES, pos.x, pos.y + 1.2, pos.z, 3, 0.6, 0.4, 0.6, 0.02);
                    }
                    case GEODE_CLUSTER -> {
                        level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.9, pos.z, 4, 0.45, 0.5, 0.45, 0.02);
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y + 0.8, pos.z, 6, 0.45, 0.45, 0.45, 0.04);
                    }
                    case SCULK_SHRIEKER_NODE -> {
                        level.sendParticles(ParticleTypes.SCULK_SOUL, pos.x, pos.y + 0.9, pos.z, 5, 0.5, 0.5, 0.5, 0.02);
                        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 0.6, pos.z, 4, 0.4, 0.4, 0.4, 0.01);
                    }
                    case MAGMA_VENT -> {
                        level.sendParticles(ParticleTypes.LAVA, pos.x, pos.y + 0.9, pos.z, 4, 0.4, 0.5, 0.4, 0.03);
                        level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.8, pos.z, 8, 0.5, 0.6, 0.5, 0.03);
                    }
                    case SOUL_TOTEM -> {
                        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 0.9, pos.z, 7, 0.45, 0.6, 0.45, 0.02);
                        level.sendParticles(ParticleTypes.SOUL, pos.x, pos.y + 0.8, pos.z, 3, 0.4, 0.4, 0.4, 0.02);
                    }
                    case OBSIDIAN_VOID_CRYSTAL -> {
                        level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 1.0, pos.z, 12, 0.5, 0.6, 0.5, 0.25);
                        level.sendParticles(ParticleTypes.DRAGON_BREATH, pos.x, pos.y + 0.7, pos.z, 4, 0.45, 0.45, 0.45, 0.01);
                    }
                }
            }

            if (elapsed % 30 == 0) {
                for (Mob ally : units.values()) {
                    if (ally == blocker || anchors.containsKey(ally.getUUID()) || !ally.isAlive()) continue;
                    if (ally.distanceToSqr(blocker) <= 81.0D) {
                        ally.heal(ally.getMaxHealth() * 0.03F);
                        ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 35, 0, true, false));
                    }
                }
                for (ServerPlayer player : participants()) {
                    if (player.distanceToSqr(blocker) > 56.25D) continue; // 7.5m 领域压迫
                    switch (flavor) {
                        case ROOT_TUMOR -> {
                            // 盘根古树瘤：老树盘根缠绕双腿
                            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 1, true, true));
                        }
                        case SCULK_SHRIEKER_NODE -> {
                            if (!losses.contains("sculk_memory")) {
                                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, true, false));
                            }
                        }
                        case MAGMA_VENT, SOUL_TOTEM -> {
                            // 下界喷口直接烘烤抬升玩家机体的热负载信号 HEAT
                            if (!WorldPartBenefits.active(player, "ancient_debris")
                                    && !WorldPartBenefits.active(player, "blaze_life")
                                    && !losses.contains("blaze_life")) {
                                PlayerBodySignalRuntime.network(player).addDecayingState(
                                        BodySignal.HEAT, 7.0D, "nether_vent", null);
                            }
                        }
                        case OBSIDIAN_VOID_CRYSTAL -> {
                            // 末地黑曜水晶：空间引力把守军往晶核外侧拉扯（开启时间缓滞或引力锚可免疫）
                            if (!losses.contains("chorus_growth") && !losses.contains("end_stone")
                                    && !AetherPhaseTimeFieldRuntime.hasActiveFieldFor(player)
                                    && !WorldPartBenefits.active(player, "soul_sand")) {
                                Vec3 pull = pos.subtract(player.position());
                                Vec3 dir = pull.horizontalDistanceSqr() > 1e-4
                                        ? new Vec3(pull.x, 0, pull.z).normalize() : Vec3.ZERO;
                                player.push(dir.x * 0.35D, 0.08D, dir.z * 0.35D);
                                player.hurtMarked = true;
                            }
                        }
                        default -> {}
                    }
                }
            }
        }

        if (apexId != null) {
            Mob apex = units.get(apexId);
            if (apex != null && apex.isAlive()) {
                if (apex instanceof Warden warden && elapsed % 40 == 0) {
                    for (ServerPlayer player : participants()) {
                        warden.increaseAngerAt(player, 100, false);
                    }
                }
                if (elapsed % 120 == 0) {
                    Vec3 center = apex.position();
                    level.playSound(null, apex.blockPosition(),
                            ecologyKind == DimensionalEcology.Kind.NETHER ? SoundEvents.BLAZE_SHOOT
                                    : ecologyKind == DimensionalEcology.Kind.END ? SoundEvents.ENDERMAN_SCREAM
                                    : SoundEvents.WARDEN_SONIC_BOOM,
                            SoundSource.HOSTILE, 0.95F, 1.15F);
                    for (int i = 0; i < 20; i++) {
                        double angle = i * Math.PI / 10.0D;
                        var particle = ecologyKind == DimensionalEcology.Kind.NETHER ? ParticleTypes.FLAME
                                : ecologyKind == DimensionalEcology.Kind.END ? ParticleTypes.DRAGON_BREATH
                                : ParticleTypes.CLOUD;
                        level.sendParticles(particle,
                                center.x + Math.cos(angle) * 3.2D, center.y + 0.4D, center.z + Math.sin(angle) * 3.2D,
                                2, 0.1, 0.1, 0.1, 0.04);
                    }
                    for (ServerPlayer player : participants()) {
                        if (player.distanceToSqr(apex) <= 25.0D && !WorldPartBenefits.active(player, "soul_sand")) {
                            Vec3 push = player.position().subtract(center);
                            Vec3 horiz = new Vec3(push.x, 0, push.z);
                            Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
                            player.push(dir.x * 0.80D, 0.26D, dir.z * 0.80D);
                            player.hurtMarked = true;
                        }
                    }
                }
            }
        }
    }

    /**
     * 三维度专属自然天象与法则反扑（S2+ 开启）：
     * 主世界：狂风落雷劈向走廊；
     * 下界：甲板间歇熔岩火柱喷发 + 热压（献祭烈焰人后熄灭）；
     * 末地：龙息腐蚀紫雾圈 + 紫颂空间折跃移位（献祭紫颂/末地石或开启时间缓滞场可定住空间）。
     */
    /**
     * 高维常态环境压制（下界 S1+ 裂隙热对流、末地 S1+ 虚空相位剪切）：
     * 让跨维远征从 S1 起就必须针对当地物理环境调整机体回路（散热/蒸汽转化或时间场/相位锚定）。
     */
    private void tickAmbientDimensionPressure() {
        if (elapsed % 20 != 0) return;
        if (ecologyKind != DimensionalEcology.Kind.NETHER && ecologyKind != DimensionalEcology.Kind.END) return;
        List<ServerPlayer> players = participants();
        if (players.isEmpty()) return;
        Set<String> losses = worldLosses();

        for (ServerPlayer p : players) {
            var modData = p.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            java.util.Set<String> paths = new java.util.LinkedHashSet<>();
            java.util.Set<String> tags = new java.util.LinkedHashSet<>();
            for (var mod : modData.getAllModifications()) {
                if (!mod.isActive()) continue;
                paths.add(mod.getTemplateId().getPath());
                var tpl = mod.getTemplate();
                if (tpl != null) tags.addAll(tpl.getTags());
            }

            if (ecologyKind == DimensionalEcology.Kind.NETHER) {
                if (losses.contains("blaze_life")
                        || WorldPartBenefits.active(p, "ancient_debris")
                        || WorldPartBenefits.active(p, "blaze_life")
                        || ConquestEncounterMechanics.netherThermalMitigated(paths, tags)) {
                    continue;
                }
                double ambientHeat = 2.8D + stage() * 0.65D;
                PlayerBodySignalRuntime.network(p).addDecayingState(
                        BodySignal.HEAT, ambientHeat, "nether_rift_convection", null);
            } else if (ecologyKind == DimensionalEcology.Kind.END) {
                var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed == null) continue;
                speed.removeModifier(ConquestEncounterMechanics.VOID_PHASE_SHEAR_ID);
                if (losses.contains("end_stone") || losses.contains("chorus_growth")
                        || WorldPartBenefits.active(p, "soul_sand")) {
                    continue;
                }
                boolean inTimeField = AetherPhaseTimeFieldRuntime.hasActiveFieldFor(p);
                boolean inGrav = ArcaneRuntime.isInsideGravityField(p);
                if (!ConquestEncounterMechanics.voidPhaseShearMitigated(paths, tags, inTimeField, inGrav)) {
                    speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                            ConquestEncounterMechanics.VOID_PHASE_SHEAR_ID, -0.18D,
                            net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
            }
        }
    }

    private void tickDimensionalPhenomenon() {
        if (ecologyKind == DimensionalEcology.Kind.OVERWORLD && stage() < 2) return;
        List<ServerPlayer> players = participants();
        if (players.isEmpty()) return;
        Set<String> losses = worldLosses();

        if (hazardCountdown > 0 && hazardPos != null) {
            hazardCountdown--;
            var ringParticle = switch (ecologyKind) {
                case OVERWORLD -> ParticleTypes.ELECTRIC_SPARK;
                case NETHER -> ParticleTypes.LAVA;
                case END -> ParticleTypes.DRAGON_BREATH;
                case CUSTOM -> ParticleTypes.CRIT;
            };
            if (hazardCountdown % 3 == 0) {
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6.0D;
                    level.sendParticles(ringParticle,
                            hazardPos.x + Math.cos(a) * 2.2D, hazardPos.y + 0.15D, hazardPos.z + Math.sin(a) * 2.2D,
                            1, 0.05, 0.05, 0.05, 0.01);
                }
            }
            if (hazardCountdown == 0) {
                detonateDimensionalPhenomenon(hazardPos, players, losses);
                hazardPos = null;
            }
            return;
        }

        int period = Math.max(90, 170 - stage() * 14);
        if (elapsed % period != 0) return;
        if (ecologyKind == DimensionalEcology.Kind.NETHER && losses.contains("blaze_life")) return;

        ServerPlayer target = players.get((elapsed / period) % players.size());
        hazardPos = target.position();
        hazardCountdown = 28; // 1.4 秒地面预警圈
        var cue = switch (ecologyKind) {
            case OVERWORLD -> SoundEvents.LIGHTNING_BOLT_THUNDER;
            case NETHER -> SoundEvents.FIRECHARGE_USE;
            case END -> SoundEvents.ENDERMAN_TELEPORT;
            case CUSTOM -> SoundEvents.BEACON_AMBIENT;
        };
        level.playSound(null, BlockPos.containing(hazardPos), cue, SoundSource.WEATHER, 0.7F, 1.55F);
    }

    private void detonateDimensionalPhenomenon(Vec3 at, List<ServerPlayer> players, Set<String> losses) {
        float baseHit = budget.rawHit(false, difficulty()) * 0.55F;
        switch (ecologyKind) {
            case OVERWORLD -> {
                // 纯视觉闪电链（setVisualOnly 不烧掉落物、不起火毁块）+ 雷击麻痹冲击
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                if (bolt != null) {
                    bolt.moveTo(at.x, at.y, at.z);
                    bolt.setVisualOnly(true);
                    level.addFreshEntity(bolt);
                }
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.8, at.z, 28, 1.1, 1.2, 1.1, 0.2);
                for (ServerPlayer p : players) {
                    if (p.position().distanceToSqr(at) <= 5.76D) {
                        p.hurt(level.damageSources().lightningBolt(), baseHit);
                    }
                }
            }
            case NETHER -> {
                // 间歇熔岩火柱喷发 + 热负载注入
                level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE.value(),
                        SoundSource.HOSTILE, 0.85F, 1.3F);
                level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 1.5, at.z, 42, 0.8, 1.8, 0.8, 0.08);
                level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.8, at.z, 18, 0.8, 1.0, 0.8, 0.05);
                for (ServerPlayer p : players) {
                    if (p.position().distanceToSqr(at) <= 5.76D && !WorldPartBenefits.active(p, "blaze_life")) {
                        p.hurt(level.damageSources().onFire(), baseHit);
                        p.push(0.0D, 0.20D, 0.0D);
                        p.hurtMarked = true;
                        if (!WorldPartBenefits.active(p, "ancient_debris")) {
                            PlayerBodySignalRuntime.network(p).addDecayingState(
                                    BodySignal.HEAT, 12.0D, "nether_geyser", null);
                        }
                    }
                }
            }
            case END -> {
                // 龙息紫雾爆发 + 紫颂空间折跃（强制把未开时间缓滞/引力锚的守军横向折跃移位）
                level.playSound(null, BlockPos.containing(at), SoundEvents.CHORUS_FRUIT_TELEPORT,
                        SoundSource.HOSTILE, 1.1F, 0.9F);
                level.sendParticles(ParticleTypes.DRAGON_BREATH, at.x, at.y + 0.6, at.z, 36, 1.4, 0.5, 1.4, 0.03);
                level.sendParticles(ParticleTypes.PORTAL, at.x, at.y + 1.0, at.z, 28, 1.1, 1.0, 1.1, 0.35);
                for (ServerPlayer p : players) {
                    if (p.position().distanceToSqr(at) <= 6.25D) {
                        p.hurt(level.damageSources().magic(), baseHit * 0.85F);
                        if (!losses.contains("chorus_growth") && !losses.contains("end_stone")
                                && !AetherPhaseTimeFieldRuntime.hasActiveFieldFor(p)
                                && !ArcaneRuntime.isInsideGravityField(p)
                                && !WorldPartBenefits.active(p, "soul_sand")) {
                            tryChorusDisplacePlayer(p);
                        }
                    }
                }
            }
            case CUSTOM -> {}
        }
    }

    private void tryChorusDisplacePlayer(ServerPlayer player) {
        BlockPos node = core.layout().node(fronts()[0]);
        Vec3 toNode = Vec3.atBottomCenterOf(node).subtract(player.position());
        Vec3 tangent = toNode.horizontalDistanceSqr() > 1e-3
                ? new Vec3(-toNode.z, 0, toNode.x).normalize() : new Vec3(1, 0, 0);
        double side = (elapsed % 2 == 0 ? 1.0D : -1.0D) * 3.2D;
        Vec3 dest = player.position().add(tangent.x * side, 0.1D, tangent.z * side);
        BlockPos destBlock = BlockPos.containing(dest);
        if (!level.getBlockState(destBlock.below()).isAir()
                && level.noCollision(player, player.getBoundingBox().move(dest.subtract(player.position())))) {
            player.teleportTo(dest.x, dest.y, dest.z);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.end_chorus_warped")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
    }

    /** 投炉每场至多两次，每次最多推进 10% 同化并修复 15 点完整度。 */
    public boolean injectMountainBallast(int blocks) {
        if (done || mountainInjections >= 2) return false;
        mountainInjections++;
        integrity = Math.min(100, integrity + 15);
        Vec3 center = Vec3.atCenterOf(core.layout().center());
        level.sendParticles(ParticleTypes.SONIC_BOOM, center.x, center.y + 1.4, center.z, 3, 0.5, 0.5, 0.5, 0.0);
        for (Mob mob : units.values()) {
            if (anchors.containsKey(mob.getUUID()) || !mob.isAlive()) continue;
            Vec3 away = mob.position().subtract(center);
            Vec3 dir = away.horizontalDistanceSqr() > 1e-4 ? new Vec3(away.x, 0, away.z).normalize() : new Vec3(1, 0, 0);
            mob.push(dir.x * 0.9D, 0.35D, dir.z * 0.9D);
        }
        addExtractionBonus(10_000);
        return true;
    }

    private void updateStatusLine() {
        String pct = String.format(java.util.Locale.ROOT, "%.1f", extractionPermille() / 10.0F);
        if (!anchors.isEmpty()) {
            result = LocalText.encode("message.arsenalgraft.conquest.result_anchor_locked", anchors.size(), pct);
        } else if (phase >= 3) {
            result = LocalText.encode("message.arsenalgraft.conquest.result_critical_extraction", pct);
        } else if (jammedFronts.length > 0) {
            result = LocalText.encode("message.arsenalgraft.conquest.result_jammed_extraction", pct, extractionRatePct);
        } else {
            result = LocalText.encode("message.arsenalgraft.conquest.result_extracting", pct, extractionRatePct);
        }
    }

    private void unleashSuppressionVictory() {
        Vec3 center = Vec3.atCenterOf(core.layout().center());
        level.playSound(null, core.layout().center(), SoundEvents.TRIDENT_THUNDER.value(),
                SoundSource.BLOCKS, 1.4F, 1.05F);
        level.playSound(null, core.layout().center(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS, 1.4F, 1.25F);
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y + 2.0, center.z, 4, 0.5, 0.5, 0.5, 0.0);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + 1.5, center.z, 80, 3.0, 4.0, 3.0, 0.25);
        for (int nodeIdx = 1; nodeIdx <= 4; nodeIdx++) {
            Vec3 np = Vec3.atCenterOf(core.layout().node(nodeIdx));
            level.sendParticles(ParticleTypes.SONIC_BOOM, np.x, np.y + 1.2, np.z, 2, 0.4, 0.4, 0.4, 0.0);
            level.sendParticles(ParticleTypes.END_ROD, np.x, np.y + 1.0, np.z, 32, 1.5, 1.5, 1.5, 0.18);
        }
        finish(true, LocalText.encode("message.arsenalgraft.conquest.result_won", stage()));
    }

    /** 恶魂、幻翼、蜜蜂、恼鬼等飞行/悬浮生灵统一拴在当前前线节点够得着的高度与半径内。 */
    private void keepWithinReach(Mob mob) {
        if (anchors.containsKey(mob.getUUID())) return;
        EntityType<?> t = mob.getType();
        boolean aerial = mob instanceof net.minecraft.world.entity.FlyingMob
                || t == EntityType.BEE || t == EntityType.VEX || t == EntityType.BLAZE;
        if (!aerial) return;
        BlockPos node = core.layout().node(fronts()[0]);
        for (int front : fronts()) {
            BlockPos other = core.layout().node(front);
            if (mob.distanceToSqr(Vec3.atCenterOf(other)) < mob.distanceToSqr(Vec3.atCenterOf(node))) node = other;
        }
        Vec3 held = tether(mob.position(), node);
        if (held.equals(mob.position())) return;
        mob.setPos(held.x, held.y, held.z);
        mob.setDeltaMovement(Vec3.ZERO);
    }

    /** 水平收进节点周围的拴绳半径,高度压到地面上方三格以内;范围内的位置原样返回。 */
    static Vec3 tether(Vec3 position, BlockPos node) {
        double dx = position.x - (node.getX() + 0.5D), dz = position.z - (node.getZ() + 0.5D);
        double distance = Math.sqrt(dx * dx + dz * dz);
        double scale = distance > FLYER_LEASH ? FLYER_LEASH / distance : 1.0D;
        double y = Math.min(position.y, node.getY() + FLYER_CEILING);
        if (scale == 1.0D && y == position.y) return position;
        return new Vec3(node.getX() + 0.5D + dx * scale, y, node.getZ() + 0.5D + dz * scale);
    }

    private void recallStalledUnits() {
        double health = 0;
        for (Mob mob : units.values()) health += mob.getHealth();
        boolean progressed = prelude > 0 || units.isEmpty() || resolved != progressResolved || health < progressHealth - 0.5D;
        progressResolved = resolved;
        progressHealth = progressed ? health : Math.max(progressHealth, health);
        if (progressed) progressTick = elapsed;
        if (progressed || elapsed - progressTick < STALL_RECALL_TICKS) return;
        BlockPos node = core.layout().node(fronts()[0]);
        for (Mob mob : units.values()) {
            if (anchors.containsKey(mob.getUUID()) || mob.getType() == EntityType.SHULKER) continue;
            mob.teleportTo(node.getX() + 0.5, node.getY() + 0.1, node.getZ() + 0.5);
            mob.resetFallDistance();
            recalledUnits++;
        }
        progressTick = elapsed;
    }

    private void recallStrayUnits() {
        BlockPos node = core.layout().node(fronts()[0]);
        for (Mob mob : units.values()) {
            if (anchors.containsKey(mob.getUUID())) continue;
            if (!strayed(mob.position(), node, core.layout().challengeBounds())) continue;
            mob.teleportTo(node.getX() + 0.5, node.getY() + 0.1, node.getZ() + 0.5);
            mob.resetFallDistance();
            recalledUnits++;
        }
    }

    /** 掉下前线或飞出镇守区域（如恶魂）的单位够不着，会把这一波拖到超时。 */
    static boolean strayed(Vec3 position, BlockPos node, AABB bounds) {
        return position.y < node.getY() - RECALL_DROP || !bounds.contains(position);
    }

    private boolean loadFronts() {
        Set<ChunkPos> next = new LinkedHashSet<>();
        boolean ready = true;
        for (int front : fronts()) {
            BlockPos pos = core.layout().node(front);
            ChunkPos chunk = new ChunkPos(pos);
            next.add(chunk);
            level.getChunkSource().addRegionTicket(FRONT_TICKET, chunk, 2, id);
            ready &= level.hasChunkAt(pos);
        }
        for (ChunkPos previous : tickets) if (!next.contains(previous)) {
            level.getChunkSource().removeRegionTicket(FRONT_TICKET, previous, 2, id);
        }
        tickets.clear();
        tickets.addAll(next);
        return ready;
    }

    private boolean spawnDimensionBlocker(int front, DimensionalEcology.BlockerFlavor flavor) {
        BlockPos node = core.layout().node(front);
        EntityType<? extends Mob> chassis = (ecologyKind == DimensionalEcology.Kind.NETHER)
                ? EntityType.MAGMA_CUBE : EntityType.SLIME;
        Mob mob = chassis.create(level);
        if (mob == null) return false;
        CompoundTag sizeTag = new CompoundTag();
        mob.addAdditionalSaveData(sizeTag);
        sizeTag.putInt("Size", 0);
        mob.readAdditionalSaveData(sizeTag);

        if (mob.getAttribute(Attributes.SCALE) != null) {
            mob.getAttribute(Attributes.SCALE).setBaseValue(2.35D);
        }
        mob.refreshDimensions();

        Vec3 direction = Vec3.atCenterOf(node).subtract(Vec3.atCenterOf(core.layout().center())).normalize();
        boolean placed = false;
        for (int attempt = 0; attempt < 9; attempt++) {
            double ahead = 1.9D - (attempt / 3) * 1.0D;
            double sideways = ((attempt % 3) - 1) * 1.15D;
            Vec3 at = Vec3.atBottomCenterOf(node).add(
                    direction.x * ahead + direction.z * sideways,
                    0.25D,
                    direction.z * ahead - direction.x * sideways);
            mob.moveTo(at.x, at.y, at.z, 0, 0);
            if (level.noCollision(mob)) {
                placed = true;
                break;
            }
        }
        if (!placed) {
            mob.moveTo(node.getX() + 0.5D, node.getY() + 0.35D, node.getZ() + 0.5D, 0, 0);
        }

        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setSilent(true);
        mob.setGlowingTag(true);
        mob.addTag(ENTITY_TAG);
        mob.getPersistentData().putUUID("ConquestBattle", id);
        mob.getPersistentData().putBoolean(ANCHOR_TAG, true);
        mob.getPersistentData().putInt("AnchorFront", front);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);

        double anchorHp = Math.max(120.0D, budget.bossHealth() * 0.28D)
                * difficulty() * ConquestCombat.partyHealth(party.size())
                * com.arsenalgraft.config.ArsenalConfig.conquestWaveMultiplier();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(anchorHp);
        mob.setHealth((float) anchorHp);
        if (mob.getAttribute(Attributes.ARMOR) != null) mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0D);

        mob.setCustomName(Component.translatable(flavor.nameKey(), stage()));
        mob.setCustomNameVisible(true);
        if (!level.addFreshEntity(mob)) return false;
        units.put(mob.getUUID(), mob);
        anchors.put(mob.getUUID(), mob);
        return true;
    }

    /** 当战场实体已达 MAX_ADDS 上限时，腾退一只最早生成的普通护界生灵，确保封锁瘤与护界主宰必定降临且总实体不越界。 */
    private void evictRegularDefenderForMilestoneIfFull() {
        while (units.size() >= ConquestCombat.MAX_ADDS) {
            UUID victimId = null;
            for (var entry : units.entrySet()) {
                UUID uid = entry.getKey();
                if (!anchors.containsKey(uid) && !uid.equals(apexId)
                        && !entry.getValue().getPersistentData().getBoolean("ConquestCounterHunter")) {
                    victimId = uid;
                    break;
                }
            }
            if (victimId == null) break;
            Mob victim = units.remove(victimId);
            if (victim != null) victim.discard();
        }
    }

    private boolean spawnDimensionSovereign() {
        evictRegularDefenderForMilestoneIfFull();
        int front = fronts()[0];
        BlockPos node = core.layout().node(front);
        EntityType<?> sovereignType = DimensionalEcology.chooseSovereignType(
                ecologyKind, stage(), worldLosses(), level.isRaining(), enemyPool());
        Entity entity = sovereignType.create(level);
        if (!(entity instanceof Mob mob)) return false;

        Vec3 direction = Vec3.atCenterOf(node).subtract(Vec3.atCenterOf(core.layout().center())).normalize();
        if (mob.getAttribute(Attributes.SCALE) != null) {
            double scale = (sovereignType == EntityType.WARDEN || sovereignType == EntityType.RAVAGER
                    || sovereignType == EntityType.IRON_GOLEM) ? 1.35D : 2.05D;
            mob.getAttribute(Attributes.SCALE).setBaseValue(scale);
        }
        mob.refreshDimensions();
        boolean space = false;
        for (int attempt = 0; attempt < 15; attempt++) {
            double ahead = 2.4 - (attempt % 3) * 1.1;
            double sideways = attempt < 3 ? 0.0 : ((attempt % 5) - 2) * 0.55;
            Vec3 at = Vec3.atBottomCenterOf(node).add(direction.x * ahead + direction.z * sideways,
                    0.1, direction.z * ahead - direction.x * sideways);
            mob.moveTo(at.x, at.y, at.z, 0, 0);
            if (level.noCollision(mob) && !level.getBlockState(mob.blockPosition().below()).isAir()) {
                space = true;
                break;
            }
        }
        if (!space) mob.moveTo(node.getX() + 0.5D, node.getY() + 0.1D, node.getZ() + 0.5D, 0, 0);

        mob.addTag(ENTITY_TAG);
        mob.getPersistentData().putUUID("ConquestBattle", id);
        mob.getPersistentData().putBoolean(APEX_TAG, true);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        mob.setGlowingTag(true);

        double health = budget.bossHealth() * 0.78D
                * difficulty() * ConquestCombat.partyHealth(party.size())
                * com.arsenalgraft.config.ArsenalConfig.conquestWaveMultiplier();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        mob.setHealth((float) health);
        if (mob.getAttribute(Attributes.ARMOR) != null) mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0D);

        if (mob instanceof Warden warden) {
            for (ServerPlayer player : participants()) {
                warden.increaseAngerAt(player, 150, true);
            }
        }
        if (DimensionalEcology.needsWorldDefenderAi(sovereignType)) {
            mob.goalSelector.addGoal(0, new WorldDefenderGoal(mob, this));
        }
        mob.goalSelector.addGoal(1, new CoreHeavyGoal(mob, this, front, true, true));
        mob.goalSelector.addGoal(2, new CoreAssaultGoal(mob, this, front, true, true));
        mob.setCustomName(DimensionalEcology.nativeDefenderTitle(ecologyKind, stage(), mob, true, true));
        mob.setCustomNameVisible(true);
        if (!level.addFreshEntity(mob)) return false;
        units.put(mob.getUUID(), mob);
        apexId = mob.getUUID();
        return true;
    }

    private boolean spawnConquestCounterHunter() {
        List<ServerPlayer> activePlayers = participants();
        List<InstalledModification> allMods = new ArrayList<>();
        for (ServerPlayer player : activePlayers) {
            allMods.addAll(player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications());
        }
        WildAnomalySpec fallbackSpec = defaultSpecForEcology(ecologyKind);
        WildAnomalyEntity.CounterModule module = WildAnomalyEntity.selectCounterFor(
                allMods, fallbackSpec, true);
        if (ecologyKind == DimensionalEcology.Kind.END) {
            for (ServerPlayer player : activePlayers) {
                if (player.getAbilities().flying || player.isFallFlying()
                        || player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().stream()
                        .anyMatch(m -> m.isActive() && WildAnomalyEntity.isFlightOrMobilityOrgan(m.getTemplateId(),
                                m.getTemplate() == null ? Set.of() : m.getTemplate().getTags()))) {
                    module = WildAnomalyEntity.CounterModule.WING_SHEAR;
                    break;
                }
            }
        }
        WildAnomalySpec hunterSpec = specForCounter(ecologyKind, module);
        WildAnomalyEntity hunter = ArsenalEntityTypes.anomalyType(hunterSpec).get().create(level);
        if (hunter == null) return false;
        evictRegularDefenderForMilestoneIfFull();

        int front = fronts()[0];
        BlockPos node = core.layout().node(front);
        Vec3 direction = Vec3.atCenterOf(node).subtract(Vec3.atCenterOf(core.layout().center())).normalize();
        hunter.refreshDimensions();
        double yOffset = hunterSpec.hovering() ? 1.35D : 0.1D;
        boolean space = false;
        for (int attempt = 0; attempt < 15; attempt++) {
            double ahead = 2.6 - (attempt % 3) * 1.1;
            double sideways = attempt < 3 ? 0.0 : ((attempt % 5) - 2) * 0.55;
            Vec3 at = Vec3.atBottomCenterOf(node).add(direction.x * ahead + direction.z * sideways,
                    yOffset, direction.z * ahead - direction.x * sideways);
            hunter.moveTo(at.x, at.y, at.z, 0, 0);
            if (level.noCollision(hunter) && !level.getBlockState(BlockPos.containing(at.x, node.getY() - 0.5, at.z)).isAir()) {
                space = true;
                break;
            }
        }
        if (!space) hunter.moveTo(node.getX() + 0.5D, node.getY() + yOffset, node.getZ() + 0.5D, 0, 0);

        hunter.addTag(ENTITY_TAG);
        hunter.getPersistentData().putUUID("ConquestBattle", id);
        hunter.getPersistentData().putBoolean("ConquestCounterHunter", true);
        hunter.getPersistentData().putString("ConquestCounterDim", core.dimension().toString());
        hunter.getPersistentData().putInt("ConquestCounterStage", stage());
        hunter.setPersistenceRequired();
        hunter.setCanPickUpLoot(false);
        hunter.goalSelector.addGoal(2, new CoreAssaultGoal(hunter, this, front, false, true));
        if (!level.addFreshEntity(hunter)) return false;
        units.put(hunter.getUUID(), hunter);
        hunter.applyCounterGraft(module, true, activePlayers.isEmpty() ? null : activePlayers.getFirst());
        double minHp = counterHunterMinHealth(budget.addHealth(), difficulty(), party.size(),
                com.arsenalgraft.config.ArsenalConfig.conquestWaveMultiplier());
        var maxHpAttr = hunter.getAttribute(Attributes.MAX_HEALTH);
        if (maxHpAttr != null && maxHpAttr.getBaseValue() < minHp) {
            maxHpAttr.setBaseValue(minHp);
            hunter.setHealth((float) minHp);
        }
        return true;
    }

    private boolean spawnWorldDefender() {
        int[] activeFronts = fronts();
        int front = activeFronts[spawned % activeFronts.length];
        BlockPos node = core.layout().node(front);
        List<EntityType<?>> roster = DimensionalEcology.stageRoster(
                ecologyKind, stage(), worldLosses(), level.isRaining(), enemyPool());
        EntityType<?> type = roster.isEmpty() ? ArsenalEntityTypes.MECHANICAL_AUTOMATON.get()
                : roster.get((spawned + phase) % roster.size());
        Entity entity = type.create(level);
        if (!(entity instanceof Mob mob)) return false;

        if (type == EntityType.SLIME || type == EntityType.MAGMA_CUBE) {
            CompoundTag sizeTag = new CompoundTag();
            mob.addAdditionalSaveData(sizeTag);
            sizeTag.putInt("Size", 1); // 中小型，避免超大碰撞盒卡走廊或无限分裂刷屏
            mob.readAdditionalSaveData(sizeTag);
        }

        Vec3 direction = Vec3.atCenterOf(node).subtract(Vec3.atCenterOf(core.layout().center())).normalize();
        mob.refreshDimensions();
        boolean space = false;
        double yOffset = (type == EntityType.BEE || type == EntityType.PHANTOM || type == EntityType.GHAST) ? 1.35D : 0.1D;
        for (int attempt = 0; attempt < 15; attempt++) {
            int cell = (spawned + attempt) % 15;
            double ahead = 3.3 - cell / 5 * 1.5;
            double sideways = type == EntityType.SHULKER
                    ? (attempt % 2 == 0 ? 1.65 : -1.65) // 末地潜影贝架设在甲板侧缘发射失重导弹
                    : (cell % 5 - 2) * 0.55;
            Vec3 at = Vec3.atBottomCenterOf(node).add(direction.x * ahead + direction.z * sideways,
                    yOffset, direction.z * ahead - direction.x * sideways);
            mob.moveTo(at.x, at.y, at.z, 0, 0);
            if (level.noCollision(mob) && !level.getBlockState(BlockPos.containing(at.x, node.getY() - 0.5, at.z)).isAir()) {
                space = true;
                break;
            }
        }
        if (!space) return false;

        mob.addTag(ENTITY_TAG);
        mob.getPersistentData().putUUID("ConquestBattle", id);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        double health = budget.addHealth()
                * difficulty() * ConquestCombat.partyHealth(party.size())
                * com.arsenalgraft.config.ArsenalConfig.conquestWaveMultiplier();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        mob.setHealth((float) health);
        if (mob.getAttribute(Attributes.ARMOR) != null && type != EntityType.SHULKER) {
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        }
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) {
            mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.55D);
        }

        boolean elite = stage() >= 3 && spawned % 4 == 0 && type != EntityType.SHULKER;
        if (DimensionalEcology.needsWorldDefenderAi(type)) {
            mob.goalSelector.addGoal(0, new WorldDefenderGoal(mob, this));
        }
        if (elite) {
            mob.getPersistentData().putBoolean("ConquestElite", true);
            mob.goalSelector.addGoal(1, new CoreHeavyGoal(mob, this, front, false, true));
        }
        if (type != EntityType.SHULKER) {
            mob.goalSelector.addGoal(2, new CoreAssaultGoal(mob, this, front, false, elite));
        }
        mob.setCustomName(DimensionalEcology.nativeDefenderTitle(ecologyKind, stage(), mob, elite, false));
        mob.setCustomNameVisible(elite);

        if (type != EntityType.SHULKER) {
            ConquestEncounterMechanics.Affix affix = ConquestEncounterMechanics.assignAffix(stage(), Math.min(2, phase), spawned);
            if (affix != ConquestEncounterMechanics.Affix.NONE) {
                ConquestEncounterMechanics.tagMob(mob, affix, stage());
            }
        }
        if (!level.addFreshEntity(mob)) return false;
        units.put(mob.getUUID(), mob);
        return true;
    }

    /** 结算可能进入下一阶段并修改单位表。先摘除所有失效项，再处理真实死亡。 */
    private void pruneDeadUnits() {
        List<Mob> deaths = null;
        var iterator = units.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Mob unit = entry.getValue();
            if (unit.isAlive() && !unit.isRemoved()) continue;
            iterator.remove();
            if (unit.isDeadOrDying() || unit.getRemovalReason() == Entity.RemovalReason.KILLED) {
                if (deaths == null) deaths = new ArrayList<>();
                deaths.add(unit);
            } else {
                anchors.remove(entry.getKey());
                if (entry.getKey().equals(apexId)) apexId = null;
            }
        }
        if (deaths == null) return;
        for (Mob unit : deaths) {
            if (done) return;
            onUnitEliminated(unit.getUUID(), unit);
        }
    }

    private List<EntityType<?>> enemyPool() {
        if (enemyTypes == null) enemyTypes = ConquestEnemyPool.forBattle(level, core.dimension(), profile);
        return enemyTypes;
    }

    public void killed(UUID unitId) {
        Mob removed = units.remove(unitId);
        if (removed != null) {
            onUnitEliminated(unitId, removed);
        }
    }

    private void onUnitEliminated(UUID unitId, Mob removed) {
        resolved++;
        if (anchors.remove(unitId) != null) {
            Vec3 pos = removed.position();
            DimensionalEcology.BlockerFlavor flavor = currentBlockerFlavor();
            com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                    com.arsenalgraft.network.WorldVfxPacket.Kind.BLOCKER_SHATTER,
                    pos.x, pos.y + 0.5D, pos.z,
                    0.0F, 1.0F, 0.0F, 4.4F, 1.0F, flavor.beamColor(), 0, 22);
            level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.8, pos.z, 10, 0.5, 0.6, 0.5, 0.14);
            level.playSound(null, removed.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                    SoundSource.HOSTILE, 1.4F, 0.85F);
            if (anchors.isEmpty() && apexId != null) {
                Mob apex = units.get(apexId);
                if (apex != null && apex.isAlive()) {
                    apex.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 70, 3, false, true));
                    apex.getPersistentData().putLong(ConquestEncounterMechanics.SHIELD_BROKEN_KEY,
                            level.getGameTime() + 70L);
                    level.playSound(null, apex.blockPosition(), SoundEvents.WARDEN_HURT,
                            SoundSource.HOSTILE, 1.2F, 0.8F);
                }
            }
            boolean critical = triggered85 && apexId != null;
            int gain = critical && !anchors.isEmpty() ? 0
                    : bonusProgress(extractionSubunits, CRYSTAL_BONUS, apexId != null);
            var message = anchorBrokenMessage(anchors.size(), gain);
            message.withStyle(ChatFormatting.AQUA);
            for (ServerPlayer player : participants()) player.displayClientMessage(message, true);
            advanceExtraction(gain);
            return;
        }
        if (unitId.equals(apexId)) {
            apexId = null;
            Vec3 pos = removed.position();
            level.sendParticles(ParticleTypes.SONIC_BOOM, pos.x, pos.y + 1.2, pos.z, 3, 0.4, 0.4, 0.4, 0.0);
            addExtractionBonus(20_000);
            return;
        }
        boolean eliteOrAffix = removed.getPersistentData().getBoolean("ConquestElite")
                || removed.getPersistentData().getBoolean("ConquestCounterHunter")
                || ConquestEncounterMechanics.readAffix(removed) != ConquestEncounterMechanics.Affix.NONE;
        if (anchors.isEmpty()) {
            addExtractionBonus(eliteOrAffix ? 1_600 : 600);
        }
    }

    public void damageCore(int damage) {
        if (done) return;
        integrity = Math.max(0, integrity - damage);
        int floor = triggered85 ? CRITICAL_PHASE_SUBUNITS
                : triggered60 ? COAGULATION_TWO_SUBUNITS
                : triggered30 ? COAGULATION_ONE_SUBUNITS : 0;
        extractionSubunits = Math.max(floor, extractionSubunits - damage * 140);
        if (integrity == 0) finish(false, LocalText.encode("message.arsenalgraft.conquest.result_core_lost"));
    }

    public boolean allowProjectile() { return projectiles.size() < ConquestCombat.MAX_PROJECTILES; }
    public void trackProjectile(Entity entity) { projectiles.add(entity); }

    public void finish(boolean won, String message) {
        if (done) return;
        done = true;
        this.won = won;
        result = message;
        hazardPos = null;
        hazardCountdown = 0;
        List<ServerPlayer> partyPlayers = new ArrayList<>();
        for (UUID member : party) {
            ServerPlayer online = level.getServer().getPlayerList().getPlayer(member);
            if (online != null) partyPlayers.add(online);
        }
        ConquestEncounterMechanics.clearBattleEffects(partyPlayers);
        List.copyOf(units.values()).forEach(Entity::discard);
        units.clear();
        anchors.clear();
        apexId = null;
        projectiles.forEach(Entity::discard);
        projectiles.clear();
        tickets.forEach(chunk -> level.getChunkSource().removeRegionTicket(FRONT_TICKET, chunk, 2, id));
        tickets.clear();
        if (won) {
            extractionSubunits = MAX_EXTRACTION_SUBUNITS;
            var data = ConquestSavedData.get(level.getServer());
            var winners = party.stream().filter(player -> !withdrawn.contains(player)).toList();
            var journeyBefore = new java.util.HashMap<UUID, com.arsenalgraft.progression.OpeningJourney>();
            for (UUID winner : winners) journeyBefore.put(winner, data.journey(winner));
            var before = opening != null ? OpeningDefense.beforeWin(data, winners, stage()) : Map.<UUID, OpeningDefense.Stock>of();
            boolean accepted = data.victory(core.dimension(), stage(), winners);
            for (ServerPlayer player : partyPlayers) {
                var previous = journeyBefore.get(player.getUUID());
                var current = data.journey(player.getUUID());
                if (previous != null && current != previous
                        && ((!previous.won() && current.won()) || (!previous.s2Won() && current.s2Won()))) {
                    com.arsenalgraft.network.BodySignalEventPacket.send(player,
                            com.arsenalgraft.network.BodySignalEventPacket.EventKind.PROTOTYPE_UNLOCKED, stage());
                }
            }
            if (opening != null && accepted) {
                for (var player : partyPlayers) OpeningDefense.receipt(data, player, before.get(player.getUUID()), stage());
            }
            for (CoreRecord other : data.cores()) {
                if (other.dimension().equals(core.dimension()) && other.ready() && other.builtStage() < stage()) {
                    CoreLayout old = other.layout();
                    CoreLayout expanded = new CoreLayout(old.center(), old.route(), stage(), old.lowCeiling(), old.rotation());
                    other.requested = expanded;
                    other.begin();
                    CoreBuilder.restart(other);
                    Vec3 hubSafe = expanded.arrival(0);
                    AABB deck = old.challengeBounds().inflate(8.0D);
                    for (ServerPlayer victor : level.players()) {
                        if (victor.isAlive() && !victor.isSpectator() && deck.contains(victor.position())) {
                            ConquestRuntime.cancelTravel(victor.getUUID());
                            victor.resetFallDistance();
                            victor.setDeltaMovement(Vec3.ZERO);
                            victor.teleportTo(level, hubSafe.x, hubSafe.y, hubSafe.z, victor.getYRot(), victor.getXRot());
                        }
                    }
                    for (BodyHostEntity squad : level.getEntitiesOfClass(BodyHostEntity.class, deck, BodyHostEntity::isAlive)) {
                        squad.resetFallDistance();
                        squad.setDeltaMovement(Vec3.ZERO);
                        squad.moveTo(hubSafe.x + 1.2D, hubSafe.y, hubSafe.z, squad.getYRot(), 0.0F);
                    }
                }
            }
            data.setDirty();
            WorldLossRuntime.refresh(level.getServer());
        } else if (opening != null) {
            for (var player : partyPlayers) player.sendSystemMessage(Component.translatable(
                    "opening.arsenalgraft.retry", extractionPermille() / 10, stage()).withStyle(ChatFormatting.YELLOW));
            for (var player : partyPlayers) {
                com.arsenalgraft.network.BodySignalEventPacket.send(player,
                        com.arsenalgraft.network.BodySignalEventPacket.EventKind.DEFENSE_FAILURE,
                        stage());
            }
        } else {
            for (var player : partyPlayers) {
                com.arsenalgraft.network.BodySignalEventPacket.send(player,
                        com.arsenalgraft.network.BodySignalEventPacket.EventKind.DEFENSE_FAILURE,
                        stage());
            }
        }
        for (ServerPlayer player : participants()) {
            player.sendSystemMessage(LocalText.decode(message));
            ConquestRuntime.sync(player);
        }
    }

    private String frontLabel() {
        return LocalText.key(java.util.Arrays.stream(fronts()).mapToObj(front -> "conquest.arsenalgraft.front." + switch (front) {
            case 1 -> "north"; case 2 -> "east"; case 3 -> "south"; default -> "west";
        }).toArray(String[]::new));
    }

    private void announceFront() {
        String key = switch (ecologyKind) {
            case OVERWORLD -> "message.arsenalgraft.conquest.front_incoming_overworld";
            case NETHER -> "message.arsenalgraft.conquest.front_incoming_nether";
            case END -> "message.arsenalgraft.conquest.front_incoming_end";
            case CUSTOM -> "message.arsenalgraft.conquest.front_incoming";
        };
        for (ServerPlayer player : participants()) {
            player.sendSystemMessage(LocalText.decode(LocalText.encode(key, frontLabel())));
            if (elapsed == 0 && opening == null) player.sendSystemMessage(Component.translatable("message.arsenalgraft.conquest.front_hint"));
        }
    }

    public CompoundTag snapshot() {
        CompoundTag tag = new CompoundTag();
        DimensionalEcology.BlockerFlavor flavor = currentBlockerFlavor();
        tag.putUUID("Id", id);
        tag.putInt("Stage", stage());
        tag.putInt("Wave", phase);
        tag.putInt("Remaining", remaining());
        tag.putInt("Integrity", integrity);
        tag.putInt("ExtractionPermille", extractionPermille());
        tag.putInt("ExtractionRatePct", extractionRatePct);
        tag.putInt("ActiveAnchors", anchors.size());
        tag.putInt("BlockerBeamColor", flavor.beamColor());
        tag.putInt("BlockerPillarColor", flavor.pillarColor());
        long[] anchorPos = anchors.values().stream()
                .filter(m -> m.isAlive() && !m.isRemoved())
                .mapToLong(m -> m.blockPosition().asLong())
                .toArray();
        tag.putLongArray("AnchorPositions", anchorPos);
        if (opening != null && !done) {
            int priority = priorityFront();
            tag.putLong("OpeningTarget", anchorPos.length > 0 ? anchorPos[0] : core.layout().node(priority).asLong());
        }
        tag.putIntArray("JammedFronts", jammedFronts);
        tag.putInt("Elapsed", elapsed);
        tag.putInt("Limit", budget.limitTicks());
        tag.putInt("Prelude", prelude);
        tag.putIntArray("Fronts", fronts());
        tag.putBoolean("Done", done);
        tag.putBoolean("Won", won);
        tag.putString("Result", result);
        net.minecraft.nbt.ListTag overlayUnits = new net.minecraft.nbt.ListTag();
        String sovereignKind = switch (ecologyKind) {
            case NETHER -> "SOVEREIGN_NETHER";
            case END -> "SOVEREIGN_END";
            default -> "SOVEREIGN_OVERWORLD";
        };
        for (Mob mob : units.values()) {
            if (mob == null || !mob.isAlive() || mob.isRemoved()) continue;
            if (anchors.containsKey(mob.getUUID())) continue;
            String kind = null;
            boolean exposed = false;
            boolean broken = ConquestEncounterMechanics.isShieldBroken(mob);
            if (mob.getUUID().equals(apexId) || mob.getPersistentData().getBoolean(APEX_TAG)) {
                kind = sovereignKind;
                exposed = broken;
            } else {
                ConquestEncounterMechanics.Affix affix = ConquestEncounterMechanics.readAffix(mob);
                if (affix == ConquestEncounterMechanics.Affix.PULSE_HUNTER) {
                    kind = "PULSE_HUNTER";
                    exposed = broken;
                } else if (affix == ConquestEncounterMechanics.Affix.RESONANCE_BEACON) {
                    kind = "RESONANCE_BEACON";
                    exposed = broken || ConquestEncounterMechanics.isResonanceOverloaded(mob.tickCount);
                } else if (mob.getPersistentData().getBoolean("ConquestElite")) {
                    kind = "CONQUEST_ELITE";
                    exposed = broken;
                }
            }
            if (kind == null) continue;
            CompoundTag row = new CompoundTag();
            row.putInt("EntityId", mob.getId());
            row.putString("Kind", kind);
            row.putBoolean("Charging", mob.getPersistentData().getBoolean("ConquestCharging"));
            row.putBoolean("Exposed", exposed);
            row.putBoolean("Broken", broken);
            overlayUnits.add(row);
        }
        tag.put("OverlayUnits", overlayUnits);
        return tag;
    }
}
