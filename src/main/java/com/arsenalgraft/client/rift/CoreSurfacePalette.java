package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.Set;

/** 巨构专用表面与非对称活体化映射：与原版 MC 16px 像素密度完全融合，并彻底打破血肉核心的机械对称感。 */
final class CoreSurfacePalette {
    private static final ResourceLocation BIO_MEMBRANE_WEB =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/vfx/bio_membrane_web.png");
    private static final ResourceLocation MAGIC_FACET =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/glowing_facet.png");
    private static final ResourceLocation BIO_TENDON =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/dark_tendon.png");
    private static final ResourceLocation BIO_ARTERIAL =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/arterial_wall.png");

    // 血肉核心 12 冠顶方位的确定性非对称畸变表（0=肿胀巨瘤, 1=崩裂断骨, 2=萎缩低垂, 3=歪斜长囊）
    private static final int[] CROWN_MUTATION = {0, 1, 2, 3, 0, 1, 2, 3, 0, 1, 2, 3};
    private static final float[] RIB_Y_SHIFT = {0.22F, -0.34F, -0.18F, 0.30F, 0.14F, -0.42F, -0.12F, 0.28F, 0.26F, -0.30F, -0.22F, 0.16F};
    private static final float[] RIB_SCALE = {1.12F, 0.84F, 0.92F, 1.15F, 1.08F, 0.78F, 0.95F, 1.10F, 1.14F, 0.86F, 0.90F, 1.04F};
    private static final float[] RIB_LEAN = {2.5F, -4.5F, 2.0F, -3.0F, 3.0F, -5.0F, 1.5F, -2.5F, 3.0F, -4.0F, 2.0F, -2.0F};

    private CoreSurfacePalette() {}

