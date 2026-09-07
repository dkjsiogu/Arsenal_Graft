package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.renderer.MechanicalArmAnimationManager;
import com.arsenalgraft.client.renderer.MechanicalArmDebug;
import com.arsenalgraft.client.renderer.MechanicalArmLayer;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.events.PlayerDataSyncHandler;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 合法构筑的完整同步集合、真实攻击四阶段与本地第一人称，不启用调试姿态。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RemoteArmAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.remoteArmShot");
    private static final String PREFIX = "remoteArmShot";
    private static final String WAIT = "wait";
    private static final String LOADOUT = """
            {"id":"review_legal_mix", "templates":["heterograft_six_arms","mechanical_arm",
            "mechanical_arm","reinforced_arm","reinforced_arm","shield_arm"],
            "mainHand":"minecraft:diamond_sword", "chipMode":"MANUAL"}
            """;
    private static final List<String> EXPECTED_TEMPLATES = List.of("heterograft_six_arms", "mechanical_arm",
            "mechanical_arm", "reinforced_arm", "reinforced_arm", "shield_arm").stream().sorted().toList();
    private static final List<String> EXPECTED_ITEMS = List.of("diamond_sword", "iron_sword", "golden_sword",
            "stone_sword", "wooden_sword", "diamond_axe", "netherite_sword", "iron_axe").stream().sorted().toList();
    private static final float[] PHASE_PROGRESS = {0.14F, 0.50F, 0.85F};
    private static final String[] PHASE_NAMES = {"windup", "contact", "recovery"};
    private static UUID botId;
    private static int ticks, step, age, targetId, animationStage, firstPersonFrames;
    private static List<ItemStack> authorityWeapons;
    private static List<String> expectedActive;
    private static float targetHealthBefore;
    private static boolean done;
    private static CompletableFuture<String> pending;

    private RemoteArmAutoShot() {
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        if (ENABLED && !done && event.getHand() == InteractionHand.MAIN_HAND) firstPersonFrames++;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 1800) { fail(mc, "阶段超时 " + step); return; }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            AutoShotSupport.confirmProceedButton(mc); return;
        }
        age++;
        mc.getToasts().clear();
        if (mc.screen != null) mc.setScreen(null);
        try {
            if (pending != null) {
                if (!pending.isDone()) return;
                String error = pending.join(); pending = null;
                if (WAIT.equals(error)) return;
                if (error != null) { fail(mc, error); return; }
                next(); return;
            }
            switch (step) {
                case 0 -> {
                    require("no_debug_pose", !MechanicalArmDebug.enabled(), "使用真实缓存及网络挥击动画");
                    mc.options.hideGui = true;
                    mc.options.fov().set(65);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    pending = AutoShotSupport.runOnServer(mc, RemoteArmAutoShot::prepare);
                }
                case 1 -> {
                    if (age < 30 || bot(mc) == null || RemotePlayerModifications.view(bot(mc)).getInstalledCount() == 0) return;
                    verifyClient(bot(mc));
                    next();
                }
                case 2 -> captureView(mc, 0, "remote_arm_front");
                case 3 -> captureView(mc, 90, "remote_arm_side");
                case 4 -> captureView(mc, 180, "remote_arm_back");
                case 5 -> {
                    aim(mc, -40);
                    if (age < 20) return;
                    AutoShotSupport.grab(mc, PREFIX, "remote_arm_idle");
                    animationStage = 0;
                    pending = AutoShotSupport.runOnServer(mc, observer -> {
                        ServerPlayer actor = observer.server.getPlayerList().getPlayer(botId);
                        IronGolem target = createTarget(actor);
                        actor.swing(InteractionHand.MAIN_HAND);
                        actor.attack(target);
                        require("remote_damage", target.getHealth() < targetHealthBefore,
                                "ServerPlayer.attack 真实结算伤害=" + (targetHealthBefore - target.getHealth()));
                        return null;
                    });
                }
                case 6 -> {
                    if (captureAnimation(mc, bot(mc), "remote_arm")) next();
                }
                case 7 -> {
                    if (age < 30) return;
                    mc.options.hideGui = false;
                    firstPersonFrames = 0;
                    pending = AutoShotSupport.runOnServer(mc, observer -> {
                        ValidationDuelFixture.apply(observer, LOADOUT);
                        populateLegalWeapons(observer);
                        observer.setGameMode(GameType.SURVIVAL);
                        observer.teleportTo(observer.serverLevel(), 6, 240, 0, 180, 0);
                        createTarget(observer);
                        return null;
                    });
                }
                case 8 -> {
                    if (age < 30 || mc.level.getEntity(targetId) == null) return;
                    require("first_person_render_enabled", !mc.options.hideGui && firstPersonFrames > 0,
                            "使用真实第一人称手部渲染，已绘制帧数=" + firstPersonFrames);
                    require("local_weapons", MechanicalArmLayer.cachedWeaponList(mc.player).size() == 4,
                            "完整构筑有四件主动武器，其余四件处于被动/施法握持槽");
                    AutoShotSupport.grab(mc, PREFIX, "local_arm_fp_idle");
                    animationStage = 0;
                    mc.gameMode.attack(mc.player, mc.level.getEntity(targetId));
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    next();
                }
                case 9 -> {
                    if (captureAnimation(mc, mc.player, "local_arm_fp")) next();
                }
                case 10 -> pending = AutoShotSupport.runOnServer(mc, observer -> {
                    var target = (IronGolem) observer.serverLevel().getEntity(targetId);
                    require("local_damage", target != null && target.getHealth() < targetHealthBefore,
                            "本地 gameMode.attack 经真实 C2S 触发主手及副臂伤害");
                    return null;
                });
                case 11 -> {
                    AutoShotSupport.complete(mc, PREFIX,
                            "合法六改造/八件组件物品/四主动武器完整同步，双端缓存分离，服务端 bot 与真实本地攻击四阶段；不是双真实客户端");
                    done = true; mc.execute(mc::stop);
                }
                default -> throw new IllegalStateException("未知阶段 " + step);
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static String prepare(ServerPlayer observer) {
        var level = observer.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(0, 0, false, false);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, observer.server);
        for (BlockPos pos : BlockPos.betweenClosed(-14, 239, -14, 14, 239, 14)) {
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        observer.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(observer);
        observer.setGameMode(GameType.SPECTATOR);
        observer.teleportTo(level, 0, 241, -6, 0, 5);
        ServerPlayer actor = ValidationDuelFixture.spawn(observer, "ReviewArms", LOADOUT);
        populateLegalWeapons(actor);
        actor.teleportTo(level, 0, 240, 0, 180, 0);
        actor.setYBodyRot(180);
        actor.setYHeadRot(180);
        botId = actor.getUUID();
        PlayerModificationData data = actor.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        require("server_templates_exact", templates(data).equals(EXPECTED_TEMPLATES), templates(data).toString());
        require("server_items_exact", itemIds(componentItems(data, false)).equals(EXPECTED_ITEMS),
                "八件不同物品完整装入实际组件 " + itemIds(componentItems(data, false)));
        authorityWeapons = componentItems(data, true);
        expectedActive = itemIds(authorityWeapons);
        require("server_active_weapons_exact", expectedActive.size() == 4
                        && itemIds(MechanicalArmWeaponCache.getWeapons(actor).stream()
                        .map(MechanicalArmWeaponCache.WeaponSlotInfo::weapon).toList()).equals(expectedActive),
                "四件主动武器 " + expectedActive);
        return null;
    }

    private static void populateLegalWeapons(ServerPlayer actor) {
        PlayerModificationData data = actor.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        List<String> held = List.of("diamond_sword", "iron_sword", "golden_sword", "stone_sword",
                "wooden_sword", "diamond_axe", "netherite_sword", "iron_axe");
        int mechanicalIndex = 6;
        for (InstalledModification mod : data.getAllModifications()) {
            for (var component : mod.getComponents().values()) {
                if (component instanceof HeterograftComponent graft) {
                    require("six_arm_grips", graft.getTotalSlots() == 6
                                    && graft.getArmConfigs().stream().filter(config -> config.gripType().canAttack()).count() == 2,
                            "保留 six_arms 的两主动、两被动、两施法，不把仓位数量误当攻击臂数量");
                    for (int slot = 0; slot < 6; slot++) graft.setItem(slot, weapon(held.get(slot)));
                } else if (component instanceof InventoryComponent inventory && inventory.getSlotFilter() == SlotFilter.WEAPON) {
                    for (int slot = 0; slot < inventory.getSlotCount(); slot++) inventory.setItem(slot, ItemStack.EMPTY);
                    if (mod.getTemplateId().getPath().equals("mechanical_arm")) {
                        inventory.setItem(0, weapon(held.get(mechanicalIndex++)));
                    }
                }
            }
        }
        require("deterministic_component_loadout", mechanicalIndex == 8,
                "六臂六槽各放一件，两个机械臂各只填槽0；其余机械臂及强化臂仓位留空");
        MechanicalArmWeaponCache.invalidate(actor.getUUID());
        PlayerDataSyncHandler.syncModificationData(actor, "隔离验收确定性组件装载");
    }

    private static ItemStack weapon(String path) {
        return new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(path)));
    }

    private static IronGolem createTarget(ServerPlayer actor) {
        IronGolem target = EntityType.IRON_GOLEM.create(actor.serverLevel());
        if (target == null) throw new IllegalStateException("无法生成攻击目标");
        target.moveTo(actor.getX(), 240, actor.getZ() - 2.5, 0, 0);
        target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        actor.serverLevel().addFreshEntity(target);
        targetId = target.getId();
        targetHealthBefore = target.getHealth();
        return target;
    }

    private static void verifyClient(AbstractClientPlayer actor) {
        PlayerModificationData data = RemotePlayerModifications.view(actor);
        require("remote_templates_exact", templates(data).equals(EXPECTED_TEMPLATES), templates(data).toString());
        require("remote_items_exact", itemIds(componentItems(data, false)).equals(EXPECTED_ITEMS),
                "完整物品集合=" + itemIds(componentItems(data, false)));
        List<ItemStack> rendered = MechanicalArmLayer.cachedWeaponList(actor);
        require("remote_render_weapons_exact", itemIds(rendered).equals(expectedActive), itemIds(rendered).toString());
        require("logical_side_cache_separation", rendered.stream()
                        .noneMatch(clientItem -> authorityWeapons.stream().anyMatch(serverItem -> clientItem == serverItem)),
                "渲染只能使用反序列化副本，不能泄漏服务端 ItemStack 引用来绕过网络同步");
    }

    private static boolean captureAnimation(Minecraft mc, AbstractClientPlayer actor, String name) {
        if (actor == null) return false;
        var state = MechanicalArmAnimationManager.getAnimationState(actor.getId());
        if (state == null) {
            float deployed = MechanicalArmAnimationManager.getDeployProgressSmooth(actor.getId(), 0);
            if (animationStage == 3 && age > 28 && deployed < 0.02F) {
                require(name + "_stowed", true, "真实收纳进度=" + deployed);
                AutoShotSupport.grab(mc, PREFIX, name + "_stowed");
                return true;
            }
            return false;
        }
        float progress = state.getInterpolatedProgress(0);
        if (animationStage < 3 && progress >= PHASE_PROGRESS[animationStage]) {
            require(name + "_phase_" + animationStage,
                    state.getEntries().size() == 4 && state.getTargetId() == targetId,
                    "真实挥击包四武器，progress=" + progress);
            AutoShotSupport.grab(mc, PREFIX, name + "_" + PHASE_NAMES[animationStage]);
            animationStage++;
        }
        return false;
    }

    private static List<String> templates(PlayerModificationData data) {
        return data.getAllModifications().stream().map(mod -> mod.getTemplateId().getPath()).sorted().toList();
    }

    private static List<ItemStack> componentItems(PlayerModificationData data, boolean onlyActive) {
        List<ItemStack> items = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) for (var component : mod.getComponents().values()) {
            if (component instanceof HeterograftComponent graft) {
                for (var held : graft.getAllHeldItems()) if (!onlyActive || held.gripType().canAttack()) items.add(held.item());
            } else if (component instanceof InventoryComponent inventory && inventory.getSlotFilter() == SlotFilter.WEAPON) {
                for (int slot = 0; slot < inventory.getSlotCount(); slot++) {
                    if (!inventory.getItem(slot).isEmpty()) items.add(inventory.getItem(slot));
                }
            }
        }
        return items;
    }

    private static List<String> itemIds(List<ItemStack> items) {
        return items.stream().map(item -> BuiltInRegistries.ITEM.getKey(item.getItem()).getPath()).sorted().toList();
    }

    private static AbstractClientPlayer bot(Minecraft mc) {
        return mc.level.players().stream().filter(player -> player.getUUID().equals(botId)).findFirst().orElse(null);
    }

    private static void captureView(Minecraft mc, float yaw, String name) {
        aim(mc, yaw);
        if (age < 20) return;
        AutoShotSupport.grab(mc, PREFIX, name); next();
    }

    private static void aim(Minecraft mc, float around) {
        double angle = Math.toRadians(around);
        double x = Math.sin(angle) * 6, z = -Math.cos(angle) * 6;
        mc.player.setPos(x, 240.2, z);
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(x, -z)));
        mc.player.setXRot(5);
    }

    private static void require(String name, boolean passed, String detail) {
        AutoShotSupport.check(PREFIX, name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }

    private static void next() { step++; age = 0; }

    private static void fail(Minecraft mc, String reason) {
        done = true;
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
