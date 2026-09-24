#!/usr/bin/env python3
"""把截图压成终端可读的彩色字符画 + 区域统计，供美术迭代时"用眼睛看"（无需 GUI）。

用法:
  python3 tools/preview-image.py <图片> [--cols 110] [--rows 44] [--crop x,y,w,h] [--zoom x,y,w,h]
  python3 tools/preview-image.py <图A> <图B> [--cols 110] [--rows 44]

说明:
  * 主图用「色相字母 + 明度字符」两套字符表：低饱和走灰度 ` .:-=+*#%@`，高饱和走色相 `roygcbpm`，
    大写表示亮（V>0.55）。
  * 末尾打印整幅与九宫格的均值 RGB/HSV、主色排行，以及（给两张图时）逐块差异占比与差异包围盒。
"""
import sys
from PIL import Image

GRAY = " .:-=+*#%@"
HUE = "roygcbpm"


def parse(value, default):
    return int(value) if value else default


def cell_char(r, g, b):
    import colorsys
    h, s, v = colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)
    if s < 0.16:
        return GRAY[min(len(GRAY) - 1, int(v * len(GRAY)))]
    idx = int(h * 8 + 0.5) % 8
    ch = HUE[idx]
    return ch.upper() if v > 0.55 else ch


def blocks(img, cols, rows):
    out = []
    w, h = img.size
    for ry in range(rows):
        row = []
        for rx in range(cols):
            box = (int(rx * w / cols), int(ry * h / rows), max(1, int((rx + 1) * w / cols)), max(1, int((ry + 1) * h / rows)))
            part = img.crop(box).convert("RGB")
            px = list(part.getdata())
            n = len(px)
            row.append((sum(p[0] for p in px) // n, sum(p[1] for p in px) // n, sum(p[2] for p in px) // n))
        out.append(row)
    return out


def show(img, cols, rows, label):
    import colorsys
    print(f"--- {label} {img.size[0]}x{img.size[1]} -> {cols}x{rows}")
    grid = blocks(img, cols, rows)
    for row in grid:
        print("".join(cell_char(*c) for c in row))
    flat = list(img.convert("RGB").getdata())
    n = len(flat)
    mean = tuple(sum(p[i] for p in flat) // n for i in range(3))
    h, s, v = colorsys.rgb_to_hsv(mean[0] / 255, mean[1] / 255, mean[2] / 255)
    print(f"均值 rgb={mean} hsv=({h * 360:.0f}°, {s:.2f}, {v:.2f})")
    for name, (x0, y0, x1, y1) in {
        "左上": (0, 0, 0.33, 0.33), "中上": (0.33, 0, 0.66, 0.33), "右上": (0.66, 0, 1, 0.33),
        "左中": (0, 0.33, 0.33, 0.66), "正中": (0.33, 0.33, 0.66, 0.66), "右中": (0.66, 0.33, 1, 0.66),
        "左下": (0, 0.66, 0.33, 1), "中下": (0.33, 0.66, 0.66, 1), "右下": (0.66, 0.66, 1, 1),
    }.items():
        part = img.convert("RGB").crop((int(x0 * img.size[0]), int(y0 * img.size[1]),
                                        int(x1 * img.size[0]), int(y1 * img.size[1])))
        px = list(part.getdata())
        m = tuple(sum(p[i] for p in px) // len(px) for i in range(3))
        print(f"  {name}: rgb={m}")
    quant = {}
    for p in flat[::7]:
        q = (p[0] // 32 * 32, p[1] // 32 * 32, p[2] // 32 * 32)
        quant[q] = quant.get(q, 0) + 1
    top = sorted(quant.items(), key=lambda kv: -kv[1])[:6]
    total = sum(quant.values())
    print("  主色: " + ", ".join(f"#{q[0]:02x}{q[1]:02x}{q[2]:02x} {c * 100 // total}%" for q, c in top))


def compare(a, b, cols, rows):
    ga, gb = blocks(a, cols, rows), blocks(b, cols, rows)
    changed = 0
    minx, miny, maxx, maxy = cols, rows, -1, -1
    lines = []
    for y in range(rows):
        line = []
        for x in range(cols):
            pa, pb = ga[y][x], gb[y][x]
            d = max(abs(pa[i] - pb[i]) for i in range(3))
            if d > 24:
                changed += 1
                minx, miny = min(minx, x), min(miny, y)
                maxx, maxy = max(maxx, x), max(maxy, y)
                line.append("X")
            else:
                line.append(".")
        lines.append("".join(line))
    print(f"--- 差异图（{cols}x{rows}，X=像素差>24）：{changed}/{cols * rows} = {changed * 100.0 / (cols * rows):.1f}%")
    if maxx >= 0:
        print(f"    差异包围盒: 列 {minx}..{maxx}、行 {miny}..{maxy}")
    for line in lines:
        print(line)


def main():
    args = [a for a in sys.argv[1:]]
    cols, rows = 110, 44
    crop = zoom = None
    paths = []
    i = 0
    while i < len(args):
        if args[i] == "--cols":
            cols = parse(args[i + 1], cols); i += 2
        elif args[i] == "--rows":
            rows = parse(args[i + 1], rows); i += 2
        elif args[i] == "--crop":
            crop = [int(v) for v in args[i + 1].split(",")]; i += 2
        elif args[i] == "--zoom":
            zoom = [int(v) for v in args[i + 1].split(",")]; i += 2
        else:
            paths.append(args[i]); i += 1
    if not paths:
        print(__doc__); return 1
    images = [Image.open(p) for p in paths]
    for path, img in zip(paths, images):
        region = zoom or crop
        view = img.crop((region[0], region[1], region[0] + region[2], region[1] + region[3])) if region else img
        show(view, cols, rows, path + (" [crop]" if region else ""))
    if len(images) == 2:
        compare(images[0].convert("RGB"), images[1].convert("RGB"), min(cols, 80), min(rows, 32))
    return 0


if __name__ == "__main__":
    sys.exit(main())

# --- 追加：调色板量化预览（--quant N），把画面压成 N 个主色的字符图，便于判断配色构成 ---
def quant_view(path, cols, rows, colors, region=None):
    img = Image.open(path).convert("RGB")
    if region:
        img = img.crop((region[0], region[1], region[0] + region[2], region[1] + region[3]))
    small = img.resize((cols, rows), Image.BOX)
    q = small.quantize(colors=colors, method=Image.MEDIANCUT)
    pal = q.getpalette()
    print(f"--- {path} 量化到 {colors} 色（每字符一格，图例在下方）")
    letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    data = list(q.getdata())
    for y in range(rows):
        print("".join(letters[data[y * cols + x]] for x in range(cols)))
    counts = {}
    for value in data:
        counts[value] = counts.get(value, 0) + 1
    for index, count in sorted(counts.items(), key=lambda kv: -kv[1]):
        r, g, b = pal[index * 3], pal[index * 3 + 1], pal[index * 3 + 2]
        print(f"  {letters[index]} #{r:02x}{g:02x}{b:02x}  {count * 100.0 / len(data):5.1f}%")
