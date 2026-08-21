package com.arsenalgraft.command;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.network.SyncCatalogPacket;
import com.arsenalgraft.network.SyncRiftDebugPreviewPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualRuntime;
import com.arsenalgraft.rift.RiftRitualState;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = ArsenalGraft.MODID)
public class ArsenalCommands {
    private static final String CUBOID_DIAGNOSTIC_RESOURCE = "cuboid_solid_diagnostic_strip";
    private static final Map<UUID, DebugPreviewAnchor> DEBUG_PREVIEW_ANCHORS = new ConcurrentHashMap<>();

    private static final SuggestionProvider<CommandSourceStack> TEMPLATE_SUGGESTIONS = (context, builder) -> {
        for (ResourceLocation id : ModificationRegistry.getAllTemplateIds()) {
            builder.suggest(id.toString());
        }
        return builder.buildFuture();
    };
    private static final SuggestionProvider<CommandSourceStack> RIFT_ROUTE_SUGGESTIONS = (context, builder) -> {
        for (RiftRitualRoute route : RiftRitualRoute.values()) {
            builder.suggest(route.id());
        }
        return builder.buildFuture();
    };
    private static final SuggestionProvider<CommandSourceStack> RIFT_PHASE_SUGGESTIONS = (context, builder) -> {
        for (RiftRitualPhase phase : RiftRitualPhase.values()) {
            builder.suggest(phase.id());
        }
        return builder.buildFuture();
    };
    /** 调试场景名:与 RiftDebugScenes 的入口一一对应。 */
    private static final SuggestionProvider<CommandSourceStack> RIFT_SCENE_SUGGESTIONS = (context, builder) -> {
        builder.suggest("mechanical");
        builder.suggest("magic");
        builder.suggest("backlash");
        builder.suggest("nether_backlash");
        builder.suggest("host_relay");
        builder.suggest("hybrid_stabilizer");
        return builder.buildFuture();
    };

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("arsenal")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("list")
                        .executes(ArsenalCommands::listTemplates))
                .then(Commands.literal("installed")
                        .executes(context -> listInstalled(context, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> listInstalled(context,
                                        EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("grant")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("template", ResourceLocationArgument.id())
                                        .suggests(TEMPLATE_SUGGESTIONS)
                                        .executes(ArsenalCommands::grantModification))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("modificationId", StringArgumentType.string())
                                        .executes(ArsenalCommands::removeModification))))
                .then(Commands.literal("upgrade")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("template", ResourceLocationArgument.id())
                                        .suggests(TEMPLATE_SUGGESTIONS)
                                        .executes(ArsenalCommands::upgradeModification))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ArsenalCommands::clearModifications)))
                .then(Commands.literal("reload")
                        .executes(ArsenalCommands::reloadData))
                .then(Commands.literal("rift")
                        .then(Commands.literal("start")
                                .then(Commands.argument("route", StringArgumentType.word())
                                        .suggests(RIFT_ROUTE_SUGGESTIONS)
                                        .executes(ArsenalCommands::startRiftDemo)))
                        .then(Commands.literal("phase")
                                .then(Commands.argument("phase", StringArgumentType.word())
                                        .suggests(RIFT_PHASE_SUGGESTIONS)
                                        .executes(ArsenalCommands::setRiftPhase)))
                        .then(Commands.literal("return")
                                .executes(ArsenalCommands::returnRift))
                        .then(Commands.literal("stop")
                                .executes(ArsenalCommands::stopRift))
                        .then(Commands.literal("status")
                                .executes(ArsenalCommands::riftStatus))
                        .then(Commands.literal("prepare")
                                .then(Commands.argument("scene", StringArgumentType.word())
                                        .suggests(RIFT_SCENE_SUGGESTIONS)
                                        .executes(ArsenalCommands::prepareRiftScene)))
                        .then(Commands.literal("force-backlash")
                                .executes(context -> forceBacklash(context, 4))
                                .then(Commands.argument("attackers", IntegerArgumentType.integer(1, 64))
                                        .executes(context -> forceBacklash(context,
                                                IntegerArgumentType.getInteger(context, "attackers")))))
                        .then(Commands.literal("claim-vessel")
                                .executes(ArsenalCommands::claimRiftVessel)))
                .then(Commands.literal("debug")
                        .then(Commands.literal("cuboids")
                                .executes(ArsenalCommands::showCuboidDebugPreview))
                        .then(Commands.literal("magic")
                                .executes(ArsenalCommands::restoreMagicCorePreview))
                        .then(Commands.literal("clear")
                                .executes(ArsenalCommands::clearDebugPreview)))
                .then(Commands.literal("status")
                        .executes(ArsenalCommands::showStatus))
        );

        ArsenalGraft.LOGGER.info("Arsenal commands registered");
    }

    private static int listTemplates(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Collection<ResourceLocation> templates = ModificationRegistry.getAllTemplateIds();

        source.sendSuccess(() -> colored("已注册的改造模板 (" + templates.size() + "):", ChatFormatting.GOLD), false);

        for (ResourceLocation id : templates) {
            ModificationTemplate template = ModificationRegistry.getTemplate(id);
            if (template != null) {
                Component line = Component.empty()
                        .append(colored("- ", ChatFormatting.GRAY))
                        .append(colored(id.toString(), ChatFormatting.WHITE))
                        .append(colored(" (" + template.getSlotType().name()
                                + ", " + template.getComponents().size() + "组件)", ChatFormatting.GRAY));
                source.sendSuccess(() -> line, false);
            }
        }

        return templates.size();
    }

    private static int listInstalled(CommandContext<CommandSourceStack> context, ServerPlayer targetPlayer) {
        CommandSourceStack source = context.getSource();

        try {
            ServerPlayer player = targetPlayer != null ? targetPlayer : source.getPlayerOrException();
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            Collection<InstalledModification> mods = data.getAllModifications();

            source.sendSuccess(() -> colored(
                    "玩家 " + player.getName().getString() + " 的改造 (" + mods.size() + "):",
                    ChatFormatting.GOLD), false);

            for (InstalledModification mod : mods) {
                Component line = Component.empty()
                        .append(colored("- ", ChatFormatting.GRAY))
                        .append(colored(mod.getId(), ChatFormatting.WHITE))
                        .append(colored(" (模板: " + mod.getTemplateId()
                                + ", 槽位: " + mod.getSlotType().name() + ")", ChatFormatting.GRAY));
                source.sendSuccess(() -> line, false);
            }

            return mods.size();
        } catch (Exception e) {
            source.sendFailure(colored("无法获取玩家: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int grantModification(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            ResourceLocation templateId = ResourceLocationArgument.getId(context, "template");
            var installed = ModificationRegistry.grantModification(player, templateId);

            if (installed != null) {
                // 缓存失效与同步由 ModificationRegistry 统一广播

                source.sendSuccess(() -> colored(
                        "成功为玩家 " + player.getName().getString() + " 安装改造 " + templateId,
                        ChatFormatting.GREEN), true);
                return 1;
            }

            source.sendFailure(colored("安装改造失败，模板不存在或已达到安装上限", ChatFormatting.RED));
            return 0;
        } catch (Exception e) {
            source.sendFailure(colored("命令执行失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int upgradeModification(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            net.minecraft.resources.ResourceLocation templateId = ResourceLocationArgument.getId(context, "template");
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            com.arsenalgraft.api.InstalledModification target = null;
            for (com.arsenalgraft.api.InstalledModification mod : data.getAllModifications()) {
                if (mod.getTemplate() != null && mod.getTemplate().getId().equals(templateId)) {
                    target = mod;
                    break;
                }
            }
            if (target == null) {
                source.sendFailure(colored("玩家没有该改造: " + templateId, ChatFormatting.RED));
                return 0;
            }
            com.arsenalgraft.api.InstalledModification upgraded = data.upgradeModification(player, target.getSlotId());
            if (upgraded == null) {
                source.sendFailure(colored("升级失败(未配置 levelable / 材料不足 / 已满级)", ChatFormatting.RED));
                return 0;
            }
            com.arsenalgraft.network.ModificationDataSync.sync(player, "upgrade command");
            source.sendSuccess(() -> colored(
                    "玩家 " + player.getName().getString() + " 的 " + templateId + " 升级到 Lv" + upgraded.getLevel(),
                    ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("命令执行失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int removeModification(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            String modificationId = StringArgumentType.getString(context, "modificationId");
            boolean success = ModificationRegistry.removeModification(player, modificationId);

            if (success) {
                // 缓存失效与同步由 ModificationRegistry 统一广播

                source.sendSuccess(() -> colored(
                        "成功移除玩家 " + player.getName().getString() + " 的改造 " + modificationId,
                        ChatFormatting.GREEN), true);
                return 1;
            }

            source.sendFailure(colored("移除改造失败，改造不存在", ChatFormatting.RED));
            return 0;
        } catch (Exception e) {
            source.sendFailure(colored("命令执行失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int clearModifications(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

            int count = data.getAllModifications().size();
            data.clearAllModifications(player);
            MechanicalArmWeaponCache.invalidate(player.getUUID());
            com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "命令清除改造");

            source.sendSuccess(() -> colored(
                    "成功清除玩家 " + player.getName().getString() + " 的 " + count + " 个改造",
                    ChatFormatting.GREEN), true);
            return count;
        } catch (Exception e) {
            source.sendFailure(colored("命令执行失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int reloadData(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        var server = source.getServer();

        source.sendSuccess(() -> colored("正在重新加载数据包...", ChatFormatting.YELLOW), false);
        server.reloadResources(server.getPackRepository().getSelectedIds())
                .thenRun(() -> server.execute(() -> {
                    PacketDistributor.sendToAllPlayers(SyncCatalogPacket.create());
                    source.sendSuccess(() -> colored("改造数据重新加载完成", ChatFormatting.GREEN), true);
                }))
                .exceptionally(error -> {
                    server.execute(() -> source.sendFailure(colored(
                            "改造数据重新加载失败: " + error.getMessage(), ChatFormatting.RED)));
                    return null;
                });

        return 1;
    }

    private static int showStatus(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        int templateCount = ModificationRegistry.getAllTemplateIds().size();
        boolean axiomCoreLoaded = ArsenalGraft.isAxiomCoreLoaded();

        source.sendSuccess(() -> colored("===== ArsenalGraft 状态 =====", ChatFormatting.GOLD), false);
        source.sendSuccess(() -> statusLine("版本: ", ArsenalGraft.VERSION), false);
        source.sendSuccess(() -> statusLine("已注册模板: ", Integer.toString(templateCount)), false);
        source.sendSuccess(() -> Component.empty()
                .append(colored("AxiomCore 集成: ", ChatFormatting.GRAY))
                .append(colored(axiomCoreLoaded ? "已启用" : "未加载",
                        axiomCoreLoaded ? ChatFormatting.GREEN : ChatFormatting.GRAY)), false);

        return 1;
    }

    private static int showCuboidDebugPreview(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            ServerLevel level = player.serverLevel();
            clearDebugPreviewSite(player);

            BlockPos origin = player.blockPosition().offset(0, 0, 14);
            prepareCuboidDebugSpace(level, origin);
            level.setBlockAndUpdate(origin, ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get().defaultBlockState());
            DEBUG_PREVIEW_ANCHORS.put(player.getUUID(), new DebugPreviewAnchor(level.dimension(), origin));

            RiftRitualRuntime.stop(player);
            PacketDistributor.sendToPlayer(player,
                    new SyncRiftDebugPreviewPacket(CUBOID_DIAGNOSTIC_RESOURCE, level.dimension(), origin));
            teleportToCuboidDebugView(player, level, origin);

            source.sendSuccess(() -> colored(
                    "Cuboid diagnostic preview spawned. Use /arsenal debug magic to restore the magic core.",
                    ChatFormatting.GREEN), false);
            source.sendSuccess(() -> colored(
                    "Front order left-to-right: thin shell, no-cull thick shell, culled cube, layered cube, layered deep cuboid, separated slices, voxel fill, hollow frame, rotated layered cube.",
                    ChatFormatting.AQUA), false);
            source.sendSuccess(() -> colored(
                    "Back row: vanilla blocks for comparison.",
                    ChatFormatting.GRAY), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("Cuboid diagnostic preview failed: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int clearDebugPreview(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            int cleared = clearDebugPreviewSite(player);
            source.sendSuccess(() -> colored("Cuboid diagnostic preview cleared. Removed sites: " + cleared,
                    ChatFormatting.GRAY), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("Clearing cuboid diagnostic preview failed: " + e.getMessage(),
                    ChatFormatting.RED));
            return 0;
        }
    }

    private static int restoreMagicCorePreview(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            clearDebugPreviewSelection(player);
            RiftRitualState state = RiftRitualRuntime.startDemo(player, RiftRitualRoute.MAGIC);
            source.sendSuccess(() -> colored(
                    "Magic core restored: " + state.route().id() + " / " + state.phase().id(),
                    ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("Restoring magic core failed: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static void prepareCuboidDebugSpace(ServerLevel level, BlockPos origin) {
        level.setDayTime(6000L);
        level.setWeatherParameters(0, 0, false, false);
        for (int x = -12; x <= 12; x++) {
            for (int z = -20; z <= 4; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
                for (int y = 0; y <= 5; y++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        placeCuboidDebugReferenceBlocks(level, origin);
    }

    private static void placeCuboidDebugReferenceBlocks(ServerLevel level, BlockPos origin) {
        level.setBlockAndUpdate(origin.offset(-8, 0, 3), Blocks.MAGMA_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(-6, 0, 3), Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(-4, 0, 3), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(-2, 0, 3), Blocks.PURPUR_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(0, 0, 3), Blocks.LAPIS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(2, 0, 3), Blocks.QUARTZ_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(4, 0, 3), Blocks.COPPER_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(6, 0, 3), Blocks.DEEPSLATE_TILES.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(8, 0, 3), Blocks.AMETHYST_BLOCK.defaultBlockState());
    }

    private static void teleportToCuboidDebugView(ServerPlayer player, ServerLevel level, BlockPos origin) {
        Vec3 feet = new Vec3(origin.getX() + 0.5D, origin.getY(), origin.getZ() - 18.0D);
        Vec3 eye = feet.add(0.0D, player.getEyeHeight(), 0.0D);
        Vec3 target = Vec3.atCenterOf(origin).add(0.0D, 1.05D, 0.0D);
        Vec3 delta = target.subtract(eye);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0D);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        player.teleportTo(level, feet.x, feet.y, feet.z, yaw, pitch);
        player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        player.setNoGravity(false);
    }

    private static int clearDebugPreviewAnchor(ServerPlayer player) {
        DebugPreviewAnchor anchor = DEBUG_PREVIEW_ANCHORS.remove(player.getUUID());
        if (anchor == null) {
            return 0;
        }
        ServerLevel level = player.getServer().getLevel(anchor.dimension());
        if (level != null && clearCuboidDebugSite(level, anchor.pos())) {
            return 1;
        }
        return 0;
    }

    private static void clearDebugPreviewSelection(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket("", player.serverLevel().dimension(), BlockPos.ZERO));
    }

    private static int clearDebugPreviewSite(ServerPlayer player) {
        int cleared = clearDebugPreviewAnchor(player);
        cleared += clearNearbyCuboidDebugSites(player);
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket("", player.serverLevel().dimension(), BlockPos.ZERO));
        return cleared;
    }

    private static int clearNearbyCuboidDebugSites(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        int cleared = 0;
        BlockPos playerPos = player.blockPosition();
        for (BlockPos candidate : BlockPos.betweenClosed(
                playerPos.offset(-32, -6, -32),
                playerPos.offset(32, 8, 32))) {
            BlockPos pos = candidate.immutable();
            if (isCuboidDebugSite(level, pos) && clearCuboidDebugSite(level, pos)) {
                cleared++;
            }
        }
        return cleared;
    }

    private static boolean isCuboidDebugSite(ServerLevel level, BlockPos origin) {
        return level.getBlockState(origin).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())
                && level.getBlockState(origin.offset(-8, 0, 3)).is(Blocks.MAGMA_BLOCK)
                && level.getBlockState(origin.offset(-6, 0, 3)).is(Blocks.GOLD_BLOCK)
                && level.getBlockState(origin.offset(-4, 0, 3)).is(Blocks.IRON_BLOCK)
                && level.getBlockState(origin.offset(-2, 0, 3)).is(Blocks.PURPUR_BLOCK)
                && level.getBlockState(origin.offset(0, 0, 3)).is(Blocks.LAPIS_BLOCK)
                && level.getBlockState(origin.offset(2, 0, 3)).is(Blocks.QUARTZ_BLOCK)
                && level.getBlockState(origin.offset(4, 0, 3)).is(Blocks.COPPER_BLOCK)
                && level.getBlockState(origin.offset(6, 0, 3)).is(Blocks.DEEPSLATE_TILES)
                && level.getBlockState(origin.offset(8, 0, 3)).is(Blocks.AMETHYST_BLOCK);
    }

    private static boolean clearCuboidDebugSite(ServerLevel level, BlockPos origin) {
        if (!level.getBlockState(origin).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return false;
        }
        level.setBlockAndUpdate(origin, Blocks.AIR.defaultBlockState());
        clearCuboidDebugReferenceBlocks(level, origin);
        return true;
    }

    private static void clearCuboidDebugReferenceBlocks(ServerLevel level, BlockPos origin) {
        for (int x = -8; x <= 8; x += 2) {
            level.setBlockAndUpdate(origin.offset(x, 0, 3), Blocks.AIR.defaultBlockState());
        }
    }

    private static int startRiftDemo(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            RiftRitualRoute route = RiftRitualRoute.fromId(StringArgumentType.getString(context, "route"));
            clearDebugPreviewSelection(player);
            RiftRitualState state = RiftRitualRuntime.startDemo(player, route);
            source.sendSuccess(() -> colored(
                    "镇守仪式已启动: " + state.route().id() + " / " + state.phase().id(),
                    ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("启动镇守仪式失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int setRiftPhase(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            RiftRitualPhase phase = RiftRitualPhase.fromId(StringArgumentType.getString(context, "phase"));
            RiftRitualState state = RiftRitualRuntime.setPhase(player, phase);
            source.sendSuccess(() -> colored(
                    "镇守仪式阶段: " + state.phase().id(),
                    ChatFormatting.YELLOW), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("切换镇守仪式阶段失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int returnRift(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            clearDebugPreviewSelection(player);
            RiftRitualRuntime.requestReturn(player);
            source.sendSuccess(() -> colored("镇守仪式进入归还", ChatFormatting.AQUA), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("归还镇守仪式失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int stopRift(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            clearDebugPreviewSelection(player);
            RiftRitualRuntime.stop(player);
            source.sendSuccess(() -> colored("镇守仪式已停止", ChatFormatting.GRAY), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("停止镇守仪式失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int riftStatus(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            RiftRitualState state = RiftRitualRuntime.current(player);
            source.sendSuccess(() -> colored("===== 镇守仪式 =====", ChatFormatting.GOLD), false);
            source.sendSuccess(() -> statusLine("维度: ", state.dimensionKey().toString()), false);
            source.sendSuccess(() -> statusLine("路线: ", state.route().id()), false);
            source.sendSuccess(() -> statusLine("阶段: ", state.phase().id()), false);
            source.sendSuccess(() -> statusLine("抽取: ", Integer.toString(Math.round(state.extractionRate() * 100))), false);
            source.sendSuccess(() -> statusLine("容器: ", Integer.toString(Math.round(state.vesselFill() * 100))), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("读取镇守仪式失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    /**
     * 调试场景搭建。场景动作能清区块/刷怪/改难度/传玩家/自动装改造,必须同时满足
     * 权限 2 与验收开关:仅 autoshot 验收环境允许,误开属性时命令入口仍可拦截。
     */
    private static int prepareRiftScene(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!RiftDebugScenes.autoShotDebugEnabled()) {
            source.sendFailure(colored("调试场景仅在验收模式(autoshot)下可用", ChatFormatting.RED));
            return 0;
        }
        try {
            ServerPlayer player = source.getPlayerOrException();
            String scene = StringArgumentType.getString(context, "scene");
            switch (scene) {
                case "mechanical" -> RiftDebugScenes.prepareMechanicalScene(player);
                case "magic" -> RiftDebugScenes.prepareMagicCoreVisualScene(player);
                case "backlash" -> RiftDebugScenes.prepareBacklashScene(player);
                case "nether_backlash" -> RiftDebugScenes.prepareNetherBacklashScene(player);
                case "host_relay" -> RiftDebugScenes.prepareHostRelayScene(player);
                case "hybrid_stabilizer" -> RiftDebugScenes.ensurePlayerStabilizerLoadout(player);
                default -> {
                    source.sendFailure(colored("未知场景: " + scene, ChatFormatting.RED));
                    return 0;
                }
            }
            source.sendSuccess(() -> colored("镇守调试场景已搭建: " + scene, ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("搭建镇守调试场景失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int forceBacklash(CommandContext<CommandSourceStack> context, int attackers) {
        CommandSourceStack source = context.getSource();
        if (!RiftDebugScenes.autoShotDebugEnabled()) {
            source.sendFailure(colored("伪造受击仅在验收模式(autoshot)下可用", ChatFormatting.RED));
            return 0;
        }
        try {
            ServerPlayer player = source.getPlayerOrException();
            RiftRitualState state = RiftRitualRuntime.forceBacklashPulse(player, attackers);
            source.sendSuccess(() -> colored("已伪造受击脉冲: 攻击者=" + attackers
                    + " 阶段=" + state.phase().id(), ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("伪造受击失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static int claimRiftVessel(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!RiftDebugScenes.autoShotDebugEnabled()) {
            source.sendFailure(colored("自动领取仅在验收模式(autoshot)下可用", ChatFormatting.RED));
            return 0;
        }
        try {
            ServerPlayer player = source.getPlayerOrException();
            RiftDebugScenes.claimAutoShotVessel(player);
            source.sendSuccess(() -> colored("已触发自动领取验收容器", ChatFormatting.GREEN), true);
            return 1;
        } catch (Exception e) {
            source.sendFailure(colored("自动领取失败: " + e.getMessage(), ChatFormatting.RED));
            return 0;
        }
    }

    private static Component statusLine(String label, String value) {
        return Component.empty()
                .append(colored(label, ChatFormatting.GRAY))
                .append(colored(value, ChatFormatting.WHITE));
    }

    private static Component colored(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(color);
    }

    /** 登出清理调试预览锚点:单机同 JVM 换存档后旧世界坐标不应残留到新世界。 */
    public static void cleanupPlayer(UUID playerId) {
        DEBUG_PREVIEW_ANCHORS.remove(playerId);
    }

    private record DebugPreviewAnchor(ResourceKey<Level> dimension, BlockPos pos) {
    }
}
