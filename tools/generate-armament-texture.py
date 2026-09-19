#!/usr/bin/env python3
"""生成炮臂、肩舱和导弹共用的细颗粒装甲材质。"""

from pathlib import Path
import random
from PIL import Image, ImageDraw


def main():
    """将确定性的 64×64 RGBA 工业材质写入运行资源。"""
    rng = random.Random(913)
    image = Image.new("RGBA", (64, 64))
    for y in range(64):
        for x in range(64):
            brightness = 208 + rng.randrange(-6, 7)
            image.putpixel((x, y), (brightness, brightness, brightness, 255))
    draw = ImageDraw.Draw(image)
    for y in (0, 32):
        draw.line((0, y, 63, y), fill=(120, 126, 130, 255))
        draw.line((1, y + 1, 62, y + 1), fill=(234, 237, 238, 255))
    for x in (0, 32):
        draw.line((x, 0, x, 63), fill=(144, 148, 151, 255))
    for x in (4, 28, 36, 60):
        for y in (4, 28, 36, 60):
            draw.rectangle((x - 1, y - 1, x + 1, y + 1), fill=(154, 159, 162, 255))
            draw.point((x - 1, y - 1), fill=(241, 243, 245, 255))
    target = Path(__file__).resolve().parents[1] / "src/main/resources/assets/arsenalgraft/textures/entity/armament.png"
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)
    print(target)


if __name__ == "__main__":
    main()
