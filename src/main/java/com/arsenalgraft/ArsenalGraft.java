package com.arsenalgraft;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.body.organ.BodyOrgans;
import com.arsenalgraft.body.event.BodyEventOrgans;
import com.arsenalgraft.data.BodyTuningLoader;
import com.arsenalgraft.data.ModificationDataLoader;
import com.arsenalgraft.data.VoidAspectColorLoader;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.integration.AxiomCoreIntegration;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ArsenalNetwork;
import com.arsenalgraft.skill.SkillRegistry;

/**
 * Arsenal Graft — 改造
 *
 * 混沌流动的改造种籽。植入肉身、机械或魔力之中，化为万般形态。
 * 视之不见，变化不断。
 *
 * @author dkjsiogu
 * @version see mod metadata
 */
@Mod(ArsenalGraft.MODID)
public class ArsenalGraft {

    /** 模组ID */
    public static final String MODID = "arsenalgraft";

    /** 版本号 */
    public static String VERSION = "unknown";

    /** 日志记录器 */
    public static final Logger LOGGER = LogUtils.getLogger();

    // ==================== 注册器 ====================

    /** 物品注册器 */
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    /** 创造模式标签页注册器 */
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** 菜单注册器 */
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MODID);

    // ==================== 物品注册 ====================

    /**
     * 改造 - 混沌流动的改造种籽，用于安装身体改造
     */
    public static final DeferredHolder<Item, Item> GRAFT = ITEMS.register("graft",
            () -> new Item(new Item.Properties().stacksTo(16)));

    /**
     * 共鸣移植芯片——安装 late 阶段改造的门票。
     *
     * <p>配方吃镇守仪式产出的 echo_shard,所以"打完仪式"这件事第一次真正改变了
     * 玩家能装什么,而不只是给更多同样的芯片。品级语义见 {@link com.arsenalgraft.api.GraftTier}。</p>
     */
    public static final DeferredHolder<Item, Item> GRAFT_RESONANT = ITEMS.register("graft_resonant",
            () -> new Item(new Item.Properties().stacksTo(16)));

    /** 公理移植芯片——安装 endgame 阶段改造的门票。 */
    public static final DeferredHolder<Item, Item> GRAFT_AXIOM = ITEMS.register("graft_axiom",
            () -> new Item(new Item.Properties().stacksTo(16)));

    /**
     * A whole structure (e.g. a mountain) phase-compressed into a single item by the magic mining
     * route. The block count is stored in its {@code minecraft:custom_data}; what it unpacks into is
     * future work.
     */
    public static final DeferredHolder<Item, Item> COMPRESSED_STRUCTURE = ITEMS.register("compressed_structure",
            () -> new Item(new Item.Properties().stacksTo(64)));

    /**
     * 宿主适配器:在裂隙宿主部署点上右键消耗,生成对应的非玩家宿主。
     * 生存侧获得宿主的入口(宿主生成蛋只进创造模式标签页)。
     */
    public static final DeferredHolder<Item, Item> MAGIC_GOLEM_ADAPTER =
            ITEMS.register("magic_golem_adapter", () -> new Item(new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<Item, Item> MECHANICAL_AUTOMATON_ADAPTER =
            ITEMS.register("mechanical_automaton_adapter", () -> new Item(new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<Item, Item> FLESH_GOLEM_ADAPTER =
            ITEMS.register("flesh_golem_adapter", () -> new Item(new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<MenuType<?>, MenuType<ModificationComponentMenu>> MODIFICATION_COMPONENT_MENU =
            MENUS.register("modification_component", () -> IMenuTypeExtension.create(ModificationComponentMenu::new));

    // ==================== 创造模式标签页 ====================

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ARSENAL_TAB =
            CREATIVE_MODE_TABS.register("arsenal_tab", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.arsenalgraft"))
                    .withTabsBefore(CreativeModeTabs.COMBAT)
                    .icon(() -> GRAFT.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // 三级芯片一起列出:漏掉高品级会让创造模式测不了 late/endgame 安装。
                        output.accept(GRAFT.get());
                        output.accept(GRAFT_RESONANT.get());
                        output.accept(GRAFT_AXIOM.get());
                        output.accept(ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_VESSEL_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_PIPELINE_NODE_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_BOUNDARY_PYLON_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_HOST_DEPLOYMENT_NODE_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_MAINTENANCE_TABLE_ITEM.get());
                        output.accept(ArsenalBlocks.RIFT_STABILIZER_NODE_ITEM.get());
                        output.accept(MAGIC_GOLEM_ADAPTER.get());
                        output.accept(MECHANICAL_AUTOMATON_ADAPTER.get());
                        output.accept(FLESH_GOLEM_ADAPTER.get());
                        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
                            output.accept(ArsenalEntityTypes.spawnEgg(spec).get());
                        }
                    }).build());

    // ==================== 状态标记 ====================

    /** AxiomCore 是否已加载 */
    private static boolean axiomCoreLoaded = false;

    // ==================== 构造函数 ====================

    public ArsenalGraft(IEventBus modEventBus, ModContainer modContainer) {
        VERSION = modContainer.getModInfo().getVersion().toString();
        // 检测 AxiomCore
        axiomCoreLoaded = ModList.get().isLoaded("axiomcore");
        if (axiomCoreLoaded) {
            LOGGER.info("Arsenal Graft: 检测到 AxiomCore，启用联动功能");
        }

        // 注册生命周期事件
        modEventBus.addListener(this::commonSetup);

        registerClient(modEventBus);

        // 注册延迟注册器
        ITEMS.register(modEventBus);
        MENUS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        ArsenalBlocks.register(modEventBus);
        ArsenalEntityTypes.register(modEventBus);

        // 注册能力系统
        ArsenalCapabilities.register(modEventBus);

        // 注册网络包
        ArsenalNetwork.register(modEventBus);

        // 注册身体器官行为（信号流水线）
        BodyOrgans.bootstrap();
        // 注册身体事件器官（事件总线：发起/修饰/响应）
        BodyEventOrgans.bootstrap();
        // 注册规则语言的内置表达式/条件/效果（必须在数据包加载前完成，模板解析要用）
        com.arsenalgraft.rule.RuleRegistries.bootstrap();

// 注册魔能属性
        com.arsenalgraft.energy.ArcaneEnergy.ATTRIBUTES.register(modEventBus);
        // 注册以太相属性(独立注册表,两个能量系统互不干扰)。
        com.arsenalgraft.energy.AetherPhaseEnergy.ATTRIBUTES.register(modEventBus);

        // 注册游戏事件
        NeoForge.EVENT_BUS.register(this);
        // 战斗生存数值面(基础生命/承伤系数):真实玩家与虚拟玩家同一入口。
        NeoForge.EVENT_BUS.register(com.arsenalgraft.combat.CombatSurvivalScaling.INSTANCE);
        // 时间缓滞领域:服务端每 tick 刷新领域状态。
        NeoForge.EVENT_BUS.register(com.arsenalgraft.chrono.AetherPhaseTimeFieldEvents.class);

        LOGGER.info("Arsenal Graft 初始化完成 - 改造已就绪");
    }

    // ==================== 事件处理 ====================


    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Arsenal Graft 通用设置开始");

        event.enqueueWork(() -> {
            // 初始化技能注册表
            SkillRegistry.init();

            // 初始化可选法术兼容桥
            SpellBridge.init();

            // 如果 AxiomCore 已加载，初始化联动
            if (axiomCoreLoaded) {
                AxiomCoreIntegration.init();
            }
        });

        LOGGER.info("Arsenal Graft 通用设置完成");
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        LOGGER.info("Arsenal Graft: 服务器启动完成");
    }

    @SubscribeEvent
    public void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new ModificationDataLoader());
        event.addListener(new BodyTuningLoader());
        event.addListener(new VoidAspectColorLoader());
        event.addListener(new com.arsenalgraft.synergy.SynergyDataLoader());
        event.addListener(new com.arsenalgraft.body.AmplifierClassDataLoader());
        // 共享规则:契约门控、不属于单个模板的那批行为(data/<ns>/arsenal_rules/)。
        event.addListener(new com.arsenalgraft.rule.SharedRuleLoader());
        LOGGER.debug("Arsenal Graft: 数据加载器已注册");
    }

    // ==================== 工具方法 ====================

    /** 客户端入口通过反射注册，避免专用服务器加载 client 类。 */
    private static void registerClient(IEventBus modEventBus) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        try {
            Class.forName("com.arsenalgraft.client.ClientBootstrap")
                    .getMethod("register", IEventBus.class)
                    .invoke(null, modEventBus);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to initialize Arsenal Graft client entry", e);
        }
    }

    /** 检查 AxiomCore 是否已加载。 */
    public static boolean isAxiomCoreLoaded() {
        return axiomCoreLoaded;
    }

    /** 检查指定 mod 是否已加载。 */
    public static boolean isModLoaded(String modId) {
        if ("axiomcore".equals(modId)) {
            return axiomCoreLoaded;
        }
        return ModList.get().isLoaded(modId);
    }
}
