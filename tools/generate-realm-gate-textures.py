#!/usr/bin/env python3
"""生成界门框自己的像素材质：与镇守巨构同一套程序化配方（32×32、固定种子、可复现），
避免门框再去密铺原版方块贴图。

材质锚点取自 `tools/generate-conquest-core-textures.py` 的同一组主色，因此门框与巨构读起来是同一个
世界的同一种材料；这里只多做三件事：铆钉与板材接缝、肋骨与肌腱走向、符带凹槽与刻痕。
"""

from pathlib import Path
import math
import random

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "src/main/resources/assets/arsenalgraft/textures/realm_gate"


def clamp(value):
    """把通道值收进 0-255；噪声会短暂越界。"""
    return max(0, min(255, round(value)))


def put(image, x, y, color):
    """写入一个像素；color 允许 3 或 4 个通道，alpha 一律不透明。"""
    image.putpixel((x % 32, y % 32), tuple(clamp(color[index]) for index in range(3)) + (255,))


def shade(color, factor):
    """整体提亮或压暗，用于棱线、凹槽和端点。"""
    return tuple(channel * factor for channel in color)


def plated_hull():
    """铆接钢板：两块错缝板材 + 四角大铆钉 + 板缘受光、板缝入影。"""
    rng = random.Random(9101)
    base = (150, 162, 168)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-5, 6)
            seam = y in (0, 1, 16, 17) or (x in (0, 1) and y >= 16) or (x in (30, 31) and y < 16)
            if seam:
                put(image, x, y, shade(base, 0.48) + (noise * 0.4,))
            else:
                plate_light = 12 if y in (3, 4, 19, 20) else 0
                put(image, x, y, tuple(channel + noise + plate_light for channel in base))
    for center_x, center_y in ((7, 7), (24, 7), (7, 24), (24, 24)):
        for dx in range(-3, 4):
            for dy in range(-3, 4):
                distance = math.hypot(dx, dy)
                if distance < 1.3:
                    put(image, center_x + dx, center_y + dy, shade(base, 1.34))
                elif distance < 2.4:
                    put(image, center_x + dx, center_y + dy, shade(base, 0.52))
    for x in range(32):
        put(image, x, 2, shade(base, 1.30))
        put(image, x, 29, shade(base, 0.66))
    return image


def piston_body():
    """液压缸身：深合金底 + 两道抛光环带 + 左侧竖向高光。"""
    rng = random.Random(9102)
    base = (44, 52, 62)
    polish = (139, 151, 157)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-3, 4)
            band = 6 <= y <= 9 or 22 <= y <= 25
            if band:
                put(image, x, y, tuple(channel + noise for channel in polish))
            else:
                highlight = 6 if x in (4, 5) else 0
                put(image, x, y, tuple(channel + noise + highlight for channel in base))
    for y in (5, 10, 21, 26):
        for x in range(32):
            put(image, x, y, shade(base, 0.55))
    return image


def rib_bone():
    """骨肋：致密骨面 + 中央髓腔凹槽 + 横向骨纹，端头压暗。"""
    rng = random.Random(9103)
    base = (194, 178, 147)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-6, 7)
            groove = 1.0 - min(1.0, abs(y - 16) / 5.5)
            ridge = 7 if x % 6 == 3 else 0
            color = tuple(channel + noise + ridge - groove * 58 for channel in base)
            put(image, x, y, color)
    for x in range(32):
        put(image, x, 2, shade(base, 1.24))
        put(image, x, 30, shade(base, 0.66))
        put(image, x, 11, shade(base, 1.14))
        put(image, x, 21, shade(base, 0.86))
    for y in range(12, 21):
        put(image, 0, y, shade(base, 0.62))
        put(image, 1, y, shade(base, 0.78))
        put(image, 30, y, shade(base, 0.62))
        put(image, 31, y, shade(base, 0.78))
    return image


