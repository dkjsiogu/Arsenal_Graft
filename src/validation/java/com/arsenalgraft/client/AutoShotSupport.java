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
    private static final java.util.Map<String, java.util.List<java.util.Map<String, Object>>> CHECKS = new java.util.LinkedHashMap<>();
    private static final java.util.Map<String, String> WAIVERS = new java.util.LinkedHashMap<>();
    private AutoShotSupport() {
    }

    /** 在隔离运行中选择 GUI 缩放；未指定时保留游戏默认值。 */
    public static void configureGuiScale(Minecraft mc) {
        Integer scale = Integer.getInteger("arsenalgraft.validationGuiScale");
        if (scale != null && !scale.equals(mc.options.guiScale().get())) {
            mc.options.guiScale().set(scale);
            mc.resizeDisplay();
        }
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
        check(prefix, "failure", false, reason);
        writeResult(mc, prefix, false, reason);
        onFail.run();
    }

    /** 记录实际断言，失败会锁存到最终结果，不允许随后被正常退出覆盖。 */
    public static synchronized void check(String prefix, String name, boolean passed, String detail) {
        CHECKS.computeIfAbsent(prefix, ignored -> new java.util.ArrayList<>())
                .add(java.util.Map.of("name", name, "passed", passed, "detail", detail));
        ArsenalGraft.LOGGER.info("[{}] {} {}: {}", prefix, passed ? "PASS" : "FAIL", name, detail);
    }

    /** 显式声明"本场景不逐条登记断言"及理由；未声明时空断言一律判 FAIL，声明会写进结果 JSON 的 checksWaiver。 */
    public static synchronized void waiveChecks(String prefix, String reason) {
        WAIVERS.put(prefix, reason);
        ArsenalGraft.LOGGER.info("[{}] checks waiver: {}", prefix, reason);
    }

    /** 仅在场景真正走到末阶段时调用；构建任务会检查这份完成标志。 */
    public static void complete(Minecraft mc, String prefix, String scope) {
        if (Boolean.getBoolean("arsenalgraft.validationForceFailure")) {
            check(prefix, "intentional_failure_probe", false, "显式故障注入：验证 Gradle 不接受失败结果");
        }
        writeResult(mc, prefix, true, scope);
    }

    private static synchronized void writeResult(Minecraft mc, String prefix, boolean completed, String scope) {
        var checks = CHECKS.getOrDefault(prefix, java.util.List.of());
        String waiver = WAIVERS.get(prefix);
        boolean vacuous = completed && checks.isEmpty() && (waiver == null || waiver.isBlank());
        boolean passed = completed && !vacuous
                && checks.stream().allMatch(check -> Boolean.TRUE.equals(check.get("passed")));
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("scenario", prefix);
        result.put("status", passed ? "PASS" : "FAIL");
        result.put("completion", completed);
        result.put("scope", scope);
        result.put("checks", checks);
        result.put("checksWaiver", waiver);
        if (vacuous) {
            result.put("reason", "场景完成时没有任何断言，且未声明 checksWaiver；请登记实际断言，"
                    + "或调用 AutoShotSupport.waiveChecks(prefix, 理由) 显式声明");
        }
        result.put("timestamp", java.time.Instant.now().toString());
        try {
            java.nio.file.Path directory = mc.gameDirectory.toPath().resolve("validation");
            java.nio.file.Files.createDirectories(directory);
            java.nio.file.Files.writeString(directory.resolve(prefix + ".json"),
                    new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(result),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException("无法写入实机验收结果", exception);
        }
        ArsenalGraft.LOGGER.info("[{}] RESULT={} completion={} checks={} waiver={} scope={}", prefix,
                passed ? "PASS" : "FAIL", completed, checks.size(), waiver == null ? "none" : waiver, scope);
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
