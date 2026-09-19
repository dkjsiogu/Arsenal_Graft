package com.arsenalgraft.realm;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 世界改造提示节流：同一条提示在窗口内不重复发送。
 *
 * <p>实机反馈里连续尝试失败操作会把聊天区刷成同一条 {@code action_failed}／{@code return_channel}
 * 三行以上，既盖住其它信息，也让人误以为发生了多次不同的事。这里按玩家记住最后一条提示与时刻，
 * 窗口内重复的直接丢弃；不同提示或窗口过期后照常显示。</p>
 */
public final class RealmFeedback {
    /** 同一提示的最小重复间隔（服务端 tick）。 */
    public static final long REPEAT_TICKS = 100;

    private static final class Sent {
        private String key;
        private long tick;
    }

    private static final Map<UUID, Sent> LAST = new ConcurrentHashMap<>();

    private RealmFeedback() {}

    /** 发送一条聊天区提示；窗口内重复的同一条被丢弃。 */
    public static void send(ServerPlayer player, String key) {
        send(player, key, false);
    }

    /** @param actionBar true 走动作栏，false 走聊天区。 */
    public static void send(ServerPlayer player, String key, boolean actionBar) {
        long now = player.server.getTickCount();
        Sent last = LAST.computeIfAbsent(player.getUUID(), ignored -> new Sent());
        if (key.equals(last.key) && now - last.tick < REPEAT_TICKS) return;
        last.key = key;
        last.tick = now;
        player.displayClientMessage(Component.translatable(key), actionBar);
    }

    /** Player 重载：非服务端玩家（客户端本地实例）直接忽略。 */
    public static void send(net.minecraft.world.entity.player.Player player, String key, boolean actionBar) {
        if (player instanceof ServerPlayer user) send(user, key, actionBar);
    }

    /** 登出时清理，避免长期占用。 */
    public static void forget(UUID player) {
        LAST.remove(player);
    }
}
