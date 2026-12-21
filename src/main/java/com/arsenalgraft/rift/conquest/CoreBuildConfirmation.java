package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.realm.RealmSavedData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 毁灭性展开必须持续确认同一次选址；确认记录只在本次连接中有效。 */
public final class CoreBuildConfirmation {
    public static final int HOLD_TICKS = 60;
    private static final int MAX_GAP = 15;
    private static final Map<UUID, Hold> HOLDS = new HashMap<>();
    private static final Map<UUID, Long> TOO_FAR_WARNED = new HashMap<>();

    private CoreBuildConfirmation() {}

    public static void arm(ServerPlayer player, UUID coreId, UUID press, boolean holding) {
        if (!holding) {
            Hold old = HOLDS.get(player.getUUID());
            if (old != null && old.press.equals(press)) cancel(player.getUUID());
            return;
        }
        CoreRecord core = ConquestRuntime.core(player);
        long now = ConquestSavedData.get(player.server).clock();
        if (core != null && core.owner().equals(player.getUUID()) && core.id().equals(coreId)
                && (!core.dimension().equals(player.level().dimension().location())
                    || !core.requested().bounds().inflate(32).contains(player.position()))) {
            long lastWarn = TOO_FAR_WARNED.getOrDefault(player.getUUID(), Long.MIN_VALUE);
            if (now - lastWarn >= 20) {
                TOO_FAR_WARNED.put(player.getUUID(), now);
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.too_far_to_confirm"), true);
            }
            cancel(player.getUUID());
            return;
        }
        if (!eligible(player, core) || !core.id().equals(coreId)) { cancel(player.getUUID()); return; }
        Hold old = HOLDS.get(player.getUUID());
        if (old == null || !old.matches(core, press) || !old.continuous(now)) {
            HOLDS.put(player.getUUID(), new Hold(core.id(), core.requested(), core.seed(), press, now));
        } else old.heartbeat(now);
    }

    /** 消费一次确认，重复提交不能重新启动已经进行的施工。 */
    public static boolean consume(ServerPlayer player, CoreRecord core, UUID coreId, UUID press) {
        Hold hold = HOLDS.get(player.getUUID());
        long now = ConquestSavedData.get(player.server).clock();
        if (!eligible(player, core) || !core.id().equals(coreId) || hold == null
                || !hold.matches(core, press) || !hold.ready(now)) return false;
        cancel(player.getUUID());
        if (!mayBuild(player.server, core)) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.need_permission"));
            return false;
        }
        return true;
    }

    static boolean mayBuild(MinecraftServer server, CoreRecord core) {
        var realm = RealmSavedData.get(server).get(core.dimension());
        return realm == null || realm.mayBuild(core.owner());
    }

    public static void tick(MinecraftServer server) {
        long now = ConquestSavedData.get(server).clock();
        HOLDS.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !entry.getValue().continuous(now)) return true;
            CoreRecord core = ConquestRuntime.core(player);
            return !eligible(player, core) || !entry.getValue().matches(core, entry.getValue().press);
        });
    }

    public static void cancel(UUID player) { HOLDS.remove(player); }
    public static void reset() { HOLDS.clear(); TOO_FAR_WARNED.clear(); }

    private static boolean eligible(ServerPlayer player, CoreRecord core) {
        return core != null && core.owner().equals(player.getUUID()) && player.isAlive() && !player.isSpectator()
                && core.dimension().equals(player.level().dimension().location())
                && core.requested().bounds().inflate(32).contains(player.position())
                && ConquestRuntime.battle(player.getUUID()) == null
                && (core.status() == CoreRecord.Status.PREVIEW || core.status() == CoreRecord.Status.BLOCKED
                    || core.status() == CoreRecord.Status.READY);
    }

    static final class Hold {
        private final UUID core, press;
        private final CoreLayout layout;
        private final net.minecraft.core.BlockPos seed;
        private final long began;
        private long last;

        Hold(UUID core, CoreLayout layout, net.minecraft.core.BlockPos seed, UUID press, long now) {
            this.core = core; this.layout = layout; this.seed = seed; this.press = press;
            began = last = now;
        }

        boolean matches(CoreRecord value, UUID nonce) {
            return core.equals(value.id()) && layout.equals(value.requested())
                    && seed.equals(value.seed()) && press.equals(nonce);
        }

        boolean continuous(long now) { return now >= last && now - last <= MAX_GAP; }
        boolean ready(long now) { return continuous(now) && now - began >= HOLD_TICKS; }
        void heartbeat(long now) { last = now; }
    }
}
