package com.arsenalgraft.client;

import com.arsenalgraft.rift.conquest.CoreLayout;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 只读记录施工外海面两端方块与光照，帮助区分世界数据、光照和透明网格问题。 */
final class ConquestSurfaceProbe {
    private static volatile List<Sample> samples = List.of();

    private ConquestSurfaceProbe() {}

    static void capture(ServerPlayer player, CoreLayout layout) {
        var level = player.serverLevel();
        if (!level.dimensionType().hasSkyLight()) { samples = List.of(); return; }
        var bounds = layout.bounds();
        var result = new ArrayList<Sample>();
        int y = level.getSeaLevel() - 1;
        for (int x = (int) bounds.minX - 16; x < bounds.maxX + 16; x++) {
            for (int z = (int) bounds.minZ - 16; z < bounds.maxZ + 16; z++) {
                BlockPos pos = new BlockPos(x, y, z);
                if (bounds.contains(x + .5, y + .5, z + .5) || !level.getFluidState(pos).is(FluidTags.WATER)) continue;
                result.add(new Sample(pos, level.getBlockState(pos), level.getBrightness(LightLayer.SKY, pos),
                        level.getBrightness(LightLayer.SKY, pos.above())));
            }
        }
        samples = List.copyOf(result);
    }

    static void write(Minecraft mc) throws IOException {
        if (samples.isEmpty()) return;
        var rows = new ArrayList<Object>();
        int blockMismatch = 0, lightMismatch = 0, dark = 0;
        for (Sample sample : samples) {
            var pos = sample.pos;
            var actual = mc.level.getBlockState(pos);
            int light = mc.level.getBrightness(LightLayer.SKY, pos);
            int above = mc.level.getBrightness(LightLayer.SKY, pos.above());
            if (!actual.equals(sample.state)) blockMismatch++;
            if (light != sample.sky || above != sample.aboveSky) lightMismatch++;
            if (light < 10) dark++;
            rows.add(List.of(pos.getX(), pos.getY(), pos.getZ(), sample.state.toString(), actual.toString(),
                    sample.sky, light, sample.aboveSky, above));
        }
        var data = new LinkedHashMap<String, Object>();
        data.put("scope", "S1 外围一圈区块的自然海面，只读诊断；不单独判定视觉通过");
        data.put("camera", mc.gameRenderer.getMainCamera().getPosition().toString());
        data.put("yaw", mc.player.getYRot()); data.put("pitch", mc.player.getXRot());
        data.put("blocks_different", blockMismatch); data.put("light_different", lightMismatch);
        data.put("dark_water_samples", dark);
        data.put("columns", List.of("x", "y", "z", "server_block", "client_block", "server_sky", "client_sky", "server_above_sky", "client_above_sky"));
        data.put("samples", rows);
        var path = mc.gameDirectory.toPath().resolve("validation/invasion-surface-s1.json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(data), StandardCharsets.UTF_8);
    }

    private record Sample(BlockPos pos, BlockState state, int sky, int aboveSky) {}
}