def sinew():
    """肌腱：深腱底 + 三股沿纵向走的束带，束带顶受光。"""
    rng = random.Random(9104)
    base = (53, 26, 37)
    cord = (108, 62, 74)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-3, 4)
            waviness = math.sin(y * math.pi / 8) * 1.4
            distance = min(abs(x - (6 + waviness)), abs(x - (16 - waviness)), abs(x - (26 + waviness)))
            if distance < 1.4:
                put(image, x, y, tuple(channel + noise + 22 for channel in cord))
            elif distance < 2.6:
                put(image, x, y, tuple(channel + noise for channel in cord))
            else:
                put(image, x, y, tuple(channel + noise for channel in base))
    return image


def myocardium():
    """心肌膜：肌膜底 + 分支血管网 + 脂肪marbling。"""
    rng = random.Random(9105)
    base = (126, 53, 65)
    vessel = (91, 28, 42)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-6, 7)
            fiber = math.sin(y * math.pi / 5) * 7
            put(image, x, y, tuple(channel + noise + fiber for channel in base))
    trunks = ((16, 0, 16, 31), (16, 14, 6, 31), (16, 14, 27, 31), (6, 22, 0, 31), (27, 8, 31, 1))
    for x0, y0, x1, y1 in trunks:
        steps = max(abs(x1 - x0), abs(y1 - y0)) * 2
        for step in range(steps + 1):
            ratio = step / steps
            for width in (-1, 0, 1):
                px = round(x0 + (x1 - x0) * ratio) + (width if width else 0)
                py = round(y0 + (y1 - y0) * ratio)
                put(image, px, py, tuple(channel + rng.randrange(-3, 4) for channel in vessel))
    return image


def rune_band():
    """符石面板：暗石外框 + 整幅嵌符场 + 三枚棱角刻痕。

    门框上的符石是一块块朝外的小面板、贴图整幅映射上去，所以刻痕必须画满整幅才读得出来——
    早先那版把刻痕挤在中间一条缝里，远看就只是几块紫方块。
    """
    rng = random.Random(9106)
    stone = (66, 57, 86)
    inlay = (104, 84, 148)
    glow = (232, 224, 255)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-5, 6)
            border = x < 3 or x > 28 or y < 3 or y > 28
            if border:
                put(image, x, y, tuple(channel + noise for channel in stone))
            else:
                put(image, x, y, tuple(channel + noise + (7 if (x + y) % 9 == 0 else 0) for channel in inlay))
    for x in range(32):
        put(image, x, 4, shade(stone, 1.30))
        put(image, x, 27, shade(stone, 0.64))
    strokes = (
        ((9, 8), (9, 24)), ((9, 14), (5, 18)), ((9, 14), (13, 18)),
        ((15, 22), (19, 10)), ((19, 10), (23, 22)), ((16, 17), (22, 17)),
        ((26, 13), (29, 16)), ((29, 16), (26, 19)), ((26, 19), (23, 16)), ((23, 16), (26, 13)),
    )
    for (x0, y0), (x1, y1) in strokes:
        steps = max(abs(x1 - x0), abs(y1 - y0))
        for step in range(steps + 1):
            ratio = step / max(1, steps)
            px = round(x0 + (x1 - x0) * ratio)
            py = round(y0 + (y1 - y0) * ratio)
            put(image, px, py, glow)
            put(image, px, py + 1, shade(glow, 0.70))
    for corner in ((6, 6), (25, 6), (6, 25), (25, 25)):
        put(image, corner[0], corner[1], glow)
        put(image, corner[0] + 1, corner[1], shade(glow, 0.72))
    return image


def main():
    """写入发行资源；不动任何既有材质。"""
    TARGET.mkdir(parents=True, exist_ok=True)
    textures = {
        "plated_hull": plated_hull,
        "piston_body": piston_body,
        "rib_bone": rib_bone,
        "sinew": sinew,
        "myocardium": myocardium,
        "rune_band": rune_band,
    }
    for name, builder in textures.items():
        builder().save(TARGET / f"{name}.png")
    print(f"generated {len(textures)} textures in {TARGET.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
