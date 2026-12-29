package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.combat.ArrowGrip;
import com.arsenalgraft.network.ModificationActionPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 可复现靶场。布置场地、手术原料和来箭，后续只按客户端使用键、转向和丢弃键。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArrowGripAutoShot {
    private static final String SCENE = "arrowGripShot";
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft." + SCENE);
    private static final BlockPos BASE = new BlockPos(8, 170, 8);
    private static final BlockPos TARGET = BASE.west(7).above();
    private static int ticks, phase, next;
    private static boolean started, done;
    private static Arrow shot;
    private static CompletableFuture<String> result;

    private ArrowGripAutoShot() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 3300) throw new IllegalStateException("Range stalled at " + phase);
            if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
            if (mc.player == null || mc.level == null) {
                if (!started && mc.screen instanceof TitleScreen) {
                    started = true;
                    mc.options.pauseOnLostFocus = false;
                    mc.options.renderDistance().set(5);
                    AutoShotSupport.configureGuiScale(mc);
                    mc.createWorldOpenFlows().createFreshLevel(SCENE,
                            new LevelSettings(SCENE, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                                    new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(0, false, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
                }
                return;
            }
            if (mc.player.tickCount < 30 || ticks < next) return;
            if (result != null) {
                if (!result.isDone()) return;
                String error = result.join();
                result = null;
                if (error != null) throw new IllegalStateException(error);
                advance(6);
                return;
            }
            var player = mc.player;
            switch (phase) {
                case 0 -> server(mc, p -> {
                    for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
                        p.serverLevel().setBlockAndUpdate(BASE.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    }
                    p.serverLevel().setBlockAndUpdate(TARGET, Blocks.TARGET.defaultBlockState());
                    p.serverLevel().setBlockAndUpdate(BASE.east(3), ArsenalBlocks.CLINICAL_SURGICAL_TABLE.get().defaultBlockState());
                    p.teleportTo(p.serverLevel(), 8.5, 170, 8.5, 0, 0);
                    p.getInventory().setItem(10, new ItemStack(ArsenalGraft.GRAFT.get()));
                    p.getInventory().setItem(11, new ItemStack(Items.IRON_INGOT, 4));
                    return null;
                });
                case 1 -> {
                    PacketDistributor.sendToServer(ModificationActionPacket.install(ArrowGrip.ARM));
                    advance(20);
                }
                case 2 -> {
                    if (!ArrowGrip.freeArm(player)) return;
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    player.setYRot(-90);
                    player.setXRot(0);
                    advance(3);
                }
                case 3 -> {
                    AutoShotSupport.grab(mc, SCENE, "third_person_silhouette");
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    player.setYRot(-90);
                    player.setXRot(0);
                    mc.options.keyUse.setDown(true);
                    advance(6);
                }
                case 4 -> server(mc, p -> {
                    check("paid_install", !p.isCreative() && p.getInventory().isEmpty() && ArrowGrip.freeArm(p));
                    return launch(p, 1);
                });
                case 5 -> server(mc, p -> {
                    check("caught", ArrowGrip.holding(p) && shot.isAlive() && shot.getDeltaMovement().lengthSqr() == 0);
                    return null;
                });
                case 6 -> {
                    // The target is west of the player. Face west and add the
                    // small ballistic elevation needed to compensate gravity.
                    player.setYRot(90);
                    player.setXRot(-6);
                    advance(9);
                }
                case 7 -> {
                    AutoShotSupport.grab(mc, SCENE, "held_before_release");
                    mc.options.keyUse.setDown(false);
                    advance(8);
                }
                case 8 -> server(mc, p -> {
                    check("same_arrow", shot.getOwner() == p && shot.isAlive() && !ArrowGrip.holding(p));
                    check("pickup_unchanged", shot.pickup == AbstractArrow.Pickup.DISALLOWED);
                    check("target_power", p.serverLevel().getBlockState(TARGET).getValue(BlockStateProperties.POWER) > 0);
                    return null;
                });
                case 9 -> {
                    player.setYRot(90);
                    player.setXRot(-6);
                    AutoShotSupport.grab(mc, SCENE, "arrow_in_target");
                    // The second arrow must arrive from the east-facing cone.
                    player.setYRot(-90);
                    player.setXRot(0);
                    mc.options.keyUse.setDown(true);
                    advance(8);
                }
                case 10 -> server(mc, p -> launch(p, 1));
                case 11 -> server(mc, p -> {
                    check("held_again", ArrowGrip.holding(p));
                    return null;
                });
                case 12 -> {
                    mc.options.keyDrop.setDown(true);
                    advance(3);
                }
                case 13 -> {
                    mc.options.keyDrop.setDown(false);
                    mc.options.keyUse.setDown(false);
                    advance(6);
                }
                case 14 -> server(mc, p -> {
                    check("cancelled", !ArrowGrip.holding(p) && shot.isAlive() && shot.getOwner() == null
                            && shot.position().distanceTo(p.position()) < 2.5 && shot.getDeltaMovement().horizontalDistance() < 0.01);
                    return null;
                });
                case 15 -> {
                    player.setYRot(-90);
                    player.setXRot(0);
                    mc.options.keyUse.setDown(true);
                    advance(6);
                }
                case 16 -> server(mc, p -> launch(p, -1, 5.5));
                case 17 -> server(mc, p -> {
                    check("rear_hit", !ArrowGrip.holding(p) && p.getHealth() < p.getMaxHealth());
                    return null;
                });
                case 18 -> {
                    mc.options.keyUse.setDown(false);
                    AutoShotSupport.complete(mc, SCENE, "固定靶场和来箭，普通生存付费安装、第一/第三人称改造轮廓、使用键截箭、转向射中标靶、取消与背后来箭。");
                    done = true;
                    mc.stop();
                }
                default -> throw new IllegalStateException("Unknown phase");
            }
        } catch (Throwable error) {
            AutoShotSupport.grab(mc, SCENE, "range_failure");
            AutoShotSupport.fail(mc, SCENE, "phase " + phase + " " + error, () -> { done = true; mc.stop(); });
        }
    }

    private static String launch(ServerPlayer player, int side) {
        return launch(player, side, 7.0);
    }

    private static String launch(ServerPlayer player, int side, double distance) {
        var level = player.serverLevel();
        shot = new Arrow(level, player.getX() + distance * side, player.getEyeY(), player.getZ(), new ItemStack(Items.ARROW), null);
        shot.pickup = AbstractArrow.Pickup.DISALLOWED;
        shot.shoot(-side, 0, 0, 1.3F, 0);
        return level.addFreshEntity(shot) ? null : "Launch failed";
    }

    private static void check(String name, boolean ok) {
        AutoShotSupport.check(SCENE, name, ok, "phase " + phase);
        if (!ok) throw new IllegalStateException(name);
    }

    private static void server(Minecraft mc, Function<ServerPlayer, String> action) {
        result = AutoShotSupport.runOnServer(mc, action);
    }

    private static void advance(int delay) {
        phase++;
        next = ticks + delay;
    }
}
