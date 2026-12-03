package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.LocalText;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 一次资格／升档挑战；失败只结束战斗，已经征服的维度与库存保持。 */
public final class ConquestBattle {
    public static final String ENTITY_TAG = "arsenalgraft_conquest";
    private static final TicketType<UUID> FRONT_TICKET = TicketType.create("arsenalgraft_conquest_front", UUID::compareTo, 40);
    private final UUID id = UUID.randomUUID();
    private final CoreRecord core;
    private final ServerLevel level;
    private final List<UUID> party;
    private final Map<UUID, Integer> absent = new HashMap<>();
    private final Set<UUID> withdrawn = new LinkedHashSet<>();
    private final Map<UUID, Mob> units = new LinkedHashMap<>();
    private final Set<Entity> projectiles = new LinkedHashSet<>();
    private final Set<ChunkPos> tickets = new LinkedHashSet<>();
    private final ConquestCombat.Budget budget;
    private final ConquestDimensions.Profile profile;
    private static final int RECALL_DROP = 8;
    private static final int FLYER_CEILING = 3;
    private static final double FLYER_LEASH = 8.0D;
    private static final int STALL_RECALL_TICKS = 900;
    private int progressTick, progressResolved;
    private double progressHealth;
    private int recalledUnits;
    private final Map<UUID, Integer> heavyHits = new HashMap<>();
    private List<EntityType<?>> enemyTypes;
    private int elapsed;
    private int wave;
    private int spawned;
    private int resolved;
    private int prelude = ConquestCombat.TRANSITION_TICKS;
    private int integrity = 100;
    private boolean done;
    private boolean won;
    private String result = LocalText.encode("message.arsenalgraft.conquest.result_preparing");

    public ConquestBattle(CoreRecord core, ServerLevel level, int stage, List<UUID> party) {
        this.core = core;
        this.level = level;
        this.party = List.copyOf(party);
        budget = ConquestCombat.budget(stage);
        profile = ConquestSavedData.get(level.getServer()).dimension(core.dimension()).profile();
        announceFront();
    }

    public UUID id() { return id; }
    public CoreRecord core() { return core; }
    public ServerLevel level() { return level; }
    public List<UUID> party() { return party; }
    public int stage() { return budget.stage(); }
    public int wave() { return wave; }
    public int integrity() { return integrity; }
    public int elapsed() { return elapsed; }
    public int prelude() { return prelude; }
    public int remaining() { return wave == 3 ? units.size() : budget.adds() / 3 - resolved; }
    public boolean done() { return done; }
    public boolean won() { return won; }
    public String result() { return result; }
    public ConquestCombat.Budget budget() { return budget; }
    public int recalledUnits() { return recalledUnits; }
    public double difficulty() { return profile == null ? 1 : profile.difficulty(); }
    public Set<UUID> unitIds() { return Set.copyOf(units.keySet()); }
    public boolean heavyHit(ServerPlayer player) { return heavyHits.getOrDefault(player.getUUID(), 0) > 0; }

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

    public int[] fronts() {
        int first = 1 + wave % 4;
        return party.size() == 1 ? new int[]{first} : new int[]{first, 1 + (wave + 2) % 4};
    }

