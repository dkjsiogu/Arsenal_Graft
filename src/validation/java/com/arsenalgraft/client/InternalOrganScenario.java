package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 生理内腔批次（血泵心室／刻痕免疫膜／返途罗盘心／地脉根网）＋「同化进基线」的实机夹具与断言。
 *
 * <p>读数一律走真实链路：安装与同化都从客户端发 {@code ModificationActionPacket}，材料／芯片走
 * {@code MaterialPayment} 真实扣费（隔离存档里先把费用记到玩家裂隙账户上）。器官是否真的在生效
 * 用「同一夹具 ±器官」的差分读数判定，而不是读代码或读常量。</p>
 */
final class InternalOrganScenario {

    static final String PREFIX = "internalOrganShot";
    static final String WORLD = "internal-organs";

    static final String BLOOD_PUMP = "blood_pump_heart";
    static final String IMMUNE_PLATE = "immune_memory_plate";
    static final String RETURN_COMPASS = "return_compass_heart";
    static final String ROOT_WEAVE = "root_weave";
    static final String FEAR_ECHO = "fear_echo";

    private static final BlockPos PLATFORM_A = new BlockPos(8, 100, 8);
    private static final BlockPos PLATFORM_B = new BlockPos(32, 100, 8);
    /** 差分窗口长度(client tick):比「每 tick 泄压速率」而不是比绝对值——绝对值会被 ±1 tick 抖动翻转。 */
    private static final int WINDOW_TICKS = 10;
    /** 注入量要盖过 governor 的每 tick 泄压(契约 governor 2/tick)并撑满整个窗口。 */
    private static final double PRESSURE_INJECTION = 60.0D;
    /** 根网的减压是「每次扫描 0.5」、10 刻扫一次 ＝ 0.05/刻,比免疫膜小一个量级 ⇒ 窗口拉长到 100 刻。 */
    private static final int ANCHOR_WINDOW_TICKS = 100;
    private static final double ANCHOR_INJECTION = 300.0D;

    private static Map<ResourceLocation, Long> fixtureBalance;
    private static Map<ResourceLocation, Long> afterInstallBalance;
    private static Map<ResourceLocation, Long> afterAssimilateBalance;
    private static UUID assimilatedSlotId;
    private static double bloodHealthBefore;
    private static double bloodReservePeak;
    private static double dangerNear;
    private static double dangerFar;
    private static Window immuneActive;
    private static Window immuneInactive;
    private static double anchorNourishing;
    private static double anchorStone;
    private static Window rejectionAnchored;
    private static Window rejectionStone;
    private static double stanceStone;
    private static double stanceRooted;

    private InternalOrganScenario() {}

    // ==================== 夹具 ====================

    static String fixture(ServerPlayer player) {
        var level = player.serverLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.server.setDifficulty(Difficulty.PEACEFUL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_FALL_DAMAGE).set(false, player.server);
        level.setDayTime(6000);
        level.setWeatherParameters(0, 0, false, false);

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.clearAllModifications(player);
        PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
        player.getInventory().clearContent();
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20);
        player.setHealth(player.getMaxHealth());

        platform(level, PLATFORM_A);
        platform(level, PLATFORM_B);
        player.teleportTo(level, PLATFORM_A.getX() + 0.5, PLATFORM_A.getY() + 1, PLATFORM_A.getZ() + 0.5, 0, 0);
        setGround(player, false);

        Map<ResourceLocation, Long> required = new LinkedHashMap<>();
        for (String name : List.of(BLOOD_PUMP, IMMUNE_PLATE, RETURN_COMPASS, ROOT_WEAVE, FEAR_ECHO)) {
            credit(player, installCost(template(name)));
            installCost(template(name)).forEach((item, amount) -> required.merge(item, amount, Long::sum));
        }
        credit(player, assimilationCost(template(BLOOD_PUMP)));
        assimilationCost(template(BLOOD_PUMP)).forEach((item, amount) -> required.merge(item, amount, Long::sum));
        fixtureBalance = balances(player);

