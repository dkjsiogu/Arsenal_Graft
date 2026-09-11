package com.arsenalgraft.rift.model;

import static com.arsenalgraft.rift.model.CoreDetailBuilder.radial;

/** 外环到内环的八组导流拱，与既有八塔及中央容器保持同一仪式秩序。 */
final class MagicCoreDetails {
    private MagicCoreDetails() {}

    static void build(CoreDetailBuilder b) {
        for (int i = 0; i < 8; i++) {
            double angle = 22.5 + i * 45;
            b.path("ritual radial conductor", "arcane_plate", .14,
                    radial(5.18, .24, angle), radial(4.56, .42, angle),
                    radial(4.03, .90, angle), radial(3.25, 1.50, angle));
            for (int side : new int[]{-1, 1}) {
                b.path("ritual conductor inlay", "brass", .045,
                        radial(5.10, .34, angle + side * 1.7), radial(4.54, .52, angle + side * 1.7),
                        radial(4.02, 1.00, angle + side * 1.7), radial(3.28, 1.60, angle + side * 1.7));
            }
            b.box("ritual anchor stone", "arcane_dark", radial(4.59, .25, angle), .50, .45, .78, -angle);
            b.box("ritual anchor cap", "arcane_plate", radial(4.59, .50, angle), .61, .12, .89, -angle);
            b.glow("ritual conductor seal", "magic_echo", radial(4.59, .58, angle), .28, .025, .36, -angle);
            b.box("inner ring joining key", "brass", radial(3.25, 1.47, angle), .24, .44, .16, -angle);
        }
    }
}