    public void tick() {
        if (done) return;
        elapsed++;
        pruneDeadUnits();
        for (UUID id : party) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            boolean inside = player != null && player.isAlive() && player.serverLevel() == level
                    && core.layout().challengeBounds().contains(player.position());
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
        if (elapsed > budget.limitTicks()) { finish(false, LocalText.encode("message.arsenalgraft.conquest.result_timeout")); return; }
        if (!loadFronts()) return;
        projectiles.removeIf(entity -> {
            if (entity.tickCount > 100 || !core.layout().challengeBounds().contains(entity.position())) entity.discard();
            return entity.isRemoved();
        });
        units.values().forEach(mob -> mob.clearFire());
        units.values().forEach(this::keepWithinReach);
        ConquestEncounterMechanics.tickBattle(this, units.values());
        if (elapsed % 20 == 0) {
            recallStrayUnits();
            recallStalledUnits();
        }
        if (prelude > 0) {
            prelude--;
            result = LocalText.encode("message.arsenalgraft.conquest.result_next_front", frontLabel(), (prelude + 19) / 20);
            return;
        }
        result = wave == 3 ? LocalText.encode("message.arsenalgraft.conquest.result_boss")
                : LocalText.encode("message.arsenalgraft.conquest.result_wave", wave + 1, remaining());
        int waveSize = wave == 3 ? 1 : budget.adds() / 3;
        if (elapsed % 4 == 0 && units.size() < (wave == 3 ? 1 : ConquestCombat.MAX_ADDS) && spawned < waveSize) {
            if (spawn()) spawned++;
            else result = LocalText.encode("message.arsenalgraft.conquest.result_blocked");
        }
        if (resolved >= waveSize && units.isEmpty()) {
            if (wave == 3) {
                finish(true, LocalText.encode("message.arsenalgraft.conquest.result_won", stage()));
            } else {
                wave++;
                spawned = 0;
                resolved = 0;
                prelude = ConquestCombat.TRANSITION_TICKS;
                announceFront();
            }
        }
    }