        require("fixture_platform", level.getBlockState(PLATFORM_A).is(Blocks.STONE)
                        && level.getBlockState(PLATFORM_B).is(Blocks.STONE),
                "两处石台就位：A=" + PLATFORM_A + " B=" + PLATFORM_B);
        require("fixture_clean_body", data.getAllModifications().isEmpty() && data.slotUsage(SlotType.INTERNAL) == 0,
                "清空身体改造后 INTERNAL 占用 0");
        require("fixture_credited",
                required.entrySet().stream().allMatch(entry -> account(player).count(entry.getKey()) >= entry.getValue()),
                "账户已备齐五件安装费与一件同化费（既有裂隙账户／芯片，不新增货币）");
        return null;
    }

    /** 真实安装后：制造费按模板 requirements＋芯片实扣，装配占用 INTERNAL 槽位。 */
    static String bloodInstalled(ServerPlayer player) {
        InstalledModification mod = installed(player, BLOOD_PUMP);
        require("manufacture_installed", mod != null && mod.isActive() && !mod.isAssimilated(),
                "血泵心室经 C2S 安装链路装上并启用");
        Map<ResourceLocation, Long> now = balances(player);
        require("manufacture_cost_paid", paidExactly(fixtureBalance, now, installCost(template(BLOOD_PUMP))),
                "制造费按模板 requirements＋芯片实扣：" + spent(fixtureBalance, now));
        afterInstallBalance = now;
        require("assembly_slot_usage", slotUsage(player) == 1 && capacity(player) >= 10,
                "装配占用 INTERNAL 槽位 " + slotUsage(player) + "／容量 " + capacity(player));
        return null;
    }

    /** 真实同化后：代价实扣、槽位释放、实例仍在且规则仍生效、不可逆、NBT 往返仍是同化态。 */
    static String assimilated(ServerPlayer player) {
        PlayerModificationData data = data(player);
        InstalledModification mod = installed(player, BLOOD_PUMP);
        if (mod == null) {
            return "同化后找不到血泵心室实例";
        }
        assimilatedSlotId = mod.getSlotId();

        Map<ResourceLocation, Long> now = balances(player);
        require("assimilate_cost_paid",
                paidExactly(afterInstallBalance, now, assimilationCost(template(BLOOD_PUMP))),
                "同化代价按既有经济实扣（模板材料＋同品级芯片×2）：" + spent(afterInstallBalance, now));
        afterAssimilateBalance = now;

        require("assimilate_slot_released",
                mod.isAssimilated() && mod.isActive() && slotUsage(player) == 0
                        && data.getAllModifications().size() == 1,
                "同化后 INTERNAL 占用 1→0，实例仍在身上且仍启用（规则未随槽位一起消失）");
        require("assimilate_irreversible",
                !data.canUninstallModification(mod.getSlotId())
                        && !ModificationRegistry.removeModification(player, mod.getId()),
                "卸载与退回工坊两条路径都被拒（不可逆）");

        var provider = player.registryAccess();
        PlayerModificationData reloaded = new PlayerModificationData();
        reloaded.deserializeNBT(provider, data.serializeNBT(provider));
        InstalledModification restored = reloaded.getModification(mod.getSlotId());
        require("assimilate_persists_nbt",
                restored != null && restored.isAssimilated() && reloaded.slotUsage(SlotType.INTERNAL) == 0,
                "NBT 往返后同化态与「不占槽位」都保住（存档重开不会退回普通安装）");
        return null;
    }

    /** 同化之后血泵的规则仍要生效：受击仍然转储备。 */
    static String bloodInject(ServerPlayer player) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        player.setHealth(player.getMaxHealth() - 10.0F);
        bloodHealthBefore = player.getHealth();
        bloodReservePeak = 0.0D;
        network.clear(BodySignal.INCOMING_ATTACK);
        for (int i = 0; i < 3; i++) {
            network.pulse(BodySignal.INCOMING_ATTACK, 1.0D, "fixture", null);
        }
        return null;
    }

    static String bloodReserveRead(ServerPlayer player, double peak) {
        double reserve = signal(player, BodySignal.BLOOD_RESERVE);
        bloodReservePeak = Math.max(peak, reserve);
        require("assimilate_rule_permanent", bloodReservePeak > 0.5D,
                "已同化的血泵心室仍把受击转成血储备：逐 tick 峰值 blood_reserve=" + round(bloodReservePeak)
                        + "（当前 " + round(reserve) + "）");
        return null;
    }

    static String bloodHealRead(ServerPlayer player, double peak) {
        double reserve = signal(player, BodySignal.BLOOD_RESERVE);
        double healed = player.getHealth() - bloodHealthBefore;
        require("blood_reserve_passive", healed > 0.5D && reserve < Math.max(peak, 0.5D),
                "血储备自动回血：生命 +" + round(healed) + "，储备峰值 " + round(peak)
                        + "→现在 " + round(reserve) + "（自然回血已关，增量只能来自器官）");
        return null;
    }

    /** 槽位真的能再用：把新器官装进刚释放的 INTERNAL 槽位。 */
    static String freedSlotReusable(ServerPlayer player) {
        require("assimilate_slot_reusable",
                installed(player, ROOT_WEAVE) != null && slotUsage(player) == 1,
                "释放出来的槽位可以装下新器官：INTERNAL 占用 0→" + slotUsage(player));
        return null;
    }

    static String assemblyChecks(ServerPlayer player) {
        int instances = data(player).getAllModifications().size();
        int assimilated = 0;
        for (InstalledModification mod : data(player).getAllModifications()) {
            if (mod.isAssimilated()) {
                assimilated++;
            }
        }
        require("assembly_five_organs", instances == 5 && assimilated == 1,
                "五件内腔器官在身上（4 件占槽 + 1 件已同化），实例总数 " + instances);
        require("assembly_slot_usage", slotUsage(player) == 4 && capacity(player) == 10,
                "装配占用 INTERNAL " + slotUsage(player) + "／容量 " + capacity(player) + "（同化件不再计入）");
        return null;
    }

    // ==================== 被动生效读数 ====================

    static String dangerLow(ServerPlayer player) {
        player.setHealth(Math.max(1.0F, player.getMaxHealth() * 0.15F));
        return null;
    }

    static String dangerNearRead(ServerPlayer player) {
        dangerNear = signal(player, BodySignal.DANGER_MEMORY);
        require("danger_memory_passive_near", dangerNear >= 0.99D,
                "濒死当场写下危险记忆：danger_memory=" + round(dangerNear));
        return null;
    }

    static String dangerFarPrep(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        var level = player.serverLevel();
        player.teleportTo(level, PLATFORM_B.getX() + 0.5, PLATFORM_B.getY() + 1, PLATFORM_B.getZ() + 0.5, 0, 0);
        setGround(player, false);
        return null;
    }

    static String dangerFarRead(ServerPlayer player) {
        dangerFar = signal(player, BodySignal.DANGER_MEMORY);
        require("danger_memory_passive_far",
                dangerFar < 0.5D && dangerFar > 0.0D && dangerFar < dangerNear,
                "离开危险记忆 24 格后强度回落：danger_memory=" + round(dangerNear) + "→" + round(dangerFar));
        return null;
    }

    /** 刻痕免疫膜：同一份奥术压力、同一窗口长度，比「每 tick 泄压速率」。 */
    static String immuneWindowActive(ServerPlayer player) {
        if (installed(player, IMMUNE_PLATE) == null) {
            return "找不到刻痕免疫膜";
        }
        setActive(player, IMMUNE_PLATE, true);
        immuneActive = injectAndStamp(player, BodySignal.ARCANE_PRESSURE, PRESSURE_INJECTION);
        return null;
    }

    static String immuneWindowActiveRead(ServerPlayer player) {
        immuneActive = drainRate(player, BodySignal.ARCANE_PRESSURE, immuneActive);
        return null;
    }

    static String immuneWindowInactive(ServerPlayer player) {
        if (installed(player, IMMUNE_PLATE) == null) {
            return "找不到刻痕免疫膜";
        }
        setActive(player, IMMUNE_PLATE, false);
        immuneInactive = injectAndStamp(player, BodySignal.ARCANE_PRESSURE, PRESSURE_INJECTION);
        return null;
    }

    static String immuneWindowInactiveRead(ServerPlayer player) {
        immuneInactive = drainRate(player, BodySignal.ARCANE_PRESSURE, immuneInactive);
        setActive(player, IMMUNE_PLATE, true);
        require("immune_memory_passive",
                immuneActive.rate() > immuneInactive.rate() + 0.2D,
                "同一份奥术压力、同样 " + WINDOW_TICKS + " 刻：器官启用泄压 " + round(immuneActive.rate())
                        + "/刻，停用泄压 " + round(immuneInactive.rate())
                        + "/刻（差值只能来自刻痕免疫膜的治理）");
        return null;
    }

    /** 地脉根网：同一份排异压力，滋养地面 vs 石面两个窗口的剩余量差分。 */
    static String anchorNourish(ServerPlayer player) {
        // 锚定窗口里先把免疫膜停用：它每 tick 治最高压力，会把排异提前抹平、盖掉根网那 0.5/tick 的差。
        setActive(player, IMMUNE_PLATE, false);
        setGround(player, true);
        return null;
    }

    static String anchorNourishRead(ServerPlayer player) {
        anchorNourishing = signal(player, BodySignal.ENVIRONMENT_ANCHOR);
        require("environment_anchor_passive", anchorNourishing >= 0.85D,
                "站在滋养地面上锚定值拉满：environment_anchor=" + round(anchorNourishing)
                        + "（3×3×3 扫描，绝大多数格是草／苔毯）");
        rejectionAnchored = injectAndStamp(player, BodySignal.REJECTION, ANCHOR_INJECTION);
        return null;
    }

    static String anchorReliefRead(ServerPlayer player) {
        rejectionAnchored = drainRate(player, BodySignal.REJECTION, rejectionAnchored);
        return null;
    }

    static String anchorStone(ServerPlayer player) {
        setGround(player, false);
        return null;
    }

    static String anchorStoneRead(ServerPlayer player) {
        anchorStone = signal(player, BodySignal.ENVIRONMENT_ANCHOR);
        require("environment_anchor_stone_zero", anchorStone <= 0.01D,
                "换成石面后锚定值归零：environment_anchor=" + round(anchorNourishing)
                        + "→" + round(anchorStone));
        rejectionStone = injectAndStamp(player, BodySignal.REJECTION, ANCHOR_INJECTION);
        return null;
    }

    static String anchorReliefStoneRead(ServerPlayer player) {
        rejectionStone = drainRate(player, BodySignal.REJECTION, rejectionStone);
        setActive(player, IMMUNE_PLATE, true);
        require("environment_anchor_relief_link",
                rejectionAnchored.rate() > rejectionStone.rate() + 0.02D,
                "同一份排异压力、同样 " + ANCHOR_WINDOW_TICKS + " 刻：锚定地面泄压 " + round(rejectionAnchored.rate())
                        + "/刻，石面泄压 " + round(rejectionStone.rate())
                        + "/刻（差值只能来自地脉根网的锚定减压）");
        return null;
    }

    /** A6-② 红线：environment_anchor 的第二条消费者（恐惧回声）必须真的读它。 */
    static String fearEchoStone(ServerPlayer player) {
        setGround(player, false);
        player.setHealth(Math.max(1.0F, player.getMaxHealth() * 0.15F));
        return null;
    }

    static String fearEchoStoneRead(ServerPlayer player) {
        stanceStone = signal(player, BodySignal.COMBAT_STANCE);
        require("anchor_consumer_fear_echo",
                stanceStone > 0.0D && stanceStone < 0.095D,
                "危险 + 石面（未锚定）：恐惧回声照旧把战斗姿态压低到 " + round(stanceStone));
        return null;
    }

    static String fearEchoRooted(ServerPlayer player) {
        setGround(player, true);
        return null;
    }

    static String fearEchoRootedRead(ServerPlayer player) {
        stanceRooted = signal(player, BodySignal.COMBAT_STANCE);
        require("anchor_consumer_fear_echo_rooted",
                stanceRooted > stanceStone + 0.005D,
                "危险 + 滋养地面（已锚定）：地脉根网的第二条消费者生效，姿态不再被压："
                        + round(stanceStone) + "→" + round(stanceRooted));
        return null;
    }

    // ==================== 工具 ====================

    static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) {
            // 不中断：红跑要一次看全所有被改坏的判据，而不是停在第一条。
            ArsenalGraft.LOGGER.warn("[{}] 判据未过（继续跑完）：{} — {}", PREFIX, name, detail);
        }
    }

    /** 按信号自身的生命周期注入压力：STATE 用 setState，DECAYING_STATE 用 setDecayingState。 */
    static void inject(ServerPlayer player, BodySignal signal, double strength) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(signal, strength, "fixture", null);
        } else {
            network.setState(signal, strength, "fixture", null);
        }
    }

    /** 一段差分窗口:起点压力/起点服务端刻,结算后带每 tick 泄压速率。 */
    private static final class Window {
        private double startPressure;
        private long startTick;
        private double rate;

        double rate() {
            return rate;
        }
    }

    private static Window injectAndStamp(ServerPlayer player, BodySignal signal, double amount) {
        Window window = new Window();
        inject(player, signal, amount);
        window.startPressure = signal(player, signal);
        window.startTick = player.serverLevel().getGameTime();
        return window;
    }

    private static Window drainRate(ServerPlayer player, BodySignal signal, Window window) {
        long ticks = Math.max(1L, player.serverLevel().getGameTime() - window.startTick);
        window.rate = (window.startPressure - signal(player, signal)) / ticks;
        return window;
    }

    static void setActive(ServerPlayer player, String name, boolean active) {
        InstalledModification mod = installed(player, name);
        if (mod == null) {
            return;
        }
        if (active) {
            mod.setActive(true);
            mod.onInstall(player);
        } else {
            mod.setActive(false);
            mod.onDeactivate(player);
        }
    }

    static ModificationTemplate template(String name) {
        ModificationTemplate template = ModificationRegistry.getTemplate(id(name));
        if (template == null) {
            throw new IllegalStateException("模板不可用：" + name);
        }
        return template;
    }

    static InstalledModification installed(ServerPlayer player, String name) {
        for (InstalledModification mod : data(player).getAllModifications()) {
            if (mod.getTemplateId().equals(id(name))) {
                return mod;
            }
        }
        return null;
    }

    static PlayerModificationData data(ServerPlayer player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
    }

    static int slotUsage(ServerPlayer player) {
        return data(player).slotUsage(SlotType.INTERNAL);
    }

    static int capacity(ServerPlayer player) {
        return data(player).effectiveSlotCapacity(SlotType.INTERNAL);
    }

    static double signal(ServerPlayer player, BodySignal signal) {
        return PlayerBodySignalRuntime.network(player).read(signal)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
    }

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
    }

    static String round(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }

    private static void platform(net.minecraft.server.level.ServerLevel level, BlockPos center) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(center.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** 玩家脚下 3×3×3 的滋养面／石面；玩家自己占的两格留空，免得窒息。 */
    private static void setGround(ServerPlayer player, boolean nourishing) {
        var level = player.serverLevel();
        BlockPos base = player.blockPosition();
        Block bottom = nourishing ? Blocks.GRASS_BLOCK : Blocks.STONE;
        Block side = nourishing ? Blocks.GRASS_BLOCK : Blocks.STONE;
        Block above = nourishing ? Blocks.MOSS_CARPET : Blocks.STONE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(base.offset(dx, -1, dz), bottom.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                level.setBlock(base.offset(dx, 0, dz), side.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(base.offset(dx, 1, dz), above.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void credit(ServerPlayer player, Map<ResourceLocation, Long> cost) {
        var account = account(player);
        cost.forEach(account::credit);
    }

    private static com.arsenalgraft.rift.conquest.ResourceAccount account(ServerPlayer player) {
        return ConquestSavedData.get(player.server).account(player.getUUID());
    }

    private static Map<ResourceLocation, Long> balances(ServerPlayer player) {
        Map<ResourceLocation, Long> out = new LinkedHashMap<>();
        account(player).balances().forEach((item, balance) -> out.put(item, balance.whole()));
        return out;
    }

    private static Map<ResourceLocation, Long> installCost(ModificationTemplate template) {
        Map<ResourceLocation, Long> cost = new LinkedHashMap<>();
        template.getRequirements().forEach(requirement ->
                cost.merge(requirement.itemId(), requirement.count(), Long::sum));
        cost.merge(chipItem(template), (long) template.getChipCost(), Long::sum);
        return cost;
    }

    private static Map<ResourceLocation, Long> assimilationCost(ModificationTemplate template) {
        Map<ResourceLocation, Long> cost = new LinkedHashMap<>();
        template.getRequirements().forEach(requirement ->
                cost.merge(requirement.itemId(), requirement.count(), Long::sum));
        cost.merge(BuiltInRegistries.ITEM.getKey(PlayerModificationData.assimilationTier(template).item()),
                (long) PlayerModificationData.assimilationChipCost(template), Long::sum);
        return cost;
    }

    private static ResourceLocation chipItem(ModificationTemplate template) {
        return BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, 1).item());
    }

    private static boolean paidExactly(Map<ResourceLocation, Long> before, Map<ResourceLocation, Long> after,
                                       Map<ResourceLocation, Long> expected) {
        Set<ResourceLocation> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        keys.addAll(expected.keySet());
        for (ResourceLocation key : keys) {
            long spent = before.getOrDefault(key, 0L) - after.getOrDefault(key, 0L);
            if (spent != expected.getOrDefault(key, 0L)) {
                return false;
            }
        }
        return true;
    }

    private static String spent(Map<ResourceLocation, Long> before, Map<ResourceLocation, Long> after) {
        StringBuilder text = new StringBuilder();
        Set<ResourceLocation> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (ResourceLocation key : keys) {
            long spent = before.getOrDefault(key, 0L) - after.getOrDefault(key, 0L);
            if (spent == 0L) {
                continue;
            }
            if (text.length() > 0) {
                text.append("，");
            }
            text.append(key.getPath()).append('×').append(spent);
        }
        return text.length() == 0 ? "无扣费" : text.toString();
    }
}
