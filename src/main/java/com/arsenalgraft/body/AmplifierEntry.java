package com.arsenalgraft.body;

import java.util.Locale;

/**
 * 一个放大器的单条声明(深度构筑):把 {@code category} 类器官的输出乘以 {@code (1 + rate)}。
 * 一个放大器模板的 {@code amplifies} 表展开为多个条目(每个类目一条)。
 *
 * @param category 目标类目(kinetic/arcane/flesh… 或内置总线类目 attack/cast/…,
 *                 或元类目 {@code amplifier})
 * @param rate     基准速率倍率增量,∈ (0, 1.0](JSON 解析层已校验)
 * @param selfClass 放大器自己所属的类目(空 = 不参与跨类强化环)
 * @param level    器官等级(等级化第二批落地前恒为 1;速率按 growth^(L-1) 缩放)
 */
public record AmplifierEntry(String category, double rate, String selfClass, int level) {

    public AmplifierEntry {
        category = category == null ? "" : category.trim().toLowerCase(Locale.ROOT);
        selfClass = selfClass == null ? "" : selfClass.trim().toLowerCase(Locale.ROOT);
        level = Math.max(1, level);
    }
}