    /** 恶魂这类悬浮单位拴在当前前线节点附近够得着的位置，否则近战构筑只能看着它拆核心直到超时。 */
    private void keepWithinReach(Mob mob) {
        if (!(mob instanceof net.minecraft.world.entity.FlyingMob)) return;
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

    /** 缩在构件夹缝或斜坡下的单位够不着:一段时间里没有单位掉血或倒下,就把剩下的召回当前前线。 */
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
            mob.teleportTo(node.getX() + 0.5, node.getY() + 0.1, node.getZ() + 0.5);
            mob.resetFallDistance();
            recalledUnits++;
        }
        progressTick = elapsed;
    }

    /** 瞬移或走下平台的单位够不着也回不来，这一波会一直卡到超时；掉得太低就召回当前前线。 */
    private void recallStrayUnits() {
        BlockPos node = core.layout().node(fronts()[0]);
        for (Mob mob : units.values()) {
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

    private boolean spawn() {
        int[] fronts = fronts();
        int front = fronts[spawned % fronts.length];
        BlockPos node = core.layout().node(front);
        List<EntityType<?>> pool = enemyPool();
        EntityType<?> type = pool.isEmpty() ? ArsenalEntityTypes.MECHANICAL_AUTOMATON.get()
                : pool.get((spawned + wave) % pool.size());
        Entity entity = type.create(level);
        if (!(entity instanceof Mob mob)) return false;
        Vec3 direction = Vec3.atCenterOf(node).subtract(Vec3.atCenterOf(core.layout().center())).normalize();
        if (wave == 3 && mob.getAttribute(Attributes.SCALE) != null) mob.getAttribute(Attributes.SCALE).setBaseValue(2.0);
        mob.refreshDimensions();
        boolean space = false;
        for (int attempt = 0; attempt < 15; attempt++) {
            int cell = (spawned + attempt) % 15;
            double ahead = 3.3 - cell / 5 * 1.5, sideways = (cell % 5 - 2) * 1.5;
            Vec3 at = Vec3.atBottomCenterOf(node).add(direction.x * ahead + direction.z * sideways,
                    0.1, direction.z * ahead - direction.x * sideways);
            mob.moveTo(at.x, at.y, at.z, 0, 0);
            if (level.noCollision(mob) && !level.getBlockState(mob.blockPosition().below()).isAir()) {
                space = true; break;
            }
        }
        if (!space) return false;
        mob.addTag(ENTITY_TAG);
        mob.getPersistentData().putUUID("ConquestBattle", id);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        double health = (wave == 3 ? budget.bossHealth() : budget.addHealth())
                * difficulty() * ConquestCombat.partyHealth(party.size())
                * com.arsenalgraft.config.ArsenalConfig.conquestWaveMultiplier();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        mob.setHealth((float) health);
        if (mob.getAttribute(Attributes.ARMOR) != null) mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        boolean boss = wave == 3;
        boolean elite = stage() >= 3 && spawned % 4 == 0;
        if (boss || elite) mob.goalSelector.addGoal(0, new CoreHeavyGoal(mob, this, front, boss, elite));
        mob.goalSelector.addGoal(1, new CoreAssaultGoal(mob, this, front, boss, elite));
        mob.setCustomName(Component.translatable("conquest.arsenalgraft.unit." + (boss ? "boss" : elite ? "elite" : "wave"), stage()));
        mob.setCustomNameVisible(true);
        ConquestEncounterMechanics.Affix affix = ConquestEncounterMechanics.assignAffix(stage(), wave, spawned);
        if (affix != ConquestEncounterMechanics.Affix.NONE) {
            ConquestEncounterMechanics.tagMob(mob, affix, stage());
        }
        if (!level.addFreshEntity(mob)) return false;
        units.put(mob.getUUID(), mob);
        return true;
    }

    private void pruneDeadUnits() {
        var iterator = units.entrySet().iterator();
        while (iterator.hasNext()) {
            Mob unit = iterator.next().getValue();
            if (unit.isAlive() && !unit.isRemoved()) continue;
            iterator.remove();
            resolved++;
        }
    }

    private List<EntityType<?>> enemyPool() {
        if (enemyTypes == null) enemyTypes = ConquestEnemyPool.forBattle(level, core.dimension(), profile);
        return enemyTypes;
    }

    public void killed(UUID unit) {
        if (units.remove(unit) != null) resolved++;
    }

    public void damageCore(int damage) {
        if (done) return;
        integrity = Math.max(0, integrity - damage);
        if (integrity == 0) finish(false, LocalText.encode("message.arsenalgraft.conquest.result_core_lost"));
    }

    public boolean allowProjectile() { return projectiles.size() < ConquestCombat.MAX_PROJECTILES; }
    public void trackProjectile(Entity entity) { projectiles.add(entity); }

    public void finish(boolean won, String message) {
        if (done) return;
        done = true;
        this.won = won;
        result = message;
        ConquestEncounterMechanics.clearBattleEffects(participants());
        List.copyOf(units.values()).forEach(Entity::discard);
        units.clear();
        projectiles.forEach(Entity::discard);
        projectiles.clear();
        tickets.forEach(chunk -> level.getChunkSource().removeRegionTicket(FRONT_TICKET, chunk, 2, id));
        tickets.clear();
        if (won) {
            var data = ConquestSavedData.get(level.getServer());
            data.victory(core.dimension(), stage(), party.stream().filter(player -> !withdrawn.contains(player)).toList());
            for (CoreRecord other : data.cores()) {
                if (other.dimension().equals(core.dimension()) && other.ready() && other.builtStage() < stage()) {
                    CoreLayout old = other.layout();
                    other.requested = new CoreLayout(old.center(), old.route(), stage(), old.lowCeiling(), old.rotation());
                    other.begin();
                    CoreBuilder.restart(other);
                }
            }
            data.setDirty();
            WorldLossRuntime.refresh(level.getServer());
        }
        for (ServerPlayer player : participants()) player.sendSystemMessage(LocalText.decode(message));
    }

    private String frontLabel() {
        return LocalText.key(java.util.Arrays.stream(fronts()).mapToObj(front -> "conquest.arsenalgraft.front." + switch (front) {
            case 1 -> "north"; case 2 -> "east"; case 3 -> "south"; default -> "west";
        }).toArray(String[]::new));
    }

    private void announceFront() {
        for (ServerPlayer player : participants()) {
            player.sendSystemMessage(LocalText.decode(LocalText.encode("message.arsenalgraft.conquest.front_incoming", frontLabel())));
            if (wave == 0) player.sendSystemMessage(Component.translatable("message.arsenalgraft.conquest.front_hint"));
        }
    }

    public CompoundTag snapshot() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putInt("Stage", stage());
        tag.putInt("Wave", wave);
        tag.putInt("Remaining", remaining());
        tag.putInt("Integrity", integrity);
        tag.putInt("Elapsed", elapsed);
        tag.putInt("Limit", budget.limitTicks());
        tag.putInt("Prelude", prelude);
        tag.putIntArray("Fronts", fronts());
        tag.putBoolean("Done", done);
        tag.putBoolean("Won", won);
        tag.putString("Result", result);
        return tag;
    }
}
