package com.arsenalgraft.client;

import com.arsenalgraft.client.render.RealmSandboxMesh;
import com.arsenalgraft.realm.RealmGatePlacement;
import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmRuntime;
import com.arsenalgraft.realm.RealmSafeArrival;
import com.arsenalgraft.realm.RealmSavedData;
import com.arsenalgraft.realm.RealmSurvey;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 界门沙盘的独立验收夹具：一扇地形界域的门（真实地形）＋一扇空世界家园的门（只有入口平台），
 * 两个机位、查看期间的区块加载账、门内挖放的新鲜度。
 */
final class RealmSandboxScenario {
    static final String PREFIX = "realmSandboxShot";
    /** 每个机位停多久再抓帧：等服务端传送后相机跟随到位。 */
    static final int VIEW_TICKS = 12;
    /** 两个机位至少拉开这么远，视差才是真的换了机位。 */
    static final double MIN_VIEWPOINT_GAP = 1.5;
    /**
     * 旧「门口小窗」的边长（格）。生产侧的取景早已不是这个口径：门里下发的是「跟着已勘测范围走、边长封顶」
     * 的整座世界模型，窗长由生产侧的 exploredWindow ＋ MODEL_MAX 决定，与这里无关。
     *
     * <p>这里只剩一个用途：当一条地板——整座世界帧至少要铺出旧窗口一半的取样行
     * （调用者见 {@code RealmSandboxAutoShot} 的 {@code thumb_rows_terraced}：{@code rows() >= WINDOW / 2}）。
     * 它不代表任何取样窗口径，别再拿它当窗长断言。</p>
     */
    static final int WINDOW = 24;
    /** 夹具声明「已远行」的格距（格）：比旧「门口 24×24」窗口（96 格跨度）大一倍以上，取景退回旧窗口才会红。 */
    static final int DECLARED_FAR = 176;

    static volatile UUID realmId, homeId, frame;
    static volatile ResourceKey<Level> from, to;
    static volatile Vec3 origin, destination, viewpointA, viewpointB;
    static volatile Direction normal;
    static volatile boolean gateReady;
    static volatile boolean markersPlaced;
    static volatile double selfX, selfY, selfZ, otherX, otherY, otherZ, structureX, structureY, structureZ;
    /** 声明远行时实际铺开的格距与格数（越界会自动收小，读数要如实记下来）。 */
    static volatile int declaredFar = -1, declaredCells = 0;
    /** 声明之后快照网格的步长与已勘测跨度（格）：客户端判「模型有没有跟着变粗、取景有没有包住」。 */
    static volatile int declaredGridStep = -1, declaredExploredSpan = -1;
    private static ServerPlayer visitor;
    private static BlockPos coreSeed;
    private static double[] poseA;
    private static boolean siteReady;
    private static boolean homeRequested;
    private static volatile long viewStart;
    private static BlockPos siteFeet;
    private static float siteYaw;
    private static volatile int loadedBefore = -1, loadedAfter = -1;
    private static volatile BlockPos churnAt;
    /** 树冠夹具只种一次。 */
    private static boolean canopyPlanted;
    private static volatile int churnBefore = -1;
    /** 门框剪影取样机位上的通视点数（门洞九点里看到几点）：环境前提判据读它。 */
    static volatile int gateArtVisible = -1;
    /** 上面那个机位的读数说明（位置＋通视点数），给环境前提判据的 detail 用。 */
    static volatile String gateArtSite = "";
    /** 遮挡对照的两次通视读数：铺上树叶墙之后、撤掉之后。 */
    static volatile int occludedVisible = -1, clearedVisible = -1;
    /** 门框剪影对照用的「故意遮挡」：铺过哪几格树叶，撤的时候照单清掉。 */
    private static boolean gateOccluded;
    private static final List<BlockPos> gateOccluders = new ArrayList<>();

    private RealmSandboxScenario() {}

    /** 固定白天、关随机刻：两个机位的截图之间不能有别的变化，像素差才归因得到沙盘。 */
    static String setup(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, player.server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.setDayTime(6000);
        if (!siteReady && !chooseSite(player, level)) return "WAIT";
        if (realmId == null) {
            var record = RealmRuntime.get(player.server).create(player.getUUID(), Level.OVERWORLD.location(),
                    RealmRecord.Kind.MANIFESTATION);
            realmId = record.id();
            require("sandbox_realm_created", RealmSavedData.get(player.server).get(realmId) != null,
                    "夹具凝聚一个主世界来源的幻化界域：真实地形，用来验证满窗与视差");
        }
        return null;
    }

