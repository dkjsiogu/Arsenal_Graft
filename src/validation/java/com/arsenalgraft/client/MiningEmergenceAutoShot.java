package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Real in-game validation of the MINE emergence slice at mountain scale: the SAME mining action
 * levels a real 31x31x31 stone mountain three different ways — mechanical smash (crater, loot at
 * crater, +heat), flesh devour (crater, loot consumed, +hunger), magic extract (crater, loot into
 * inventory, +arcane_pressure). Enable with {@code -Darsenalgraft.miningAutoShot=true} plus
 * {@code -Darsenalgraft.quickPlaySingleplayer=devworld}.
 *
 * <p>Evidence: three third-person screenshots in {@code run/screenshots/} plus server log lines
 * tagged {@code [miningEmergence]} (block counts) and {@code [miningAutoShot]}.</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class MiningEmergenceAutoShot {

    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.miningAutoShot");
    // Player stands back at (-16,302,0) facing east; the mountain fills x=0..30. Mine its west face.
    private static final BlockPos MINE_TARGET = new BlockPos(2, 303, 0);
    private static final String MOUNTAIN_FILL = "fill 0 288 -15 30 318 15 minecraft:stone";

    private static int ticks = -1;
    private static boolean done = false;

    private MiningEmergenceAutoShot() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            return;
        }
        ClientPacketListener connection = mc.player.connection;
        if (connection == null) {
            return;
        }
        try {
            if (mc.screen != null) {
                mc.setScreen(null);
            }
            ticks++;
            switch (ticks) {
                case 5 -> {
                    mc.options.hideGui = false;
                    mc.options.gamma().set(1.0);
                    mc.options.fov().set(90);
                }
                // One command per tick, started late so the server player is fully ready.
                // Survival + Haste + netherite pickaxe instamines stone -> fires a real BreakEvent.
                case 30 -> send(connection, "gamemode survival");
                case 32 -> send(connection, "clear @s");
                case 35 -> send(connection, "effect give @s minecraft:haste 99999 20 true");
                case 40 -> send(connection, "item replace entity @s weapon.mainhand with minecraft:netherite_pickaxe");
                case 45 -> send(connection, "time set noon");
                case 50 -> send(connection, "weather clear");
                case 53 -> send(connection, "attribute @s minecraft:player.block_interaction_range base set 64");
                case 55 -> send(connection, "tp @s -16 302 0 -90 0");
                case 62 -> send(connection, "fill -20 301 -3 0 301 3 minecraft:stone");
                case 68 -> send(connection, MOUNTAIN_FILL);
                case 76 -> send(connection, "tp @s -16 302 0 -90 0");
                case 80 -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                case 84 -> send(connection, "arsenal clear @s");
                case 88 -> send(connection, "arsenal grant @s arsenalgraft:hydraulic_pulverizer");
                case 96 -> mine(mc, "mechanical");
                case 114 -> grab(mc, "mining_mechanical_smash");
                case 120 -> send(connection, "arsenal clear @s");
                case 126 -> send(connection, MOUNTAIN_FILL);
                case 136 -> send(connection, "arsenal grant @s arsenalgraft:devouring_gullet");
                case 144 -> mine(mc, "flesh");
                case 162 -> grab(mc, "mining_flesh_devour");
                case 170 -> send(connection, "arsenal clear @s");
                case 176 -> send(connection, MOUNTAIN_FILL);
                case 186 -> send(connection, "arsenal grant @s arsenalgraft:arcane_extractor");
                case 194 -> mine(mc, "magic");
                case 212 -> grab(mc, "mining_magic_extract");
                // Redeploy phase: consume a compressed structure back into a real structure.
                case 218 -> send(connection, "tp @s -45 256 0 -90 0");
                case 224 -> send(connection, "fill -60 249 -10 -30 275 10 minecraft:air");
                case 230 -> send(connection, "fill -56 250 -6 -34 250 6 minecraft:stone");
                case 236 -> send(connection, "tp @s -52 251 0 -90 0");
                case 242 -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                case 248 -> send(connection, "item replace entity @s weapon.mainhand with arsenalgraft:compressed_structure[custom_data={blocks:2200}]");
                case 256 -> redeploy(mc);
                case 274 -> grab(mc, "mining_redeploy");
                case 284 -> finish(mc);
                default -> { }
            }
        } catch (RuntimeException e) {
            ArsenalGraft.LOGGER.warn("[miningAutoShot] aborting: {}", e.getMessage());
            finish(mc);
        }
    }

    private static void mine(Minecraft mc, String route) {
        ArsenalGraft.LOGGER.info("[miningAutoShot] {} pre-mine: playerPos={} target={} targetBlock={}",
                route, mc.player.blockPosition(), MINE_TARGET, mc.level.getBlockState(MINE_TARGET).getBlock());
        boolean broke = mc.gameMode.startDestroyBlock(MINE_TARGET, Direction.WEST);
        ArsenalGraft.LOGGER.info("[miningAutoShot] {} route: broke centre {} at {}", route, broke, MINE_TARGET);
    }

    private static void redeploy(Minecraft mc) {
        // Right-click the platform block in front of the player with the compressed structure in hand.
        BlockPos floor = new BlockPos(-40, 250, 0);
        BlockHitResult hit = new BlockHitResult(new Vec3(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5),
                Direction.UP, floor, false);
        var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        ArsenalGraft.LOGGER.info("[miningAutoShot] redeploy useItemOn -> {}", result);
    }

    private static void grab(Minecraft mc, String name) {
        RenderTarget target = mc.getMainRenderTarget();
        Screenshot.grab(mc.gameDirectory, name + ".png", target,
                msg -> ArsenalGraft.LOGGER.info("[miningAutoShot] {}", msg.getString()));
        ArsenalGraft.LOGGER.info("[miningAutoShot] grabbed {}", name);
    }

    private static void send(ClientPacketListener connection, String command) {
        connection.sendCommand(command);
    }

    private static void finish(Minecraft mc) {
        done = true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        ArsenalGraft.LOGGER.info("[miningAutoShot] done");
        mc.execute(mc::stop);
    }
}
