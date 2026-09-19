package com.arsenalgraft.realm;

import de.nick1st.imm_ptl.events.DimensionEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.q_misc_util.dimension.DimensionIntId;

import java.util.List;
import java.util.UUID;

/** Immersive Portals 6.0.7 的运行世界同步、观察及私人双向门。 */
public final class ImmersiveRealmPortals {
    private ImmersiveRealmPortals() {}

    static void dimensionsChanged(MinecraftServer server) { DimensionIntId.onServerDimensionChanged(server); }
    static void syncPlayer(ServerPlayer player) {
        player.connection.send(qouteall.q_misc_util.MiscNetworking.DimIdSyncPacket.createPacket(player.server));
    }
    static void beforeRemoving(MinecraftServer server, ServerLevel level) {
        NeoForge.EVENT_BUS.post(new DimensionEvents.BeforeRemovingDimensionEvent(server, level));
    }
    static boolean observed(ResourceKey<Level> key) { return ImmPtlChunkTracking.shouldLoadDimension(key); }

    public static List<Entity> open(ServerLevel from, Vec3 origin, ServerLevel to, Vec3 destination, UUID visitor) {
        Portal front = Portal.ENTITY_TYPE.create(from);
        front.setOriginPos(origin);
        front.setOrientationAndSize(new Vec3(1, 0, 0), new Vec3(0, 1, 0), 4, 5);
        PortalAPI.setPortalTransformation(front, to.dimension(), destination, null, 1);
        front.specificPlayerId = visitor;
        front.setInteractable(false);
        front.portalTag = "arsenalgraft_realm_gate";
        Portal back = PortalAPI.createReversePortal(front);
        from.addFreshEntity(front);
        to.addFreshEntity(back);
        return List.of(front, back);
    }

    public static List<Entity> openPrivate(ServerLevel from, RealmGatePlacement origin, ServerLevel to,
                                          RealmGatePlacement destination, UUID visitor) {
        var rotation = qouteall.q_misc_util.my_util.DQuaternion.rotationByDegrees(new Vec3(0, 1, 0),
                origin.normal().toYRot() - destination.normal().toYRot());
        Portal front = transientPortal(from, visitor, to, destination), back = transientPortal(to, visitor, from, origin);
        front.setOriginPos(origin.center()); back.setOriginPos(destination.center());
        Vec3 normal = origin.vector(), reverse = destination.vector().scale(-1);
        front.setOrientationAndSize(new Vec3(normal.z, 0, -normal.x), new Vec3(0, 1, 0), 4, 5);
        back.setOrientationAndSize(new Vec3(reverse.z, 0, -reverse.x), new Vec3(0, 1, 0), 4, 5);
        PortalAPI.setPortalTransformation(front, to.dimension(), destination.center(), rotation, 1);
        PortalAPI.setPortalTransformation(back, from.dimension(), origin.center(), rotation.getConjugated(), 1);
        if (!from.addFreshEntity(front) || !to.addFreshEntity(back)) {
            front.discard(); back.discard(); throw new IllegalStateException("双向界门未能同时生成");
        }
        return List.of(front, back);
    }

    private static Portal transientPortal(ServerLevel level, UUID visitor, ServerLevel target, RealmGatePlacement landing) {
        Portal portal = new Portal(Portal.ENTITY_TYPE, level) {
            @Override public boolean shouldBeSaved() { return false; }
            @Override public boolean canTeleportEntity(Entity entity) {
                return entity instanceof ServerPlayer player && RealmGates.mayEnter(player, dimensionTo.location()) && landing.clear(target)
                        && super.canTeleportEntity(entity);
            }
        };
        portal.specificPlayerId = visitor; portal.setInteractable(false);
        portal.portalTag = "arsenalgraft_realm_gate";
        return portal;
    }
}
