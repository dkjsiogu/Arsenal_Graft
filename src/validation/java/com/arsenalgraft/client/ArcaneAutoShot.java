package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 生存真实双击跳跃、死亡重生、断开重登和疾走回收；不人工授予飞行。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArcaneAutoShot {
    private static final String PREFIX = "arcaneAutoShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arcaneAutoShot");
    private static final String WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "devworld");
    private static final ResourceLocation FLIGHT = id("void_wings_flight");
    private static final ResourceLocation SPEED = id("arcane_sprint_speed");
    private static int ticks, step, age;
    private static boolean done, reconnecting;
    private static UUID wings, sprint;
    private static ServerPlayer priorSession;
    private static double savedEnergy;
    private static CompletableFuture<String> pending;

    private ArcaneAutoShot() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        age++;
        if (++ticks > 3600) { fail(mc, "超时，阶段=" + step); return; }
        try {
            if (step == 14 && mc.player == null && age > 20 && mc.getSingleplayerServer() == null) {
                require("logout_release", !priorSession.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(FLIGHT),
                        "真实断开后的旧实体不再保留本模组飞行来源");
                if (!reconnecting) {
                    reconnecting = true;
                    mc.createWorldOpenFlows().openWorld(WORLD, () -> fail(mc, "重登返回标题页"));
                    next();
                }
                return;
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null) {
                AutoShotSupport.confirmProceedButton(mc);
                return;
            }
            mc.getToasts().clear();
            if (pending != null) {
                if (!pending.isDone()) return;
                String error = pending.join();
                pending = null;
                if (error != null) { fail(mc, error); return; }
                next(); return;
            }
            if (mc.player.isAlive() && mc.screen != null && step != 13) mc.setScreen(null);
            switch (step) {
                case 0 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    player.setGameMode(GameType.SURVIVAL);
                    player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).clearAllModifications(player);
                    player.getInventory().clearContent();
                    for (int x = -12; x <= 12; x++) for (int z = -12; z <= 36; z++)
                        player.serverLevel().setBlockAndUpdate(new BlockPos(x, 139, z), Blocks.STONE.defaultBlockState());
                    player.teleportTo(0.5, 140, 0.5);
                    player.getServer().getCommands().performPrefixedCommand(player.getServer().createCommandSourceStack(),
                            "spawnpoint " + player.getGameProfile().getName() + " 0 140 0");
                    player.getAttribute(ArcaneEnergy.ENERGY_REGEN).setBaseValue(0);
                    ArcaneEnergy.setCurrent(player, 100);
                    var w = ModificationRegistry.grantModification(player, id("void_wings"));
                    var s = ModificationRegistry.grantModification(player, id("arcane_sprint"));
                    require("installation", w != null && s != null, "合法安装飞行与疾走");
                    wings = w.getSlotId(); sprint = s.getSlotId();
                    return null;
                });
                case 1 -> {
                    if (age < 20) return;
                    require("survival_flight_source", mc.player.mayFly() && !mc.player.getAbilities().mayfly,
                            "飞行来自同步属性，不是原版创造权限");
                    next();
                }
                case 2 -> { mc.options.keyJump.setDown(true); next(); }
                case 3 -> { if (age >= 2) { mc.options.keyJump.setDown(false); next(); } }
                case 4 -> { if (age >= 2) { mc.options.keyJump.setDown(true); next(); } }
                case 5 -> { if (age >= 2) { mc.options.keyJump.setDown(false); next(); } }
                case 6 -> {
                    if (age < 20) return;
                    AutoShotSupport.grab(mc, PREFIX, "arcane_real_flight");
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("real_flight_cost", player.getAbilities().flying && ArcaneEnergy.current(player) < 100,
                                "真实跳跃输入已起飞并持续耗能，energy=" + ArcaneEnergy.current(player));
                        return null;
                    });
                }
                case 7 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    priorSession = player;
                    player.getServer().getCommands().performPrefixedCommand(player.getServer().createCommandSourceStack(),
                            "kill " + player.getGameProfile().getName());
                    return null;
                });
                case 8 -> {
                    if (age < 12) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("death_release", !player.isAlive() && !player.mayFly() && !player.getAbilities().flying,
                                "死亡状态自动回收权限与 flying");
                        return null;
                    });
                }
                case 9 -> { mc.player.respawn(); next(); }
                case 10 -> {
                    if (age < 20 || !mc.player.isAlive()) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        var mod = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(wings);
                        require("respawn_clone", player != priorSession && mod != null && mod.isActive()
                                        && player.mayFly() && !player.getAbilities().flying,
                                "真实新实体保留安装状态，重新判定权限但不自动起飞");
                        return null;
                    });
                }
                case 11 -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(wings.toString())); next(); }
                case 12 -> {
                    if (age < 12) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("disabled_before_logout", !player.mayFly(), "带停用状态退出");
                        savedEnergy = ArcaneEnergy.current(player);
                        priorSession = player;
                        return null;
                    });
                }
                case 13 -> {
                    mc.level.disconnect();
                    mc.disconnect(new TitleScreen());
                    next();
                }
                case 14 -> { }
                case 15 -> {
                    if (age < 20) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        var mod = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(wings);
                        require("real_relogin_state", player != priorSession && mod != null && !mod.isActive()
                                        && !player.mayFly() && !player.getAbilities().flying,
                                "重开同一复制存档，停用实例和撤销权限均落盘");
                        require("real_relogin_energy", Math.abs(ArcaneEnergy.current(player) - savedEnergy) < 0.01,
                                "重登保留实际魔能余额 " + savedEnergy + " → " + ArcaneEnergy.current(player));
                        return null;
                    });
                }
                case 16 -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(wings.toString())); next(); }
                case 17 -> {
                    if (age < 12) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("relogin_reactivate", player.mayFly(), "重登后重新启用可恢复合法权限");
                        return null;
                    });
                }
                case 18 -> {
                    PacketDistributor.sendToServer(ModificationActionPacket.toggle(wings.toString()));
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        player.teleportTo(0.5, 140, 0.5);
                        player.getFoodData().setFoodLevel(20);
                        ArcaneEnergy.setCurrent(player, 100);
                        return null;
                    });
                }
                case 19 -> {
                    if (age < 10) return;
                    mc.player.setYRot(0); mc.player.setXRot(0);
                    mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true); next();
                }
                case 20 -> {
                    if (age < 24) return;
                    AutoShotSupport.grab(mc, PREFIX, "arcane_real_sprint");
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
                        require("real_sprint_cost", player.isSprinting() && speed.hasModifier(SPEED)
                                        && ArcaneEnergy.current(player) < 100
                                        && Math.abs(speed.getBaseValue() - 0.1) < 0.00001,
                                "真实疾跑输入带来有费用的临时加速，基础值不复利");
                        return null;
                    });
                }
                case 21 -> { PacketDistributor.sendToServer(ModificationActionPacket.toggle(sprint.toString())); next(); }
                case 22 -> {
                    if (age < 10) return;
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("sprint_toggle_release", !player.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(SPEED),
                                "仍在按疾跑键时，停用立即回收额外速度");
                        savedEnergy = ArcaneEnergy.current(player);
                        return null;
                    });
                }
                case 23 -> { PacketDistributor.sendToServer(ModificationActionPacket.uninstall(sprint.toString())); next(); }
                case 24 -> {
                    if (age < 12) return;
                    releaseKeys(mc);
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        require("sprint_uninstall_release", player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                                        .getModification(sprint) == null
                                        && !player.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(SPEED)
                                        && Math.abs(ArcaneEnergy.current(player) - savedEnergy) < 0.01,
                                "卸载后无速度或扣能残留");
                        return null;
                    });
                }
                default -> {
                    AutoShotSupport.complete(mc, PREFIX, "真实生存飞行与疾走输入、死亡重生、集成服务器关闭再开存档、停用／卸载回收");
                    done = true; mc.execute(mc::stop);
                }
            }
        } catch (RuntimeException error) { fail(mc, error.toString()); }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path); }
    private static void require(String name, boolean pass, String detail) {
        AutoShotSupport.check(PREFIX, name, pass, detail);
        if (!pass) throw new IllegalStateException(name + ": " + detail);
    }
    private static void next() { step++; age = 0; }
    private static void releaseKeys(Minecraft mc) {
        mc.options.keyJump.setDown(false); mc.options.keyUp.setDown(false); mc.options.keySprint.setDown(false);
    }
    private static void fail(Minecraft mc, String reason) {
        done = true; releaseKeys(mc);
        AutoShotSupport.fail(mc, PREFIX, reason, () -> mc.execute(mc::stop));
    }
}