    /** 界门只占用现有净空、不会替我们清场，所以先在已加载的自然地形里站到一小块平地上。 */
    private static boolean chooseSite(ServerPlayer player, ServerLevel level) {
        BlockPos start = player.blockPosition();
        for (int ring = 0; ring <= 24; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
            BlockPos column = start.offset(x * 4, 0, z * 4);
            if (!level.hasChunkAt(column)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            var place = new RealmGatePlacement(feet.north(5), Direction.SOUTH);
            if (!place.clear(level) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !level.noCollision(player.getDimensions(player.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(feet)))) continue;
            player.teleportTo(level, feet.getX() + 0.5, y, feet.getZ() + 0.5, 180, 0);
            siteReady = true;
            siteFeet = feet;
            siteYaw = 180f;
            require("sandbox_gate_site", true, "只在已加载的自然地形里挑一小块平地，没有清场或铺地");
            return true;
        }
        return false;
    }

    /** 开第一扇门（地形界域）：门就绪后把两端坐标记进夹具状态。 */
    static String openTerrain(ServerPlayer player) {        var runtime = RealmRuntime.get(player.server);
        if (runtime.gates().snapshot(player.getUUID()).isEmpty()) {
            var record = RealmSavedData.get(player.server).get(realmId);
            if (record == null) return "地形界域的描述还没落盘";
            if (!runtime.gates().open(player, record)) return "开门被拒：门前净空不足（沙盘夹具需要一小块平地）";
        }
        return await(player, "地形界域");
    }

    /** 换开第二扇门（空世界家园）：同一个玩家只展开一组门，打开新的会关掉旧的。 */
    static String openHome(ServerPlayer player) {
        var runtime = RealmRuntime.get(player.server);
        if (homeId == null) {
            var home = runtime.create(player.getUUID(), Level.OVERWORLD.location(), RealmRecord.Kind.HOME);
            homeId = home.id();
            require("sandbox_home_created", RealmSavedData.get(player.server).get(homeId) != null,
                    "夹具再凝聚一个空世界家园：除了半径 12 的入口平台，整片都是空的");
        }
        if (!homeRequested) {
            homeRequested = true;
            runtime.gates().close(player.getUUID());
            // 站回当初挑好的那块平地：新门会开在同一个净空里，不另找场地。
            if (siteFeet != null) player.teleportTo(player.serverLevel(), siteFeet.getX() + 0.5, siteFeet.getY(),
                    siteFeet.getZ() + 0.5, siteYaw, 0);
            if (!runtime.gates().open(player, RealmSavedData.get(player.server).get(homeId))) return "家园开门被拒：门前净空不足";
        }
        String pending = await(player, "空世界家园");
        ResourceLocation expected = RealmSavedData.get(player.server).get(homeId).dimension();
        if (pending == null && !to.location().equals(expected)) return "WAIT";
        return pending;
    }

    /**
     * 换掉业主身上的改造：先卸掉当前全部，再装上指定流派的几件（走数据层，与工坊安装是同一张清单）。
     *
     * <p>门框每两秒按这张清单重算流派配比，所以这一步同时是「门跟着身体实时变」的输入端。</p>
     */
    static String setBodyRoute(ServerPlayer player, String route) {
        var data = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (var installed : new java.util.ArrayList<>(data.getAllModifications())) {
            data.uninstallModification(installed.getSlotId());
        }
        int wanted = route.equals("mixed") ? 4 : 3;
        int installedCount = 0;
        for (String name : templatesFor(route)) {
            if (installedCount >= wanted) break;
            var template = com.arsenalgraft.api.ModificationRegistry.getTemplate(
                    ResourceLocation.fromNamespaceAndPath("arsenalgraft", name));
            if (template != null && data.installModification(template) != null) installedCount++;
        }
        if (route.equals("none")) return null;
        return installedCount >= 2 ? null : "只装上了 " + installedCount + " 件 " + route + " 侧改造";
    }

    /** 把源世界的时间拨到分刻：昼夜对照要用同一扇门、同一机位，只换光照。 */
    static String setDayTime(ServerPlayer player, long timeOfDay) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(timeOfDay);
        return null;
    }

