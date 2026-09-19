package com.arsenalgraft.client;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 隔离验收的**前置断言**：配置错了就当场报错，绝不退回默认值继续跑。
 *
 * <p>动机来自两次真实误诊：`four5` 的三台并发客机因为 `conquestMultiplayerGuest` 没有被转发，
 * 全部退回默认身份 {@code RealmGuest} 互相顶下线，日志上却像“完整阶梯＋四并发跑不完”；
 * 而“工作区源码陈旧”曾把两个 host 抢同一端口伪装成 `BindException`。
 * 这两类问题都不是产品缺陷，却各自消耗了一整轮诊断。把它们变成显式失败，是脚手架的责任。</p>
 *
 * <p>约定：断言失败时先记一条失败检查（保证终态 JSON 里能看到原因），再抛异常让驱动立即收尾。</p>
 */
final class ValidationPreflight {
    private ValidationPreflight() {}

    /** 场景需要的系统属性必须由命令行显式提供：缺失 = 忘了传或忘了转发。 */
    static void requireProperty(String prefix, String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            violate(prefix, "preflight_property_" + key, "缺少必需的系统属性 " + key
                    + "（必须显式提供；静默使用默认值会让本轮测的不是想测的东西）");
        }
        ok(prefix, "preflight_property_" + key, key + " 已显式提供");
    }

    /** 布尔条件断言（用于“名字数量必须等于并发人数”这类一致性）。 */
    static void requireTrue(String prefix, String name, boolean condition, String detail) {
        if (!condition) violate(prefix, name, detail);
        ok(prefix, name, detail);
    }

    /** 并发身份必须非空且互不相同：同一个离线身份会被服务端当成重复登录互踢。 */
    static void requireDistinct(String prefix, String label, List<String> values) {
        Set<String> seen = new HashSet<>();
        List<String> bad = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank() || !seen.add(value)) bad.add(String.valueOf(value));
        }
        if (!bad.isEmpty()) {
            violate(prefix, "preflight_distinct", label + " 必须非空且互不相同，实际为 " + values + "（重复/空：" + bad + "）");
        }
        ok(prefix, "preflight_distinct", label + " 非空且互不相同：" + values);
    }

    /** 跨端共享的目录必须是绝对路径：相对路径会按各自工作区解析，两端读写不同目录。 */
    static void requireAbsolutePath(String prefix, String key, String value) {
        if (value == null || !Path.of(value).isAbsolute()) {
            violate(prefix, "preflight_absolute_" + key, key + " 必须是绝对路径，实际为 " + value
                    + "（相对路径会按各工作区解析，导致两端串不到一起）");
        }
        ok(prefix, "preflight_absolute_" + key, key + " 是绝对路径：" + value);
    }

    /** 新一轮开始前，共享目录里不能留着上一轮的控制／应答／失败文件。 */
    static void requireFreshSharedDir(String prefix, Path directory) {
        List<String> stale = new ArrayList<>();
        for (String name : List.of("control.json", "ack.json", "guest-failure.txt")) {
            if (Files.exists(directory.resolve(name))) stale.add(name);
        }
        if (!stale.isEmpty()) {
            violate(prefix, "preflight_fresh_shared_dir", "共享目录 " + directory + " 里有上一轮残留 " + stale
                    + "：请换一个新目录（否则客机会读到旧指令直接收尾）");
        }
        ok(prefix, "preflight_fresh_shared_dir", "共享目录是新一轮，无 control/ack/failure 残留：" + directory);
    }

    /** 回环端口必须空闲：被占用时的失败会被误读成产品缺陷（曾经当成 BindException 查了很久）。 */
    static void requireFreePort(String prefix, int port) {
        try (ServerSocket probe = new ServerSocket()) {
            // 与真实监听（Netty）保持同一口径：开 SO_REUSEADDR，只抓“另一个活动监听”，
            // 不把 TIME_WAIT 误报成占用（阶段 58 停服重开会重新 listen 同一端口）。
            probe.setReuseAddress(true);
            probe.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port));
        } catch (IOException failure) {
            violate(prefix, "preflight_port_free", "回环端口 " + port + " 已被占用，无法开始本轮："
                    + failure + "（另一轮运行、残留监听或端口写错？）");
        }
        ok(prefix, "preflight_port_free", "回环端口 " + port + " 空闲");
    }

    private static void violate(String prefix, String name, String detail) {
        AutoShotSupport.check(prefix, name, false, detail);
        throw new IllegalStateException(detail);
    }

    private static void ok(String prefix, String name, String detail) {
        AutoShotSupport.check(prefix, name, true, detail);
    }
}
