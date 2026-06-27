package com.arsenalgraft.client;

import com.arsenalgraft.network.SyncVoidAspectTargetsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

public final class VoidAspectTargetingState {
    private static final Map<Integer, PlayerTargets> TARGETS = new HashMap<>();

    private VoidAspectTargetingState() {
    }

    public static void accept(SyncVoidAspectTargetsPacket packet) {
        if (packet.targets().isEmpty()) {
            TARGETS.remove(packet.playerId());
            return;
        }
        Map<Integer, TargetEntry> entries = new HashMap<>();
        for (SyncVoidAspectTargetsPacket.Target target : packet.targets()) {
            entries.put(target.bookSlot(), new TargetEntry(
                    target.entityId(),
                    new Vec3(target.x(), target.y(), target.z())
            ));
        }
        TARGETS.put(packet.playerId(), new PlayerTargets(packet.expireGameTime(), entries));
    }

    @Nullable
    public static Vec3 targetFor(int playerId, int bookSlot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            TARGETS.clear();
            return null;
        }
        PlayerTargets targets = TARGETS.get(playerId);
        if (targets == null) {
            return null;
        }
        if (targets.expireGameTime() > 0 && mc.level.getGameTime() > targets.expireGameTime()) {
            TARGETS.remove(playerId);
            return null;
        }
        TargetEntry entry = targets.entries().get(bookSlot);
        if (entry == null) {
            return null;
        }
        Entity entity = mc.level.getEntity(entry.entityId());
        if (entity != null && entity.isAlive()) {
            return entity.getBoundingBox().getCenter();
        }
        return entry.fallbackPosition();
    }

    public static void clear() {
        TARGETS.clear();
    }

    private record PlayerTargets(long expireGameTime, Map<Integer, TargetEntry> entries) {
    }

    private record TargetEntry(int entityId, Vec3 fallbackPosition) {
    }
}
