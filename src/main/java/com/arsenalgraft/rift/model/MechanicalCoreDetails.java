package com.arsenalgraft.rift.model;

import net.minecraft.world.phys.Vec3;

/** 主管沿后支腿和肩轴布置，检修面与冷却器围绕原有夹持裂隙。 */
final class MechanicalCoreDetails {
    private MechanicalCoreDetails() {}

    static void build(CoreDetailBuilder b) {
        for (int side : new int[]{-1, 1}) {
            for (int line = 0; line < 2; line++) {
                double x = side * (3.85 + line * .24), z = 3.82 + line * .16;
                b.path("rear hydraulic main", line == 0 ? "copper" : "iron_dark", line == 0 ? .22 : .15,
                        new Vec3(x, .78, z), new Vec3(x, 3.66, z - .60),
                        new Vec3(side * (4.55 + line * .21), 5.82, 1.12),
                        new Vec3(side * (4.47 + line * .21), 6.87, .88));
                for (double y : new double[]{1.3, 2.6, 3.6}) {
                    b.tube("main pipe flange", "steel", new Vec3(x, y - .08, z - (y - .78) * .208),
                            new Vec3(x, y + .08, z - (y - .78) * .208), .32);
                }
            }
            b.box("hydraulic service bracket", "iron_dark", new Vec3(side * 3.96, 2.45, 3.34), .70, .24, .94, 0);
            b.box("hydraulic service bracket", "steel", new Vec3(side * 4.13, 4.08, 2.67), .64, .20, .98, 0);

            b.path("shoulder pressure supply", "copper", .19,
                    new Vec3(side * 5.08, 3.16, .88), new Vec3(side * 5.34, 4.70, .88),
                    new Vec3(side * 4.97, 6.86, .99), new Vec3(side * 3.05, 7.38, .93));
            for (double y : new double[]{3.45, 4.65, 5.85}) {
                b.box("shoulder pipe clamp", "steel", new Vec3(side * 5.22, y, .94), .62, .12, .22, 0);
            }
            // 肩轴外盖与螺栓使用真正圆截面，远处先读到轴承，再读到紧固件。
            for (int face : new int[]{-1, 1}) {
                double x = side * 4.94, y = 6.86, z = face * .99;
                b.tube("shoulder bearing rim", "steel", new Vec3(x, y, z), new Vec3(x, y, z + face * .18), .88);
                b.tube("shoulder bearing hub", "brass", new Vec3(x, y, z + face * .18), new Vec3(x, y, z + face * .24), .52, true);
                for (int bolt = 0; bolt < 8; bolt++) {
                    double angle = bolt * Math.PI / 4;
                    double bx = x + Math.cos(angle) * .34, by = y + Math.sin(angle) * .34;
                    b.tube("bearing bolts", "iron_dark", new Vec3(bx, by, z + face * .18),
                            new Vec3(bx, by, z + face * .25), .06);
                }
            }

            double x = side * 1.28;
            b.tube("rear cooling accumulator", "iron_dark", new Vec3(x, 6.62, 1.48), new Vec3(x, 7.67, 1.48), .55);
            for (double y : new double[]{6.65, 6.95, 7.25, 7.60}) {
                b.tube("accumulator cooling ribs", "steel", new Vec3(x, y - .045, 1.48), new Vec3(x, y + .045, 1.48), .68);
            }
            b.path("accumulator return elbow", "copper", .15,
                    new Vec3(x, 6.73, 1.48), new Vec3(side * 2.18, 6.73, 1.48), new Vec3(side * 2.18, 6.09, .99));

            for (int face : new int[]{-1, 1}) {
                b.box("governor service recess", "shadow", new Vec3(side * .82, 6.62, face * 1.075), 1.16, .64, .055, 0);
                for (int rib = 0; rib < 5; rib++) {
                    b.box("governor service louvers", "steel", new Vec3(side * .82, 6.39 + rib * .112, face * 1.13),
                            1.03, .045, .13, 0);
                }
                b.glow("pressure indicator", "heat", new Vec3(side * 1.48, 6.64, face * 1.10), .075, .42, .05, 0);
            }
            b.box("lower maintenance cover", "iron_dark", new Vec3(side * 1.77, 3.01, -1.19), 1.05, .52, .12, 0);
            b.box("maintenance latch", "brass", new Vec3(side * 1.77, 3.03, -1.29), .26, .12, .08, 0);
        }

        for (int i = 0; i < 7; i++) {
            double x = -1.80 + i * .60;
            b.box("clamp lower armor ribs", "steel", new Vec3(x, 2.91, .97), .105, .40, .18, 0);
        }
    }
}
