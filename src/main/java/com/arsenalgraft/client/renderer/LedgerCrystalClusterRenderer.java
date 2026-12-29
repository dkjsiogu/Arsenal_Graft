package com.arsenalgraft.client.renderer;

import com.arsenalgraft.block.ClinicalSurgicalTableBlockEntity;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/** 账本余额的物理空间映射：在临床手术台与巨构核心旁程序化渲染随储量阶梯生长的能量晶簇阵列。 */
@OnlyIn(Dist.CLIENT)
public class LedgerCrystalClusterRenderer implements BlockEntityRenderer<ClinicalSurgicalTableBlockEntity> {

    public record ClusterMetrics(int tier, int crystalCount, float maxHeight, float pulseFrequency) {}

    public LedgerCrystalClusterRenderer(BlockEntityRendererProvider.Context context) {}

    public static long totalLedgerStock(CompoundTag snapshot) {
        if (snapshot == null || !snapshot.contains("Stock")) return 0L;
        CompoundTag stock = snapshot.getCompound("Stock");
        long total = 0L;
        for (String key : stock.getAllKeys()) {
            long value = Math.max(0L, stock.getLong(key));
            total = total > Long.MAX_VALUE - value ? Long.MAX_VALUE : total + value;
        }
        return total;
    }

    public static ClusterMetrics clusterMetrics(long totalStock) {
        if (totalStock <= 0L) return new ClusterMetrics(0, 0, 0.0F, 0.0F);
        if (totalStock < 1_000L) return new ClusterMetrics(1, 3, 0.45F, 0.05F);
        if (totalStock < 50_000L) return new ClusterMetrics(2, 5, 0.72F, 0.09F);
        if (totalStock < 1_000_000L) return new ClusterMetrics(3, 8, 1.05F, 0.13F);
        return new ClusterMetrics(4, 12, 1.45F, 0.18F);
    }

    @Override
    public void render(ClinicalSurgicalTableBlockEntity entity, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        long stock = totalLedgerStock(ClientConquestState.snapshot());
        float time = (entity.getLevel() == null ? 0L : entity.getLevel().getGameTime()) + partialTick;
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.80F, 0.5F);
        renderCluster(poseStack, buffer, time, stock, 0.68F);
        poseStack.popPose();
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(ClinicalSurgicalTableBlockEntity blockEntity) {
        return net.minecraft.world.phys.AABB.ofSize(
                net.minecraft.world.phys.Vec3.atCenterOf(blockEntity.getBlockPos()), 4.0D, 4.0D, 4.0D);
    }

    public static void renderCluster(PoseStack poseStack, MultiBufferSource buffer,
                                     float time, long totalStock, float orbitRadius) {
        ClusterMetrics metrics = clusterMetrics(totalStock);
        if (metrics.crystalCount() <= 0) {
            // A new survival table is still an active engineering station. Keep
            // this deliberately quiet so an empty ledger does not look broken.
            Matrix4f calibration = poseStack.last().pose();
            VertexConsumer ring = buffer.getBuffer(RenderType.lightning());
            EnergyVfxPrimitives.GlowColor copper = EnergyVfxPrimitives.rgb(0.90F, 0.56F, 0.25F);
            float pulse = 0.34F + 0.12F * Mth.sin(time * 0.08F);
            for (int i = 0; i < 8; i++) {
                float a = i * Mth.TWO_PI / 8.0F + time * 0.01F;
                float x0 = Mth.cos(a) * 0.34F, z0 = Mth.sin(a) * 0.34F;
                float x1 = Mth.cos(a + Mth.TWO_PI / 8.0F) * 0.34F;
                float z1 = Mth.sin(a + Mth.TWO_PI / 8.0F) * 0.34F;
                EnergyVfxPrimitives.flatSegment(calibration, ring, x0, 0.02F, z0, x1, 0.02F, z1,
                        copper, pulse, 0.018F);
            }
            for (int i = 0; i < 2; i++) {
                float a = time * 0.025F + i * Mth.PI;
                float x = Mth.cos(a) * 0.26F, z = Mth.sin(a) * 0.26F;
                EnergyVfxPrimitives.spark(calibration, ring, x, 0.10F + i * 0.05F, z,
                        copper, 0.45F, 0.045F);
            }
            return;
        }

        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        EnergyVfxPrimitives.GlowColor coreGlow = metrics.tier() >= 3
                ? EnergyVfxPrimitives.rgb(0.76F, 0.61F, 1.0F)
                : metrics.tier() == 2
                ? EnergyVfxPrimitives.rgb(0.36F, 0.90F, 0.96F)
                : EnergyVfxPrimitives.rgb(0.90F, 0.56F, 0.25F);
        EnergyVfxPrimitives.GlowColor accentGlow = metrics.tier() >= 3
                ? EnergyVfxPrimitives.rgb(0.90F, 0.76F, 0.35F)
                : coreGlow;

        int count = metrics.crystalCount();
        for (int i = 0; i < count; i++) {
            float angle = (i / (float) count) * Mth.TWO_PI + time * metrics.pulseFrequency() * 0.25F;
            float ring = orbitRadius * (0.78F + 0.22F * ((i % 2 == 0) ? 1.0F : 0.75F));
            float x = Mth.cos(angle) * ring;
            float z = Mth.sin(angle) * ring;
            float pulse = 0.65F + 0.35F * Mth.sin(time * metrics.pulseFrequency() + i * 1.3F);
            float height = metrics.maxHeight() * (0.55F + 0.45F * ((i % 3) / 2.0F)) * (0.85F + 0.15F * pulse);
            float baseY = 0.08F + 0.06F * Mth.sin(time * metrics.pulseFrequency() * 0.8F + i);
            float width = 0.032F + metrics.tier() * 0.008F;

            EnergyVfxPrimitives.GlowColor glow = (metrics.tier() >= 3 && i % 3 == 0) ? accentGlow : coreGlow;
            EnergyVfxPrimitives.flatSegment(matrix, consumer, x, baseY, z, x, baseY + height, z,
                    glow, 0.75F * pulse, width);
            EnergyVfxPrimitives.spark(matrix, consumer, x, baseY + height, z,
                    glow, 0.85F * pulse, width * 2.1F);
        }
    }
}
