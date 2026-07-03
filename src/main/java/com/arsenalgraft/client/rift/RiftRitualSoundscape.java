package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Cue;
import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Layer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Client-side player for the rift ritual's positional three-layer soundscape. */
public final class RiftRitualSoundscape {
    private static final boolean LOG_CUES = Boolean.getBoolean("arsenalgraft.riftAutoShot");
    private static final RiftRitualSoundPlanner PLANNER = new RiftRitualSoundPlanner();
    private static final RiftRitualSoundValidation VALIDATION = new RiftRitualSoundValidation();
    private static BlockPos cachedAltar;

    private RiftRitualSoundscape() {
    }

    /**
     * Advances ritual audio for the current client tick.
     *
     * Args:
     *   mc: Active Minecraft client instance.
     */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || !ClientRiftRitualState.shouldRender(mc)) {
            reset();
            return;
        }

        RiftRitualVisualState visual = ClientRiftRitualState.visual(mc, 0.0F);
        List<Cue> cues = PLANNER.plan(mc.level.getGameTime(), visual);
        if (cues.isEmpty()) {
            return;
        }

        BlockPos altar = RiftSceneLocator.findMechanicalAltar(mc.level, mc.player.blockPosition(), cachedAltar);
        if (altar != null) {
            cachedAltar = altar.immutable();
        }
        Vec3 source = altar == null ? mc.player.position() : Vec3.atCenterOf(altar);
        for (Cue cue : cues) {
            playCue(mc, visual, source, cue);
        }
    }

    /** Clears cached rhythm and altar location when the client world changes. */
    public static void reset() {
        PLANNER.reset();
        VALIDATION.reset();
        cachedAltar = null;
    }

    public static void requireAutoShotCoverage() {
        if (!VALIDATION.hasRequiredAutoShotCoverage()) {
            throw new IllegalStateException("[riftSound] missing required sound coverage: "
                    + VALIDATION.missingAutoShotCoverage());
        }
        ArsenalGraft.LOGGER.info("[riftSound] validation coverage {}", VALIDATION.summary());
    }

    private static void playCue(Minecraft mc, RiftRitualVisualState visual, Vec3 source, Cue cue) {
        SoundEvent sound = soundFor(cue);
        mc.level.playLocalSound(
                source.x,
                source.y,
                source.z,
                sound,
                SoundSource.BLOCKS,
                cue.volume(),
                cue.pitch(),
                false
        );
        if (LOG_CUES) {
            VALIDATION.record(cue);
            ArsenalGraft.LOGGER.info(
                    "[riftSound] layer={} side={} phase={} tick={} interval={} extraction={} threat={} sound={} volume={} pitch={} distorted={}",
                    cue.layer(),
                    cue.side(),
                    visual.phase(),
                    cue.tick(),
                    cue.intervalTicks(),
                    String.format("%.2f", visual.extractionRate()),
                    visual.backlashThreat(),
                    sound.getLocation(),
                    String.format("%.2f", cue.volume()),
                    String.format("%.2f", cue.pitch()),
                    cue.distorted()
            );
        }
    }

    private static SoundEvent soundFor(Cue cue) {
        return switch (cue.side()) {
            case MECHANICAL -> mechanicalSound(cue.layer());
            case MAGIC -> magicSound(cue.layer());
            case BIO -> bioSound(cue.layer());
            case HYBRID -> hybridSound(cue.layer());
        };
    }

    private static SoundEvent mechanicalSound(Layer layer) {
        return switch (layer) {
            case AMBIENT -> SoundEvents.VAULT_AMBIENT;
            case EXTRACTION -> SoundEvents.PISTON_EXTEND;
            case ALTAR_HIT -> SoundEvents.ANVIL_HIT;
            case EMERGENCY_STOP -> SoundEvents.BEACON_DEACTIVATE;
            case CRITICAL -> SoundEvents.REDSTONE_TORCH_BURNOUT;
            case VESSEL_FULL -> SoundEvents.VAULT_INSERT_ITEM;
        };
    }

    private static SoundEvent magicSound(Layer layer) {
        return switch (layer) {
            case AMBIENT -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            case EXTRACTION -> SoundEvents.ENCHANTMENT_TABLE_USE;
            case ALTAR_HIT -> SoundEvents.AMETHYST_BLOCK_HIT;
            case EMERGENCY_STOP -> SoundEvents.BEACON_DEACTIVATE;
            case CRITICAL -> SoundEvents.EVOKER_PREPARE_ATTACK;
            case VESSEL_FULL -> SoundEvents.AMETHYST_BLOCK_CHIME;
        };
    }

    private static SoundEvent bioSound(Layer layer) {
        return switch (layer) {
            case AMBIENT -> SoundEvents.WARDEN_HEARTBEAT;
            case EXTRACTION -> SoundEvents.SCULK_BLOCK_CHARGE;
            case ALTAR_HIT -> SoundEvents.GOAT_RAM_IMPACT;
            case EMERGENCY_STOP -> SoundEvents.BEACON_DEACTIVATE;
            case CRITICAL -> SoundEvents.SCULK_SHRIEKER_SHRIEK;
            case VESSEL_FULL -> SoundEvents.SCULK_CATALYST_BLOOM;
        };
    }

    private static SoundEvent hybridSound(Layer layer) {
        return switch (layer) {
            case AMBIENT -> SoundEvents.CONDUIT_AMBIENT_SHORT;
            case EXTRACTION -> SoundEvents.RESPAWN_ANCHOR_CHARGE;
            case ALTAR_HIT -> SoundEvents.SHIELD_BLOCK;
            case EMERGENCY_STOP -> SoundEvents.BEACON_DEACTIVATE;
            case CRITICAL -> SoundEvents.BEACON_DEACTIVATE;
            case VESSEL_FULL -> SoundEvents.BEACON_POWER_SELECT;
        };
    }
}