    static RiftCorePartTemplate.Part apply(RiftRitualRoute.VisualSide side, RiftCorePartTemplate.Part p,
                                           boolean authoredTexture) {
        String surface = switch (p.material()) {
            case "bio_tissue" -> "living_membrane";
            case "bio_vein" -> "arterial_wall";
            case "bio_dark" -> "dark_tendon";
            case "bio_green", "sickly" -> "ichor";
            case "bone" -> "aged_bone";
            case "iron" -> "cast_alloy";
            case "steel" -> "machined_steel";
            case "iron_dark", "shadow" -> "dark_alloy";
            case "brass", "gold" -> "aged_brass";
            case "copper" -> "pressure_copper";
            case "heat", "danger" -> p.fullBright() ? "pressure_light" : "thermal_emitter";
            case "arcane_dark" -> "ritual_stone";
            case "arcane_plate", "arcane_lit" -> "ritual_inlay";
            default -> null;
        };

        boolean replace = surface != null && !authoredTexture;
        ResourceLocation texture = replace
                ? ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/" + surface + ".png")
                : p.texture();
        int color = replace ? (p.color() & 0xFF000000) | 0x00FFFFFF : p.color();
        boolean fullBright = p.fullBright();
        Set<String> tags = p.tags();

        float x = p.x(), y = p.y(), z = p.z();
        float sx = p.sx(), sy = p.sy(), sz = p.sz();
        float pitch = p.pitch(), yaw = p.yaw(), roll = p.roll();

        if (authoredTexture && "arsenalgraft".equals(texture.getNamespace())) {
            color = (p.color() & 0xFF000000) | 0x00FFFFFF;
            String path = texture.getPath();
            if (path.endsWith("pylon_rune_slot.png") || path.endsWith("vessel_arch_runes.png")
                    || path.endsWith("ring_segment_runes.png") || path.endsWith("dynamic_state_layer.png")
                    || path.endsWith("glowing_facet.png") || path.endsWith("floating_page_runes.png")) {
                fullBright = true;
            }
            if (path.endsWith("floating_page_runes.png")) {
                color = 0xE2EEE2D4;
            }
        }

        if (side == RiftRitualRoute.VisualSide.MECHANICAL) {
            // 原版深板岩锻铁 + 机械动力暖黄铜 + 氧化铜色板；隐藏原小型仪式祭坛专属的地面碎裂贴地片与浮空低位热缝（巨构悬空 12 格后会悬在半空）
            if (p.group().equals("world anchor talons and cracked ground")
                    || (p.group().equals("fractured rift pressure bed") && !p.hasTag("middle"))
                    || (p.group().equals("directional extraction flow slits") && p.material().equals("heat"))) {
                color = 0x00FFFFFF;
            } else if (p.group().equals("rift chamber edge glow")) {
                texture = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/thermal_emitter.png");
                color = 0xFFFFAE42;
                fullBright = true;
            } else if (p.material().equals("heat") || p.material().equals("danger")) {
                fullBright = true;
                color = 0xFFF09E3E;
            } else if (p.material().equals("shadow")) {
                color = dim(color, 0.32F);
            } else if (p.material().equals("steel")) {
                color = 0xFFDCD8D2;
            } else if (p.material().equals("iron")) {
                color = 0xFFC8C4BE;
            } else if (p.material().equals("iron_dark")) {
                color = 0xFFB8B6B4;
            } else if (p.material().equals("brass") || p.material().equals("gold")) {
                color = 0xFFF2E2BE;
            }
        } else if (side == RiftRitualRoute.VisualSide.MAGIC) {
            if (p.group().equals("floating page rune surface")
                    || p.group().equals("floating page torn edge tabs")
                    || p.group().equals("floating page stone corner clamps")
                    || p.group().equals("floating page violet backlight")
                    || p.group().equals("floating page orbit chips")) {
                color = 0x00FFFFFF;
            } else if (p.group().equals("rune slot amber guide lines")) {
                color = 0xFFFFBC4A;
                fullBright = true;
            } else if (p.group().equals("glowing rune aura panel")) {
                color = 0xB8FFA838;
                fullBright = true;
            } else if (p.material().equals("glass")) {
                texture = MAGIC_FACET;
                color = 0xDC9CE8FF;
                fullBright = true;
            } else if (p.material().equals("iron_dark") && !authoredTexture) {
                texture = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/ritual_stone.png");
                color = 0xFFDDD6F2;
            } else if (p.material().equals("steel") && !authoredTexture) {
                texture = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/ritual_inlay.png");
                color = 0xFFD6CFF2;
            } else if (p.material().equals("rune_white") && !authoredTexture) {
                texture = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/ritual_inlay.png");
                color = fullBright ? 0xFFEAF2FF : 0xFFD0C9EE;
            } else if (p.material().equals("arcane_dark") && !authoredTexture) {
                color = 0xFFE4DCF6;
            } else if ((p.material().equals("arcane_plate") || p.material().equals("arcane_lit")) && !authoredTexture) {
                color = 0xFFEEE8FF;
            } else if (p.fullBright() && p.hasTag("outer") && !authoredTexture) {
                color = dim(color, 0.88F);
            }
        } else if (side == RiftRitualRoute.VisualSide.FLESH) {
            double deg = Math.toDegrees(Math.atan2(z, x));
            // 12 根冠骨位于 15°+k*30°，扇区切线必须落在两骨正中 0°/30°/60°（+360.0 而非 +375.0），确保同肋骨/茎/萼/囊永不跨界拆散！
            int sector = ((int) Math.floor((deg + 360.0) / 30.0)) % 12;
            int mut = CROWN_MUTATION[sector];
            // 严格仅按方位 sector 哈希，保证同一肢体/触须/口器的所有部件联动不脱节！
            float sectorHash = organicHash(sector * 31 + 17);

            boolean isCrownSpore = p.group().equals("spore crown fluid")
                    || p.group().equals("spore crown calyx")
                    || p.group().equals("spore crown rim")
                    || p.group().equals("spore stem cartilage")
                    || (p.group().equals("rib crown and spore nodes") && !p.material().equals("bone"));

            if (p.group().equals("rooted lower membrane")) {
                // 隐藏原小型仪式祭坛的平底方形铺地膜，巨构仰视下改由非对称垂挂血肉底腹与粗根呈现
                color = 0x00FFFFFF;
            } else if (p.hasTag("membrane")) {
                // 撕裂 4 处非对称冠膜缺口，彻底消除“12 面圆灯罩”对称僵硬感！
                if (sector == 1 || sector == 5 || sector == 8 || sector == 10) {
                    color = 0x00FFFFFF;
                } else {
                    texture = BIO_MEMBRANE_WEB;
                    color = 0xDAD4C4BE;
                    fullBright = false;
                    sy *= (0.86F + sectorHash * 0.28F);
                    y += sy * (sectorHash - 0.5F) * 0.14F;
                }
            } else if (isCrownSpore) {
                // 彻底击碎 12 颗等高棒棒糖圆环（包含 default.json 原生方块孢子节点，零漂浮方块！）
                if (mut == 1) {
                    color = 0x00FFFFFF;
                } else {
                    boolean isFluid = p.group().equals("spore crown fluid")
                            || p.material().equals("sickly") || p.material().equals("bio_green");
                    if (p.group().equals("spore stem cartilage")) {
                        texture = BIO_TENDON;
                        color = 0xFFB8A0A4;
                    } else if (isFluid) {
                        color = 0xFFE2A886;
                        fullBright = false;
                        HashSet<String> up = new HashSet<>(tags);
                        up.add("ellipsoid");
                        up.add("bioluminescent");
                        up.add("secondary_glow");
                        tags = Set.copyOf(up);
                    }
                    boolean isStem = p.group().equals("spore stem cartilage");
                    if (!isStem) {
                        // 原地锚定缩放（不做各组件独立 Y 偏移，保证囊体/花萼/唇环与茎干 100% 严丝合缝，零悬浮脱节！）
                        if (mut == 0) {
                            sx *= 1.38F;
                            sy *= 1.46F;
                            sz *= 1.24F;
                            roll += 14.0F * (sector % 2 == 0 ? 1.0F : -1.0F);
                        } else if (mut == 2) {
                            sx *= 0.62F;
                            sy *= 0.64F;
                            sz *= 0.62F;
                        } else {
                            sx *= 0.86F;
                            sy *= 1.26F;
                            sz *= 0.90F;
                            pitch += 10.0F;
                            roll -= 12.0F;
                        }
                    }
                }
            } else if (p.group().equals("rib crown and spore nodes")) {
                // 12 根骨肋高低错落、粗细与倾角各异，3 根断骨显露参差狰狞尖牙轮廓
                float baseSy = sy;
                sy *= RIB_SCALE[sector];
                y += baseSy * (RIB_Y_SHIFT[sector] * 0.42F);
                pitch += RIB_LEAN[sector];
                roll += RIB_LEAN[(sector + 5) % 12] * 0.70F;
                color = 0xFFE8E0CE;
            } else if (p.group().equals("capillary root hairs") || p.group().equals("fine scar stitch")) {
                if (Math.min(sx, Math.min(sy, sz)) < 0.42F || p.group().equals("fine scar stitch")) {
                    color = 0x00FFFFFF;
                } else {
                    texture = BIO_TENDON;
                    color = 0xFF907478;
                }
            } else if (p.group().equals("asymmetric root bed") || p.group().equals("hanging nerve tendons")) {
                texture = BIO_TENDON;
                color = 0xFF987A7E;
            } else if (p.group().startsWith("sensory")) {
                // 同一扇区的触须茎干、神经节与顶端发光球严格同步显隐与缩放，绝不脱节！
                if (sector == 2 || sector == 6 || sector == 11) {
                    color = 0x00FFFFFF;
                } else {
                    float sMul = 0.82F + sectorHash * 0.36F;
                    sx *= sMul;
                    sy *= sMul;
                    sz *= sMul;
                    if (p.material().equals("sickly") || p.material().equals("bio_green")) {
                        color = 0xFFDC9E80;
                        fullBright = false;
                        HashSet<String> up = new HashSet<>(tags);
                        up.add("ellipsoid");
                        up.add("bioluminescent");
                        up.add("secondary_glow");
                        tags = Set.copyOf(up);
                    }
                }
            } else if (p.group().startsWith("intake ")) {
                // 8 张下口器按方位一致微调大小与开合，告别等分八爪鱼且绝不脱节
                float mMul = 0.84F + sectorHash * 0.32F;
                sx *= mMul;
                sy *= mMul;
                sz *= mMul;
                color = p.material().equals("bio_vein") ? 0xFFC2A8AC : 0xFFD0BCC0;
            } else if (p.material().equals("sickly") || p.material().equals("bio_green")) {
                boolean isPrimaryWindow = p.group().contains("window");
                fullBright = isPrimaryWindow;
                color = isPrimaryWindow ? 0xFFF4C07C : 0xFFDE9E80;
                HashSet<String> upgraded = new HashSet<>(tags);
                if (!p.hasTag("ellipsoid") && !p.hasTag("round_tube")) {
                    upgraded.add("ellipsoid");
                }
                upgraded.add("bioluminescent");
                if (!isPrimaryWindow) {
                    upgraded.add("secondary_glow");
                }
                tags = Set.copyOf(upgraded);
            } else if (p.material().equals("bio_tissue")) {
                color = 0xFFD2C0C2;
            } else if (p.material().equals("bio_vein")) {
                color = 0xFFC4AAAE;
            } else if (p.material().equals("bone")) {
                color = 0xFFE8E0CE;
            }
        }

        return new RiftCorePartTemplate.Part(p.group(), p.material(), color, fullBright, texture,
                x, y, z, sx, sy, sz, pitch, yaw, roll, tags);
    }

    private static float organicHash(int seed) {
        int h = seed * 0x45d9f3b;
        h = ((h >>> 16) ^ h) * 0x45d9f3b;
        h = (h >>> 16) ^ h;
        return (h & 0xFFFF) / 65535.0F;
    }

    private static int dim(int color, float amount) {
        return (color & 0xFF000000) | Math.round(((color >> 16) & 255) * amount) << 16
                | Math.round(((color >> 8) & 255) * amount) << 8 | Math.round((color & 255) * amount);
    }
}
