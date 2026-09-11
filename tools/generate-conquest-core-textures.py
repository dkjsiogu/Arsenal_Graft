#!/usr/bin/env python3
"""生成巨型镇守模型的低噪声像素材质，避免原版方块边框随模型密铺。"""

from pathlib import Path
import math
import random

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "src/main/resources/assets/arsenalgraft/textures/rift_core/conquest"


def texture(name, base, style, seed):
    """按固定种子生成可平铺材质。

    Args:
        name: 不含扩展名的资源名。
        base: 材质主色 RGB。
        style: 组织、金属或石质表面。
        seed: 保证资源可复现的固定种子。
    """
    rng = random.Random(seed)
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            noise = rng.randrange(-5, 6)
            if style == "muscle":
                fiber = math.sin((x + math.sin(y * math.pi / 16) * 1.5) * math.pi / 4)
                detail = fiber * 10 + noise
                color = (base[0] + detail, base[1] + detail * .6, base[2] + detail * .65)
            elif style == "vessel":
                detail = noise + math.sin(y * math.pi / 8) * 5 + math.cos(x * math.pi / 16) * 7
                color = tuple(channel + detail for channel in base)
            elif style == "bone":
                detail = noise + (7 if x % 9 in (2, 3) else -2)
                color = tuple(channel + detail for channel in base)
            elif style == "metal":
                detail = noise * .45 + (3 if y % 8 == 0 else 0)
                color = tuple(channel + detail for channel in base)
            elif style == "thermal":
                seam = (x // 5 + x // 11) % 5
                if y in (7 + seam, 24 - seam):
                    color = (182 + noise * 2, 76 + noise, 28 + noise)
                else:
                    color = tuple(channel + noise for channel in base)
            else:
                detail = noise * .65 + math.sin((x + y) * math.pi / 8) * 2
                color = tuple(channel + detail for channel in base)
            image.putpixel((x, y), tuple(max(0, min(255, round(v))) for v in color) + (255,))
    image.save(TARGET / f"{name}.png")


def main():
    """写入发行资源；不修改原模型或原有模块纹理。"""
    TARGET.mkdir(parents=True, exist_ok=True)
    materials = [
        ("living_membrane", (126, 53, 65), "muscle"),
        ("arterial_wall", (91, 28, 42), "vessel"),
        ("dark_tendon", (53, 26, 37), "vessel"),
        ("aged_bone", (194, 178, 147), "bone"),
        ("ichor", (149, 183, 73), "stone"),
        ("cast_alloy", (87, 97, 104), "metal"),
        ("machined_steel", (139, 151, 157), "metal"),
        ("dark_alloy", (44, 52, 62), "metal"),
        ("aged_brass", (161, 125, 64), "metal"),
        ("pressure_copper", (151, 88, 54), "metal"),
        ("thermal_emitter", (55, 34, 29), "thermal"),
        ("pressure_light", (251, 157, 76), "metal"),
        ("ritual_stone", (66, 57, 86), "stone"),
        ("ritual_inlay", (92, 74, 132), "stone"),
    ]
    for seed, (name, base, style) in enumerate(materials, 731):
        texture(name, base, style, seed)
    print(f"generated {len(materials)} textures in {TARGET.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
