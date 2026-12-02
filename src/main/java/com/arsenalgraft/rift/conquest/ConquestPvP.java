package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.mixin.LivingEntityAccessor;
import com.arsenalgraft.mixin.ServerPlayerAccessor;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 同维度有效 PvP 的三十秒归因与断线身体，长期状态和产权共用一个账本。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestPvP {
    public static final int WINDOW_TICKS = 600;
    public static final String BODY_TAG = "arsenalgraft_combat_body";
    private static final Map<UUID, Hit> HITS = new HashMap<>();
    private static final Map<UUID, CombatBody> BODIES = new HashMap<>();
    private static final TicketType<UUID> TICKET = TicketType.create("arsenalgraft_offline_body", UUID::compareTo);
    private static boolean stopping;
    private ConquestPvP() {}

    public static UUID attacker(Entity entity) {
        if (entity instanceof net.minecraft.world.entity.projectile.Projectile projectile) return attacker(projectile.getOwner());
        if (entity instanceof com.arsenalgraft.entity.ArcaneIncarnationEntity incarnation) return incarnation.ownerId();
        if (entity instanceof CombatBody body) return body.owner;
        if (entity instanceof ServerPlayer player) return player.getUUID();
        if (entity instanceof BodyHostEntity host) return host.controller();
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer victim) || !victim.server.isPvpAllowed()) return;
        float vitalityLost = event.getNewDamage() + event.getReduction(
                net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION);
        if (vitalityLost <= 0) return;
        UUID source = attacker(event.getSource().getEntity());
        UUID owner = victim instanceof CombatBody body ? body.owner : victim.getUUID();
        if (source == null || source.equals(owner)) return;
        var data = ConquestSavedData.get(victim.server);
        Hit hit = new Hit(source, victim.level().dimension().location(), data.clock() + WINDOW_TICKS);
        HITS.put(owner, hit);
        if (victim instanceof CombatBody body) {
            CompoundTag record = data.offlineBodies.get(owner);
            writeHit(record, hit);
            body.saveState(record);
            data.setDirty();
        }
    }

    public static void died(ServerPlayer victim, DamageSource source) {
        UUID owner = victim instanceof CombatBody body ? body.owner : victim.getUUID();
        var data = ConquestSavedData.get(victim.server);
        if (victim instanceof CombatBody && data.offlineBodies.get(owner).getBoolean("Dead")) return;
        Hit hit = HITS.remove(owner);
        UUID direct = attacker(source.getEntity());
        if (direct != null && !direct.equals(owner)) hit = new Hit(direct, victim.level().dimension().location(), data.clock() + WINDOW_TICKS);
        // 误伤不能变成夺权：只有事先明确参与的争夺才转移产权（账本里必须存在未过期的那一场）。
        // 队伍与私人世界权限是硬否决；共同镇守关系则由这场明确争夺本身让位——否则双方都是
        // 同维度产权人时争夺永远开不起来，玩家面入口也就没有意义。
        if (victim.server.isPvpAllowed() && hit != null && hit.until >= data.clock()
                && hit.dimension.equals(victim.level().dimension().location())
                && !ConquestRelations.sameTeam(victim.server, owner, hit.attacker)
                && !ConquestRelations.sharesRealmAccess(victim.server, owner, hit.attacker)) {
            ServerPlayer killer = victim.server.getPlayerList().getPlayer(hit.attacker);
            if (data.settleContention(hit.dimension, owner, hit.attacker)) {
                if (killer != null) {
                    ConquestRuntime.tell(killer, Component.translatable("message.arsenalgraft.conquest.seized",
                            dimensionName(hit.dimension)));
                    ConquestRuntime.sync(killer);
                }
                if (!(victim instanceof CombatBody)) {
                    ConquestRuntime.tell(victim, Component.translatable("message.arsenalgraft.conquest.lost",
                            dimensionName(hit.dimension)));
                }
            }
        }
        if (victim instanceof CombatBody body) {
            var record = data.offlineBodies.get(owner);
            body.saveState(record);
            record.putBoolean("Dead", true);
            record.putFloat("Health", 0);
            data.setDirty();
            victim.server.overworld().getDataStorage().save();
            removeBody(body);
        }
    }

    /** 玩家面发起产能争夺：双方须在同一维度都持有份额、非同队且无世界权限关系；窗口与击杀归因共用 WINDOW_TICKS。 */
    public static void declare(ServerPlayer player, UUID target) {
        if (player == null || target == null) return;
        ServerPlayer opponent = player.server.getPlayerList().getPlayer(target);
        if (opponent == null || opponent == player) return;
        ResourceLocation dimension = player.level().dimension().location();
        var data = ConquestSavedData.get(player.server);
        ConquestSavedData.Contention live = data.contention(dimension, player.getUUID(), target);
        // 只有“尚未结算”的场次才挡住重开：本场已结算的旧窗口不能把新一场拖到过期。
        if (live != null && live.until() >= data.clock() && live.settled().isEmpty()) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.already",
                    (live.until() - data.clock() + 19) / 20));
            return;
        }
        boolean friendly = ConquestRelations.sameTeam(player.server, player.getUUID(), target)
                || ConquestRelations.sharesRealmAccess(player.server, player.getUUID(), target);
        if (data.openContention(dimension, player.getUUID(), target, WINDOW_TICKS, friendly) == null) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.rejected"));
            return;
        }
        Component world = dimensionName(dimension);
        ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.opened",
                opponent.getName(), world, WINDOW_TICKS / 20));
        ConquestRuntime.tell(opponent, Component.translatable("message.arsenalgraft.conquest.challenged",
                player.getName(), world, WINDOW_TICKS / 20));
        ConquestRuntime.sync(player);
        ConquestRuntime.sync(opponent);
    }

    private static Component dimensionName(ResourceLocation dimension) {
        String path = dimension.getPath();
        if (path.equals("overworld") || path.equals("the_nether") || path.equals("the_end")) {
            return Component.translatable("gui.arsenalgraft.conquest.dimension." + path);
        }
        return Component.literal(path);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (stopping || !(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || !player.server.isPvpAllowed()) return;
        var data = ConquestSavedData.get(player.server);
        Hit hit = HITS.get(player.getUUID());
        if (hit == null || hit.until <= data.clock() || !hit.dimension.equals(player.level().dimension().location())) return;
        CompoundTag record = new CompoundTag();
        record.putUUID("Session", UUID.randomUUID());
        record.putString("Name", player.getGameProfile().getName());
        record.putString("Dimension", hit.dimension.toString());
        record.putDouble("X", player.getX()); record.putDouble("Y", player.getY()); record.putDouble("Z", player.getZ());
        record.putFloat("Yaw", player.getYRot());
        record.putFloat("Health", player.getHealth());
        record.putFloat("Absorption", player.getAbsorptionAmount());
        record.put("Attributes", snapshotAttributes(player));
        record.put("Effects", snapshotEffects(player));
        CompoundTag equipment = new CompoundTag();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            var stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) equipment.put(slot.getName(), stack.save(player.registryAccess()));
        }
        record.put("Equipment", equipment);
        writeHit(record, hit);
        data.offlineBodies.put(player.getUUID(), record);
        data.setDirty();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = ConquestSavedData.get(player.server);
        CompoundTag record = data.offlineBodies.get(player.getUUID());
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        CombatBody body = BODIES.get(player.getUUID());
        if (body != null) { body.saveState(record); removeBody(body); }
        if (record != null && !own.orderCompleted(record.getUUID("Session"))) {
            own.completeOrder(record.getUUID("Session"));
            record.putBoolean("Reconciled", true);
            data.setDirty();
            player.removeAllEffects();
            CompoundTag gear = record.getCompound("Equipment");
            for (EquipmentSlot slot : EquipmentSlot.values())
                player.setItemSlot(slot, ItemStack.parseOptional(player.registryAccess(), gear.getCompound(slot.getName())));
            ((LivingEntityAccessor) player).arsenalgraft$detectEquipmentUpdates();
            for (Tag tag : record.getList("Effects", Tag.TAG_COMPOUND)) {
                var effect = net.minecraft.world.effect.MobEffectInstance.load((CompoundTag) tag);
                if (effect != null) player.addEffect(effect);
            }
            player.setHealth(Math.min(player.getMaxHealth(), record.getFloat("Health")));
            player.setAbsorptionAmount(record.getFloat("Absorption"));
            if (record.getBoolean("Dead")) player.die(player.damageSources().genericKill());
        }
        ConquestHostRecovery.claim(player);
        BODIES.values().forEach(proxy -> player.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(proxy))));
    }

    public static void tick(MinecraftServer server) {
        var data = ConquestSavedData.get(server);
        HITS.entrySet().removeIf(entry -> entry.getValue().until < data.clock());
        for (var entry : data.offlineBodies.entrySet()) {
            UUID owner = entry.getKey(); CompoundTag record = entry.getValue();
            if (record.getBoolean("Reconciled") || record.getBoolean("Dead")) continue;
            CombatBody body = BODIES.get(owner);
            if (body != null) body.saveState(record);
            if (record.getLong("Until") <= data.clock()) { if (body != null) removeBody(body); continue; }
            if (body != null || server.getPlayerList().getPlayer(owner) != null) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(record.getString("Dimension"))));
            if (level == null) continue;
            body = new CombatBody(level, owner, record);
            HITS.put(owner, new Hit(record.getUUID("Attacker"), level.dimension().location(), record.getLong("Until")));
            level.getChunkSource().addRegionTicket(TICKET, body.chunkPosition(), 2, owner);
            server.getPlayerList().broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(body)));
            level.addNewPlayer(body);
            BODIES.put(owner, body);
        }
    }

    private static void writeHit(CompoundTag record, Hit hit) { record.putUUID("Attacker", hit.attacker); record.putLong("Until", hit.until); }

    private static ListTag snapshotAttributes(ServerPlayer player) {
        ListTag attributes = new ListTag();
        player.getAttributes().getSyncableAttributes().forEach(attribute -> {
            CompoundTag entry = attribute.save();
            ListTag modifiers = new ListTag();
            attribute.getModifiers().forEach(modifier -> modifiers.add(modifier.save()));
            entry.put("modifiers", modifiers);
            attributes.add(entry);
        });
        return attributes;
    }

    private static ListTag snapshotEffects(ServerPlayer player) {
        ListTag effects = new ListTag();
        player.getActiveEffects().forEach(effect -> effects.add(effect.save()));
        return effects;
    }
    private static void removeBody(CombatBody body) {
        BODIES.remove(body.owner);
        body.serverLevel().getChunkSource().removeRegionTicket(TICKET, body.chunkPosition(), 2, body.owner);
        body.discard();
        body.server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(body.getUUID())));
    }

    @SubscribeEvent public static void starting(ServerAboutToStartEvent event) { stopping = false; HITS.clear(); BODIES.clear(); }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void stopping(ServerStoppingEvent event) {
        stopping = true;
        var data = ConquestSavedData.get(event.getServer());
        List.copyOf(BODIES.values()).forEach(body -> { body.saveState(data.offlineBodies.get(body.owner)); removeBody(body); });
        data.setDirty(); HITS.clear();
    }

    private record Hit(UUID attacker, ResourceLocation dimension, long until) {}

    /** 只承伤的同生命身体，组件实例不复制进替身，不生成装备掉落。 */
    private static final class CombatBody extends FakePlayer {
        final UUID owner;
        final String ownerName;
        CombatBody(ServerLevel level, UUID owner, CompoundTag record) {
            super(level, new GameProfile(UUID.nameUUIDFromBytes(("arsenal_offline_" + owner).getBytes(StandardCharsets.UTF_8)),
                    "Echo_" + owner.toString().substring(0, 8)));
            this.owner = owner;
            this.ownerName = record.getString("Name");
            addTag(BODY_TAG);
            ((ServerPlayerAccessor) (Object) this).arsenalgraft$setSpawnInvulnerableTime(0);
            moveTo(record.getDouble("X"), record.getDouble("Y"), record.getDouble("Z"), record.getFloat("Yaw"), 0);
            for (Tag tag : record.getList("Effects", Tag.TAG_COMPOUND)) {
                var effect = net.minecraft.world.effect.MobEffectInstance.load((CompoundTag) tag);
                if (effect != null) addEffect(effect);
            }
            getAttributes().load(record.getList("Attributes", Tag.TAG_COMPOUND));
            setHealth(record.getFloat("Health")); setAbsorptionAmount(record.getFloat("Absorption"));
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                var gear = record.getCompound("Equipment").getCompound(slot.getName());
                if (!gear.isEmpty()) setItemSlot(slot, net.minecraft.world.item.ItemStack.parseOptional(level.registryAccess(), gear));
            }
            setNoGravity(true);
            setCustomName(net.minecraft.network.chat.Component.translatable("message.arsenalgraft.conquest.logout_body", record.getString("Name")));
            setCustomNameVisible(true);
        }
        @Override public boolean isInvulnerableTo(DamageSource source) { return isRemoved(); }
        @Override public boolean canHarmPlayer(Player other) {
            var team = getTeam();
            return server.isPvpAllowed() && !owner.equals(other.getUUID())
                    && (team == null || !team.isAlliedTo(other.getTeam()) || team.isAllowFriendlyFire());
        }
        @Override public net.minecraft.world.scores.PlayerTeam getTeam() {
            return level().getScoreboard().getPlayersTeam(ownerName);
        }
        @Override public void die(DamageSource source) { ConquestPvP.died(this, source); }
        @Override public void tick() {
            if (invulnerableTime > 0) invulnerableTime--;
            if (hurtTime > 0) hurtTime--;
            tickEffects();
            ((LivingEntityAccessor) (Object) this).arsenalgraft$detectEquipmentUpdates();
        }
        void saveState(CompoundTag record) {
            record.putFloat("Health", getHealth()); record.putFloat("Absorption", getAbsorptionAmount());
            record.put("Attributes", snapshotAttributes(this));
            record.put("Effects", snapshotEffects(this));
            CompoundTag equipment = new CompoundTag();
            for (EquipmentSlot slot : EquipmentSlot.values()) if (!getItemBySlot(slot).isEmpty())
                equipment.put(slot.getName(), getItemBySlot(slot).save(registryAccess()));
            record.put("Equipment", equipment);
        }
    }
}
