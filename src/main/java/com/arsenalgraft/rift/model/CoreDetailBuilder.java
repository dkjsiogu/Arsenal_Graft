package com.arsenalgraft.rift.model;

import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;

/** 在原模型坐标系中连接具体构件，写入时一次性使用与主体相同的等比变换。 */
final class CoreDetailBuilder {
    private final List<CoreModelAsset.Part> parts;
    private final float scale, dx, dy, dz;
    private final boolean modular;

    CoreDetailBuilder(List<CoreModelAsset.Part> parts, float scale, float dx, float dy, float dz, boolean modular) {
        this.parts = parts;
        this.scale = scale; this.dx = dx; this.dy = dy; this.dz = dz;
        this.modular = modular;
    }

    void box(String group, String material, Vec3 at, double sx, double sy, double sz, double yaw) {
        add(group, material, Set.of("added_structure"), false, at, sx, sy, sz, 0, yaw, 0);
    }

    void organ(String group, String material, Vec3 at, double sx, double sy, double sz, double yaw) {
        add(group, material, Set.of("added_structure", "ellipsoid"), false, at, sx, sy, sz, 0, yaw, 0);
    }

    void membrane(Vec3 at, double width, double height, double yaw) {
        add("crown stretched membrane", "bio_tissue", Set.of("added_structure", "membrane"), false,
                at, width, height, .12, 0, yaw, 0);
    }

    void tube(String group, String material, Vec3 a, Vec3 b, double diameter) {
        tube(group, material, a, b, diameter, false);
    }

    void tube(String group, String material, Vec3 a, Vec3 b, double diameter, boolean detail) {
        Vec3 delta = b.subtract(a);
        double length = delta.length();
        add(group, material, Set.of(detail ? "added_detail" : "added_structure", "round_tube"), false, a.add(b).scale(.5),
                diameter, length, diameter, Math.toDegrees(Math.acos(delta.y / length)),
                Math.toDegrees(Math.atan2(delta.x, delta.z)), 0);
    }

    void path(String group, String material, double width, Vec3... points) {
        for (int i = 1; i < points.length; i++) tube(group, material, points[i - 1], points[i], width);
        for (Vec3 point : points) organ(group + " joint", material, point, width, width, width, 0);
    }

    void luminousOrgan(String group, Vec3 at, double sx, double sy, double sz, double yaw, boolean secondary) {
        Set<String> tags = secondary ? Set.of("added_structure", "ellipsoid", "bioluminescent", "secondary_glow")
                : Set.of("added_detail", "ellipsoid", "bioluminescent");
        add(group, "sickly", tags, true, at, sx, sy, sz, 0, yaw, 0);
    }

    void glow(String group, String material, Vec3 at, double sx, double sy, double sz, double yaw) {
        add(group, material, Set.of("added_detail"), true, at, sx, sy, sz, 0, yaw, 0);
    }

    private void add(String group, String material, Set<String> tags, boolean glow, Vec3 at,
                     double sx, double sy, double sz, double pitch, double yaw, double roll) {
        parts.add(new CoreModelAsset.Part(group, material, null, tags, glow, modular,
                (float) at.x, (float) at.y, (float) at.z, (float) sx, (float) sy, (float) sz,
                (float) pitch, (float) yaw, (float) roll).transform(scale, dx, dy, dz));
    }

    static Vec3 radial(double radius, double y, double degrees) {
        double angle = Math.toRadians(degrees);
        return new Vec3(-Math.sin(angle) * radius, y, Math.cos(angle) * radius);
    }
}
