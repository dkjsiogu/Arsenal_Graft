package com.arsenalgraft.rift.model;

import net.minecraft.world.phys.Vec3;

import static com.arsenalgraft.rift.model.CoreDetailBuilder.radial;

/** 主囊、口器和骨冠沿原模型节点连接，绿色组织只露在器官开口。 */
final class FleshCoreDetails {
    private FleshCoreDetails() {}

    static void build(CoreDetailBuilder b) {
        var ribs = CoreModelAsset.original(com.arsenalgraft.rift.RiftRitualRoute.FLESH).stream()
                .filter(p -> p.group().equals("rib crown and spore nodes") && p.material().equals("bone")).toList();
        // 分瓣包膜留出纵向间隙，原来的液囊与搏动层仍能透出。
        for (int i = 0; i < 10; i++) {
            double angle = 10 + i * 36;
            b.organ("graft sac living membrane", "bio_tissue", radial(1.13, 3.87 + (i % 3 - 1) * .11, angle),
                    .82, 3.86, .83 + (i % 3 - 1) * .08, -angle);
            b.path("graft sac longitudinal artery", "bio_vein", .13,
                    radial(1.15, 2.2, angle + 9), radial(1.46, 3.45, angle + 9),
                    radial(1.35, 4.95, angle + 5), radial(1.05, 5.64, angle));
            b.organ("lower muscular lobe", "bio_tissue", radial(.83, 1.26, angle), 1.02, 2.25, 1.16, -angle);
        }
        for (int i = 0; i < 4; i++) {
            double angle = 10 + i * 90;
            b.organ("graft fluid window rim", "bio_dark", radial(1.53, 3.80, angle), .38, 2.05, .18, -angle);
            b.luminousOrgan("pulsing graft fluid window", radial(1.63, 3.80, angle), .19, 1.72, .09, -angle, false);
        }
        for (int i = 0; i < 16; i++) {
            double angle = i * 22.5;
            b.tube("graft sac basal tendon", "bio_dark", radial(1.30, 2.12, angle), radial(1.30, 2.12, angle + 22.5), .22);
            b.tube("crown throat muscle", "bio_tissue", radial(1.47, 5.42, angle), radial(1.47, 5.42, angle + 22.5), .36);
        }

        for (int i = 0; i < 8; i++) {
            double angle = 22.5 + i * 45;
            b.path("intake muscle trunk", "bio_tissue", .50,
                    radial(1.00, 1.05, angle), radial(2.22, 1.03, angle - 4),
                    radial(3.50, 1.72, angle), radial(4.25, 2.23, angle));
            b.path("intake blood return", "bio_vein", .16,
                    radial(1.10, 1.46, angle + 7), radial(2.65, 1.46, angle + 4), radial(4.13, 2.65, angle));
            b.organ("intake fleshy jaw", "bio_tissue", radial(4.22, 2.20, angle), 1.12, 1.18, .48, -angle);
            b.organ("intake lower gum", "bio_vein", radial(4.42, 1.90, angle), .82, .30, .38, -angle);
            b.organ("intake upper gum", "bio_tissue", radial(4.46, 2.99, angle), 1.09, .28, .40, -angle);
            for (int side : new int[]{-1, 1}) {
                b.path("intake lip attachment", "bio_vein", .13,
                        radial(4.27, 2.22, angle + side * 6), radial(4.43, 2.62, angle + side * 6),
                        radial(4.46, 2.97, angle + side * 4));
            }
            b.path("root bed vascular loop", "bio_dark", .24,
                    radial(3.20, .71, angle), radial(3.58, .84, angle + 22.5), radial(3.20, .71, angle + 45));
        }

        for (int i = 0; i < 12; i++) {
            double angle = 15 + i * 30;
            Vec3 lower = ribEnd(ribs.get(i), -.5f), upper = ribEnd(ribs.get(i), .5f);
            Vec3 nextLower = ribEnd(ribs.get((i + 1) % 12), -.5f), nextUpper = ribEnd(ribs.get((i + 1) % 12), .5f);
            Vec3 webA = lower.lerp(upper, .72), webB = nextLower.lerp(nextUpper, .72);
            Vec3 across = webB.subtract(webA);
            double webYaw = Math.toDegrees(Math.atan2(-across.z, across.x));
            Vec3 webCenter = webA.add(webB).scale(.5).add(0, -1.05, 0);
            b.membrane(webCenter, Math.hypot(across.x, across.z) * 1.025, 2.10, webYaw);
            b.tube("crown membrane lower tendon", "bio_vein", webCenter.add(0, -1.04, 0),
                    lower.add(nextLower).scale(.5), .13);
            // 直接连接原冠骨的旋转后端点，不以名义半径猜测接缝。
            b.path("crown muscular buttress", "bio_tissue", .35,
                    radial(1.30, 4.82, angle), radial(2.10, 5.02, angle),
                    radial(2.84, 5.24, angle), lower);
            b.path("crown rib root", "bone", .20,
                    radial(1.56, 5.18, angle), radial(2.46, 5.39, angle), lower);
            b.path("crown periosteal vessel", "bio_vein", .105,
                    radial(2.75, 5.31, angle + 1), lower.add(0, .08, .05),
                    lower.lerp(upper, .53).add(.04, 0, .04), upper);
            b.tube("spore stem cartilage", "bone", upper, radial(4.18, 8.75, angle), .13);
            b.organ("spore crown calyx", "bio_tissue", radial(4.18, 8.66, angle), .62, .43, .62, -angle);
            b.organ("spore crown rim", "bio_dark", radial(4.18, 8.80, angle), .50, .12, .50, -angle);
            b.luminousOrgan("spore crown fluid", radial(4.18, 8.84, angle), .80, .65, .80, -angle, true);
            b.path("inner spore stem", "bio_vein", .10,
                    radial(3.64, 7.35, angle), radial(3.32, 7.47, angle), radial(3.24, 7.70, angle));
            b.path("hanging nerve attachment", "bio_dark", .14,
                    radial(2.48, 5.64, angle), radial(2.72, 6.06, angle), radial(2.95, 6.91, angle), radial(3.49, 6.10, angle));
        }

        for (int i = 0; i < 10; i++) {
            double angle = 13 + i * 36;
            b.path("sensory stalk", "bio_tissue", .16,
                    radial(2.78, 1.0, angle), radial(3.70, 2.45, angle), radial(4.00, 3.42, angle));
            b.organ("sensory ganglion socket", "bio_vein", radial(3.98, 3.38, angle), .43, .46, .31, -angle);
            b.tube("sensory luminous stalk sheath", "bio_dark", radial(4.10, 3.49, angle), radial(4.16, 3.73, angle), .10);
        }

        // 两条不对称的粗脉跨越纵向包膜，打破整齐花盆感，端点嵌进现有组织。
        b.path("dominant graft artery", "bio_vein", .23,
                new Vec3(-.85, 2.18, .79), new Vec3(-1.19, 3.09, 1.00),
                new Vec3(-.93, 4.22, 1.14), new Vec3(-.26, 5.37, 1.43));
        b.path("rear graft artery", "bio_vein", .18,
                new Vec3(.62, 2.10, -1.00), new Vec3(1.13, 3.04, -.87),
                new Vec3(.88, 4.59, -1.10), new Vec3(.32, 5.40, -1.39));
    }

    private static Vec3 ribEnd(CoreModelAsset.Part rib, float fraction) {
        var offset = new org.joml.Vector3f(0, rib.sy() * fraction, 0);
        new org.joml.Matrix3f().rotationYXZ((float) Math.toRadians(rib.yaw()),
                (float) Math.toRadians(rib.pitch()), (float) Math.toRadians(rib.roll())).transform(offset);
        return new Vec3(rib.x() + offset.x, rib.y() + offset.y, rib.z() + offset.z);
    }
}