    private static String[] templatesFor(String route) {
        return switch (route) {
            case "mechanical" -> new String[]{"mechanical_arm", "ironhide_plating", "hydraulic_compressor", "kinetic_reservoir"};
            case "magic" -> new String[]{"arcane_wings", "void_aspect", "arcane_echo_membrane", "arcane_sprint"};
            case "flesh" -> new String[]{"predator_marking", "blood_rage_gland", "vengeful_suture", "necrotic_feeder"};
            case "mixed" -> new String[]{"mechanical_arm", "ironhide_plating", "arcane_wings", "void_aspect"};
            default -> new String[0];
        };
    }

    private static String await(ServerPlayer player, String label) {
        CompoundTag state = RealmRuntime.get(player.server).gates().snapshot(player.getUUID());
        if (state.isEmpty()) return "WAIT";
        from = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("From")));
        to = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(state.getString("To")));
        origin = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Feet")));
        normal = Direction.byName(state.getString("Normal"));
        frame = state.getUUID("Frame");
        gateReady = state.getBoolean("Ready");
        if (!gateReady) return "WAIT";
        destination = Vec3.atBottomCenterOf(BlockPos.of(state.getLong("Destination")));
        require("sandbox_gate_ready_" + label, player.server.getLevel(to) != null && state.getInt("Progress") == 100,
                label + " 加载完成、门才就绪：" + to.location());
        return null;
    }

    /** 门洞正中的世界坐标：机位与「看全门洞」判据共用，尺寸取渲染侧的门洞常量而不是写死的数字。 */
    static Vec3 openingCentre() {
        return origin.add(0, RealmSandboxMesh.OPENING_HEIGHT * 0.5, 0);
    }

    /** 站到门面一侧的两个机位：同一扇门、两个斜角，用来证明门内是真三维浮雕而不是贴图。 */
    static String stand(ServerPlayer player, int index) {
        if (index == 0 && poseA != null) return reuse(player, poseA, "机位 1");
        Direction side = normal.getClockWise();
        double depth = index == 0 ? 3.0 : 2.0;
        double across = index == 0 ? -1.8 : 1.8;
        Vec3 desired = origin.add(normal.getStepX() * depth, 0, normal.getStepZ() * depth)
                .add(side.getStepX() * across, 0, side.getStepZ() * across);
        if (!aim(player, desired)) return "机位 " + index + " 找不到安全落脚点（" + fmt(desired) + "）";
        Vec3 eye = player.getEyePosition();
        if (index == 0) { viewpointA = eye; poseA = new double[]{player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot()}; } else viewpointB = eye;
        AutoShotSupport.check(PREFIX, "sandbox_viewpoint_" + index, true,
                "机位 " + (index + 1) + "：" + fmt(player.position()) + "，看向门中心 " + fmt(openingCentre()));
        return null;
    }

    /** 回到同一个机位时必须落回同一串姿态：否则「同一机位重拍」的像素噪声会把视差判据冲掉。 */
    private static String reuse(ServerPlayer player, double[] pose, String label) {
        player.teleportTo(player.serverLevel(), pose[0], pose[1], pose[2], (float) pose[3], (float) pose[4]);
        viewpointA = player.getEyePosition();
        AutoShotSupport.check(PREFIX, "sandbox_viewpoint_reuse", true,
                label + "回到原姿态：" + fmt(player.position()));
        return null;
    }

    /** 正对门面、退开一段距离的机位：留一张能看清整扇门长什么样的验收图（只挑落脚点，不动方块）。 */
    static String standFront(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 centre = openingCentre();
        for (double depth : new double[]{6.0, 7.0, 5.0, 8.0, 4.5}) {
            Vec3 desired = origin.add(normal.getStepX() * depth, 0, normal.getStepZ() * depth);
            Vec3 safe = RealmSafeArrival.find(level, BlockPos.containing(desired), player);
            if (safe == null) continue;
            Vec3 eye = safe.add(0, player.getEyeHeight(), 0);
            Vec3 diff = centre.subtract(eye);
            float yaw = (float) (Mth.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
            float pitch = (float) (-(Mth.atan2(diff.y, Math.sqrt(diff.x * diff.x + diff.z * diff.z))
                    * (180.0 / Math.PI)));
            player.teleportTo(level, safe.x, safe.y, safe.z, yaw, pitch);
            AutoShotSupport.check(PREFIX, "sandbox_front_site", true,
                    "正对门面机位：" + fmt(player.position()) + "，离门 " + String.format("%.2f", depth) + " 格");
            return null;
        }
        return "正对门面的定妆机位找不到落脚点";
    }

    /**
     * 退到门外找一个能看全整扇门的位置：本机随机选址（密林／坡地）时「九点全通视」常常一个都不成立，
     * 所以候选机位加密，并允许九点里最多两点被枝叶挡住——判据仍是「门洞主体在视野里」，
     * 只是不再要求零遮挡，免得验收因为选址运气而红。
     */
    static String standFar(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 centre = openingCentre();
        Direction side = normal.getClockWise();
        double[] depths = {5.5, 6.5, 7.5, 8.5, 4.5, 9.5, 10.5, 3.5};
        double[] offsets = {0.0, 2.2, -2.2, 3.4, -3.4, 4.6, -4.6, 5.8, -5.8};
        for (double depth : depths) {
            for (double across : offsets) {
                Vec3 desired = origin.add(normal.getStepX() * depth, 0, normal.getStepZ() * depth)
                        .add(side.getStepX() * across, 0, side.getStepZ() * across);
                Vec3 safe = RealmSafeArrival.find(level, BlockPos.containing(desired), player);
                if (safe == null) continue;
                Vec3 eye = safe.add(0, player.getEyeHeight(), 0);
                if (openingVisible(level, eye, centre) < 7) continue;
                Vec3 diff = centre.subtract(eye);
                float yaw = (float) (Mth.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
                float pitch = (float) (-(Mth.atan2(diff.y, Math.sqrt(diff.x * diff.x + diff.z * diff.z))
                        * (180.0 / Math.PI)));
                player.teleportTo(level, safe.x, safe.y, safe.z, yaw, pitch);
                return null;
            }
        }
        return "退后机位找不到能看全门的落脚点";
    }

    /** 从机位能看到门洞里几个采样点（三列三行共九点，按门洞真实尺寸内缩，门改高改矮都不用改这里）。 */
    private static int openingVisible(ServerLevel level, Vec3 eye, Vec3 centre) {
        Direction side = normal.getClockWise();
        double across = RealmSandboxMesh.OPENING_WIDTH * 0.5 - 0.35;
        double up = RealmSandboxMesh.OPENING_HEIGHT * 0.5 - 0.35;
        int seen = 0;
        for (double dx : new double[]{-across, 0.0, across}) for (double dy : new double[]{-up, 0.0, up}) {
            Vec3 target = centre.add(side.getStepX() * dx, dy, side.getStepZ() * dx);
            if (level.clip(new net.minecraft.world.level.ClipContext(eye, target,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()
                    == net.minecraft.world.phys.HitResult.Type.MISS) seen++;
        }
        return seen;
    }

    /** 把玩家放到指定落脚点并让视线对准门中心；净空不够就返回 false，不改任何方块。 */
    private static boolean aim(ServerPlayer player, Vec3 desired) {
        Vec3 safe = RealmSafeArrival.find(player.serverLevel(), BlockPos.containing(desired), player);
        if (safe == null) return false;
        aimAt(player, player.serverLevel(), safe);
        return true;
    }

    /** 站到落脚点上、视线对准门洞中心。 */
    private static void aimAt(ServerPlayer player, ServerLevel level, Vec3 safe) {
        Vec3 centre = openingCentre();
        Vec3 eye = safe.add(0, player.getEyeHeight(), 0);
        double dx = centre.x - eye.x, dy = centre.y - eye.y, dz = centre.z - eye.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) (-(Mth.atan2(dy, flat) * (180.0 / Math.PI)));
        player.teleportTo(level, safe.x, safe.y, safe.z, yaw, pitch);
    }

    /** 门洞九点里至少看到几点才算「门口没被挡」：低于它就是遮挡，不是三套流派长得一样。 */
    static final int OPENING_VISIBLE_MIN = 7;

    /**
     * 门框剪影取样机位：候选里挑门洞通视点数最多的落脚点（九点至少 {@link #OPENING_VISIBLE_MIN} 点才算
     * 环境前提成立），并把通视点数记下来给判据读。遮挡会把三套流派的剪影差摊薄成假红（R12 实测 2%，
     * 正常 17–20%），所以取样前先把机位挪到没被挡的地方。
     */
    static String standGateArt(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 centre = openingCentre();
        Direction side = normal.getClockWise();
        double[] depths = {6.0, 7.0, 5.0, 8.0, 4.5, 9.0, 10.0};
        double[] offsets = {0.0, 1.5, -1.5, 3.0, -3.0};
        Vec3 bestSpot = null;
        int best = -1;
        for (double depth : depths) {
            for (double across : offsets) {
                Vec3 desired = origin.add(normal.getStepX() * depth, 0, normal.getStepZ() * depth)
                        .add(side.getStepX() * across, 0, side.getStepZ() * across);
                Vec3 safe = RealmSafeArrival.find(level, BlockPos.containing(desired), player);
                if (safe == null) continue;
                int seen = openingVisible(level, safe.add(0, player.getEyeHeight(), 0), centre);
                if (seen > best) { best = seen; bestSpot = safe; }
                if (best >= OPENING_VISIBLE_MIN) break;
            }
            if (best >= OPENING_VISIBLE_MIN) break;
        }
        if (bestSpot == null) return "门框剪影取样找不到落脚点";
        aimAt(player, level, bestSpot);
        gateArtVisible = best;
        gateArtSite = "机位 " + fmt(player.position()) + "、门洞九点通视 " + best + "/9";
        return null;
    }

    /** 门框剪影的环境前提对照：在门口正前方铺一道树叶墙，把门框挡在树冠下（R12 的假红就是这个形状）。 */
    static String occludeGate(ServerPlayer player) {
        if (gateOccluded) return null;
        ServerLevel level = player.serverLevel();
        Vec3 centre = openingCentre();
        Direction side = normal.getClockWise();
        for (int across = -2; across <= 2; across++) {
            for (int up = -1; up <= 2; up++) {
                Vec3 at = centre.add(normal.getStepX() * 2.5, up, normal.getStepZ() * 2.5)
                        .add(side.getStepX() * across, 0, side.getStepZ() * across);
                BlockPos pos = BlockPos.containing(at);
                if (!level.getBlockState(pos).isAir()) continue;
                level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState(), 3);
                gateOccluders.add(pos);
            }
        }
        gateOccluded = true;
        occludedVisible = openingVisibleNow(player);
        return null;
    }

    /** 撤掉上面那道树叶墙，把门口还原。 */
    static String clearGateOcclusion(ServerPlayer player) {
        if (!gateOccluded) return null;
        ServerLevel level = player.serverLevel();
        for (BlockPos pos : gateOccluders) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        gateOccluders.clear();
        gateOccluded = false;
        clearedVisible = openingVisibleNow(player);
        return null;
    }

    /** 当前机位上门洞九点的通视点数（遮挡对照前后各读一次）。 */
    static int openingVisibleNow(ServerPlayer player) {
        return openingVisible(player.serverLevel(), player.getEyePosition(), openingCentre());
    }

    /**
     * C3 的两个探针机位：0＝正对（退开 6 格，模型证得出落在门洞轮廓内、照画）；1＝斜视/贴近（贴着门框
     * 侧前方，历史上「门里画面渲染到门框外」漏得最厉害的角度）。
     */
    static String standProbe(ServerPlayer player, int index) {
        Direction side = normal.getClockWise();
        double[][] candidates = index == 0
                ? new double[][]{{6.0, 0.0}, {5.5, 0.0}, {7.0, 0.0}}
                : new double[][]{{1.2, 3.4}, {1.6, 3.0}, {1.0, 2.8}, {2.0, 3.6}};
        for (double[] candidate : candidates) {
            Vec3 desired = origin.add(normal.getStepX() * candidate[0], 0, normal.getStepZ() * candidate[0])
                    .add(side.getStepX() * candidate[1], 0, side.getStepZ() * candidate[1]);
            if (!aim(player, desired)) continue;
            AutoShotSupport.check(PREFIX, "sandbox_probe_viewpoint_" + index, true,
                    "门洞不漏探针机位 " + (index + 1) + "：" + fmt(player.position()) + "（门前 " + candidate[0]
                            + " 格、侧移 " + candidate[1] + " 格），看向门中心 " + fmt(openingCentre()));
            return null;
        }
        return "门洞不漏探针机位 " + index + " 找不到安全落脚点";
    }

    static String viewpointsReady(ServerPlayer player) {
        double gap = viewpointA == null || viewpointB == null ? -1 : viewpointA.distanceTo(viewpointB);
        require("sandbox_viewpoint_gap", gap >= MIN_VIEWPOINT_GAP,
                "两个机位真的换了位置：视线点相距 " + String.format("%.2f", gap) + " 格（下限 " + MIN_VIEWPOINT_GAP + "）");
        return null;
    }

    /** 开始统计「查看沙盘期间目标世界新增区块数」；只认界域那一侧，同时关掉那边的随机刻让沙盘内容在对照期间稳定。 */
    static String armChunks(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载，无法统计区块";
        realm.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, player.server);
        loadedBefore = realm.getChunkSource().getLoadedChunksCount();
        viewStart = player.server.getTickCount();
        return null;
    }

    static String checkChunks(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载，无法统计区块";
        loadedAfter = realm.getChunkSource().getLoadedChunksCount();
        long ticks = player.server.getTickCount() - viewStart;
        require("sandbox_no_new_chunks", loadedAfter <= loadedBefore,
                "查看沙盘期间目标世界没有新增区块（已加载 " + loadedBefore + " → " + loadedAfter + "，观测 " + ticks + " 刻）");
        return null;
    }

    /** 从门这一侧挖掉界域入口旁一块已勘测的地表：按真实玩家身份触发方块破坏事件，再挖掉它。 */
    static String churn(ServerPlayer player) {
        ServerLevel level = player.server.getLevel(to);
        if (level == null) return "门后的界域没有加载，无法验证新鲜度";
        BlockPos base = BlockPos.containing(destination);
        BlockPos pos = RealmRuntime.get(player.server).surveyedNear(to, base.getX() + 4, base.getZ(), 12);
        if (pos == null) return "门后那片还没有已勘测的格，无法验证新鲜度";
        churnBefore = RealmRuntime.get(player.server).surveyCell(to, pos.getX(), pos.getZ());
        BlockState state = level.getBlockState(pos);
        if (net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, pos, state, player)).isCanceled())
            return "沙盘新鲜度夹具：破坏事件被保护规则拒绝";
        if (!level.destroyBlock(pos, false)) return "沙盘新鲜度夹具：目标格没有挖掉 " + pos;
        churnAt = pos;
        return null;
    }

    /**
     * 在门后落点旁种一片树冠：本轮「树叶单独成层」的判据需要窗里真的有树叶。
     *
     * <p>这不是装饰：只断言「画出的树冠格数 == 窗里树叶格数」在树叶为 0 时是空转的，
     * 所以夹具种一棵 9×9 的树，断言才可以要求 leafy &gt; 0。</p>
     */
    static String plantCanopy(ServerPlayer player) {
        if (canopyPlanted) return null;
        ServerLevel level = player.server.getLevel(to);
        if (level == null) return "门后的界域没有加载，种不了树（树冠层判据需要一片树叶）";
        BlockPos ground = groundAt(level, BlockPos.containing(destination));
        if (ground == null) return "落点那一列找不到陆地，种不了树（树冠层判据需要一片树叶）";
        BlockState leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        level.setBlockAndUpdate(ground.offset(6, 0, 6), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(ground.offset(6, 1, 6), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        var runtime = RealmRuntime.get(player.server);
        // 落点周围留出 7×7 空地：光点的高度判据量的是「脚下地面」，树冠压上去会把既有断言顶红。
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            int radius = Math.max(Math.abs(dx), Math.abs(dz));
            if (radius < 4 || radius > 6) continue;
            level.setBlockAndUpdate(ground.offset(dx, 3, dz), leaves);
            if (radius <= 5) level.setBlockAndUpdate(ground.offset(dx, 4, dz), leaves);
            runtime.remeasure(to, ground.offset(dx, 3, dz));
        }
        canopyPlanted = true;
        com.arsenalgraft.ArsenalGraft.LOGGER.info("[realmSandboxShot] 树冠夹具：落点 {} 上方铺 9×9 树冠，世界 {}",
                ground, level.dimension().location());
        return null;
    }

    /**
     * 找一块能站的陆地：自己自上而下扫，不用高度图。
     *
     * <p>踩过的坑：{@code getHeightmapPos} 返回的是地表上方那一格（空气），拿它当方块位置会被空气判定全部跳过；
     * 而服务端区块的高度图又常常没填过，返回的是世界底部——两头都会把树种种到地底下去。</p>
     */
    private static BlockPos groundAt(ServerLevel level, BlockPos column) {
        for (int y = level.getMaxBuildHeight() - 1; y > level.getMinBuildHeight(); y--) {
            BlockPos candidate = new BlockPos(column.getX(), y, column.getZ());
            BlockState state = level.getBlockState(candidate);
            if (state.isAir() || !state.getFluidState().isEmpty() || !state.canOcclude()) continue;
            return candidate;
        }
        return null;
    }

    /** 客户端缓存里对应格现在的值（新鲜度断言的判据就是它）。 */
    static int churnCellOnClient() {
        if (churnAt == null) return churnBefore;
        var snapshot = SandboxClientCache.get(to.location());
        return snapshot == null ? churnBefore : snapshot.grid().cellAt(churnAt.getX(), churnAt.getZ());
    }

    static int churnBeforeValue() { return churnBefore; }

    /**
     * 在门后这片界域里放齐三类光点：其他玩家（无头环境只有一台客户端，用一个真实进入该世界的假玩家替身）、
     * 重要结构（按主线同一种记录登记一个核心）、自己（门外看沙盘时是自己在这一侧的落点＝界门脚下）。
     */
    static String placeMarkers(ServerPlayer player) {
        if (markersPlaced) return null;
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "门后的界域没有加载，光点放不进去";
        BlockPos anchor = BlockPos.containing(destination);
        if (visitor == null) {
            BlockPos playerFloor = markerSpot(player, realm, anchor.offset(13, 0, 5));
            if (playerFloor == null) return "界域里找不到第二个人站得下的采样格";
            visitor = new FakePlayer(realm, new GameProfile(UUID.nameUUIDFromBytes(
                    "arsenalgraft-sandbox-visitor".getBytes(StandardCharsets.UTF_8)), "SandboxVisitor"));
            visitor.moveTo(playerFloor.getX() + 0.5, playerFloor.getY() + 1, playerFloor.getZ() + 0.5, 0, 0);
            realm.addNewPlayer(visitor);
        }
        if (coreSeed == null) {
            CoreRecord existing = ConquestSavedData.get(player.server).core(player.getUUID(), to.location());
            if (existing != null) coreSeed = existing.seed();
            else {
                coreSeed = farthestCoreSpot(player, realm, anchor);
                if (coreSeed == null) return "界域里找不到放核心的采样格";
                ConquestSavedData.get(player.server).addCore(new CoreRecord(player.getUUID(), to.location(), coreSeed,
                        new CoreLayout(coreSeed, RiftRitualRoute.MECHANICAL, 1, false, 0)));
            }
        }
        selfX = anchor.getX() + 0.5; selfY = anchor.getY(); selfZ = anchor.getZ() + 0.5;
        otherX = visitor.getX(); otherY = visitor.getY(); otherZ = visitor.getZ();
        structureX = coreSeed.getX() + 0.5; structureY = coreSeed.getY(); structureZ = coreSeed.getZ() + 0.5;
        markersPlaced = true;
        require("sandbox_markers_placed", true, "门后界域里就位三类光点：自己 " + fmt(new Vec3(selfX, selfY, selfZ))
                + "、其他玩家 " + fmt(new Vec3(otherX, otherY, otherZ)) + "、重要结构 "
                + fmt(new Vec3(structureX, structureY, structureZ)));
        return null;
    }

    /**
     * 核心光点的落脚点：在几个方向的候选里挑**离观察者落点够远**的一个。
     *
     * <p>服务端有一条既有规则——离「自己」2 格以内的结构不重复画；选址撞到落点脚下时，重要结构那枚光点
     * 会被这条规则吃掉，画面上只剩两枚（实机两跑红在这条上）。所以这里优先挑离落点 2.5 格以上的候选；
     * 但**挑不到就退而求其次用最远的那个**——落脚点全靠自然地形，硬门槛会在没有合适地块时把整个场景打崩，
     * 而「结构离得太近」本身有豁免通道（验收侧会如实写明理由），不该升级成夹具失败。</p>
     */
    private static BlockPos farthestCoreSpot(ServerPlayer player, ServerLevel level, BlockPos anchor) {
        BlockPos best = null;
        for (int[] offset : new int[][]{{-11, 11}, {-16, 16}, {14, -13}, {-20, 8}, {8, 20}, {18, 14}}) {
            BlockPos spot = markerSpot(player, level, anchor.offset(offset[0], 0, offset[1]));
            if (spot == null) continue;
            if (best == null || spot.distSqr(anchor) > best.distSqr(anchor)) best = spot;
            if (best.distSqr(anchor) >= 100) break;
        }
        return best;
    }

    /**
     * 找一个「沙盘记的高度就是脚下地面高度」的落脚点：沙盘 4 格 1 采样，站在采样列上光点的高度才与真实一致。
     * 先按最近、最严的匹配找（先要求完全一致，再放宽 1 格），宁可让光点落在离门近一点的采样列上。
     */
    private static BlockPos markerSpot(ServerPlayer player, ServerLevel level, BlockPos centre) {
        for (int ring = 0; ring <= 12; ring++) {
            int tolerance = ring <= 6 ? 0 : 1;
            for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
                BlockPos column = centre.offset(x, 0, z);
                if (!level.hasChunkAt(column)) continue;
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()) - 1;
                if (ground <= level.getMinBuildHeight() + 1) continue;
                BlockPos floor = new BlockPos(column.getX(), ground, column.getZ());
                if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
                if (!level.getBlockState(floor.above()).getFluidState().isEmpty()) continue;
                int cell = RealmRuntime.get(player.server).surveyCell(to, floor.getX(), floor.getZ());
                if (!com.arsenalgraft.realm.RealmSurvey.sampled(cell)) continue;
                if (Math.abs(com.arsenalgraft.realm.RealmSurvey.height(cell) - ground) > tolerance) continue;
                return floor;
            }
        }
        return null;
    }

    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + "：" + detail);
    }

    /**
     * 夹具用**真格数据**声明「业主已经远行数百格」：在门口落点四周各铺一串已勘测格，并在落点旁边挖一小块水面。
     *
     * <p>为什么要这么做：取景（{@code RealmSurvey.exploredWindow}）／合并（{@code merge}）／下发读的都是这一份格数据，
     * 所以「声明一片远处的已勘测格」与「真的跑过去几百格」对被测代码是同一件事，却不必让客户端真的加载几百格区块
     * （那既慢又受地形生成影响）。{@link #DECLARED_FAR} 取得比旧「门口 24×24」窗口（96 格跨度）大一倍以上，
     * 取景一旦退回旧窗口这条判据就会红。</p>
     */
    static String declareFarSurvey(ServerPlayer player) {
        ServerLevel realm = player.server.getLevel(to);
        if (realm == null) return "界域没有加载";
        ResourceLocation dimension = to.location();
        RealmRuntime runtime = RealmRuntime.get(player.server);
        int[] bounds = runtime.surveySignature(dimension);
        if (bounds == null) return "这个界域还没有快照网格";
        int y = Mth.clamp(Mth.floor(destination.y), -60, 440);
        int far = DECLARED_FAR;
        // 把声明中心收进快照网格内部（四周各留 far 的余量）：网格是「spawn ± 512」，
        // 落点若偏在一侧，直接按落点铺会有一半落在网格外、已勘测跨度只长一半。
        int minX = bounds[2], minZ = bounds[3];
        int maxX = minX + (bounds[1] - 1) * bounds[0], maxZ = minZ + (bounds[1] - 1) * bounds[0];
        int centreX = Mth.clamp(Mth.floor(destination.x), minX + far, maxX - far);
        int centreZ = Mth.clamp(Mth.floor(destination.z), minZ + far, maxZ - far);
        int placed = 0;
        for (int offset = -far; offset <= far; offset += 8) {
            placed += declare(runtime, dimension, centreX + offset, centreZ, y);
            placed += declare(runtime, dimension, centreX, centreZ + offset, y);
        }
        if (placed == 0) return "声明的远行格全落在快照网格之外（网格太小）";
        // 门口旁边挖一小块水（3×3 格）：合并成模型格之后这一块仍是「整块水」，水面那一层才留得住。
        // 位置要挑在**采样器够不到、又还在岛内**的地方：采样器只采已加载区块，落在玩家附近会被真列覆盖掉
        // （实测过一次水面读数变 0），所以沿一个轴放到 4/5 个声明半径处（≈141 格 > 渲染距离 96 格 ⇒ 未加载），
        // 同时还在模型板面 80% 以内（不会被岛缘掩膜吃掉）。
        int dirX = Integer.compare(centreX, Mth.floor(destination.x));
        int dirZ = Integer.compare(centreZ, Mth.floor(destination.z));
        int pondX = centreX, pondZ = centreZ;
        if (dirX != 0) pondX += dirX * (far * 4 / 5);
        else pondZ += (dirZ != 0 ? dirZ : 1) * (far * 4 / 5);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                runtime.declareSurveyed(dimension, pondX + dx, pondZ + dz, y - 1, 0, 0, 15, RealmSurvey.WATER);
        declaredFar = far;
        declaredCells = placed;
        declaredGridStep = bounds[0];
        declaredExploredSpan = runtime.surveyExploredSpan(dimension);
        return null;
    }

    private static int declare(RealmRuntime runtime, ResourceLocation dimension, int x, int z, int y) {
        return runtime.declareSurveyed(dimension, x, z, y, 0, 0, 15, 0) ? 1 : 0;
    }

    private static String fmt(Vec3 point) {
        return "(" + String.format("%.1f", point.x) + ", " + String.format("%.1f", point.y)
                + ", " + String.format("%.1f", point.z) + ")";
    }
}
