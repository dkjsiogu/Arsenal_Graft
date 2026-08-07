package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * AutoShot 验收脚本的共享脚手架。
 *
 * <p>9 个 `client/*AutoShot` 各自复制了 send/fail/grab/createWorld/confirmProceedButton 等
 * 一段段近乎逐字的辅助方法(只差日志前缀)。这里收拢成一组静态工具,脚本只保留场景编排;
 * 每个脚本通过前缀区分日志,避免再各自复制。
 */
public final class AutoShotSupport {
    private AutoShotSupport() {
    }

    /** 发送一条客户端命令(玩家连接可用时)。 */
    public static void sendCommand(Minecraft mc, String command) {
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    /** 截图落盘到 screenshots/ 目录,带前缀日志。 */
    public static void grab(Minecraft mc, String prefix, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[{}] {}", prefix, msg.getString()));
        ArsenalGraft.LOGGER.info("[{}] grabbed {}", prefix, name);
    }

    /** 验收失败:记录错误并通过 onFail 收尾(各脚本用它 set done + stop)。 */
    public static void fail(Minecraft mc, String prefix, String reason, Runnable onFail) {
        ArsenalGraft.LOGGER.error("[{}] FAILED: {}", prefix, reason);
        onFail.run();
    }

    /** 把一段服务端断言丢到集成服务器线程串行执行;返回 null 表示通过,字符串为失败原因。 */
    public static CompletableFuture<String> runOnServer(Minecraft mc, Function<ServerPlayer, String> check) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            return CompletableFuture.completedFuture("no integrated server");
        }
        java.util.UUID id = mc.player.getUUID();
        CompletableFuture<String> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                future.complete(player == null ? "server player missing" : check.apply(player));
            } catch (Throwable t) {
                future.complete("server check threw: " + t);
            }
        });
        return future;
    }

    /** 自建验收存档(创造/和平/开命令),固定正常维度生成。 */
    public static void createFreshWorld(Minecraft mc, String worldName) {
        LevelSettings settings = new LevelSettings(
                worldName,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(),
                WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(
                worldName,
                settings,
                new WorldOptions(0L, false, false),
                registries -> WorldPresets.createNormalWorldDimensions(registries),
                new TitleScreen());
    }

    /** 按掉挡在进世界前面的确认框(BackupConfirmScreen 的 proceed/continue/yes/skip 按钮)。 */
    public static boolean confirmProceedButton(Minecraft mc) {
        if (mc.screen == null) {
            return false;
        }
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof Button button && isProceedButton(button)) {
                button.onPress();
                return true;
            }
        }
        return false;
    }

    private static boolean isProceedButton(Button button) {
        String label = button.getMessage().getString();
        return label.equals(CommonComponents.GUI_PROCEED.getString())
                || label.equals(CommonComponents.GUI_CONTINUE.getString())
                || label.equals(CommonComponents.GUI_YES.getString())
                || label.equals(Component.translatable("selectWorld.backupJoinSkipButton").getString());
    }
}
