package com.arsenalgraft.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.stream.Stream;

/** 改造报价里可互换的材料:写着橡木原木的条目收任意主世界原木,开局群系不决定能不能造。 */
public final class MaterialSubstitutes {

    private static final ResourceLocation OAK_LOG = ResourceLocation.withDefaultNamespace("oak_log");
    private static final List<ResourceLocation> LOGS = Stream.of(
                    "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry")
            .map(wood -> ResourceLocation.withDefaultNamespace(wood + "_log"))
            .toList();

    private MaterialSubstitutes() {}

    /** 满足该条目的全部物品,条目本身排在最前、优先扣。 */
    public static List<ResourceLocation> accepted(ResourceLocation requirement) {
        return OAK_LOG.equals(requirement) ? LOGS : List.of(requirement);
    }

    @Nullable
    public static Component groupName(ResourceLocation requirement) {
        return OAK_LOG.equals(requirement) ? Component.translatable("material.arsenalgraft.any_log") : null;
    }
}
