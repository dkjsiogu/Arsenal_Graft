package com.arsenalgraft.body;

import com.arsenalgraft.ArsenalGraft;

import javax.annotation.Nonnull;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 玩家瞬态状态清理注册表 —— 登出/重生时统一派发。
 *
 * <p>历史教训:清理链挂在 {@code PlayerBodySignalRuntime.cleanupPlayer} 里手工维护,
 * 有器官在注释里写"已挂链"实际没挂,静态表只增不减。现在持有按 UUID 键控瞬态状态的类
 * 在自己的 static 块里自注册,注册与状态声明同文件可见,不再依赖中央手工链。</p>
 *
 * <p>自注册与类加载天然一致:类没加载就不可能有状态;一旦加载(器官 bootstrap、
 * 事件总线登记、首次调用)注册即完成。</p>
 */
public final class PlayerCleanupRegistry {

    private static final Map<String, Consumer<UUID>> CLEANUPS = new ConcurrentHashMap<>();

    private PlayerCleanupRegistry() {
    }

    /** 注册玩家级清理回调;id 仅用于重复注册诊断。 */
    public static void register(String id, Consumer<UUID> cleanup) {
        Consumer<UUID> previous = CLEANUPS.putIfAbsent(id, cleanup);
        if (previous != null) {
            ArsenalGraft.LOGGER.warn("玩家清理回调 {} 重复注册,保留首个", id);
        }
    }

    /** 派发一次全量清理;单条回调异常不阻断其余。 */
    public static void runAll(@Nonnull UUID playerId) {
        for (Map.Entry<String, Consumer<UUID>> entry : CLEANUPS.entrySet()) {
            try {
                entry.getValue().accept(playerId);
            } catch (Exception e) {
                ArsenalGraft.LOGGER.error("玩家清理回调 {} 执行失败", entry.getKey(), e);
            }
        }
    }
}
