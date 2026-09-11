#!/usr/bin/env python3
"""对照原版资源核对征服目录的来源、注册对象和跨维度排除项。"""

import argparse
import importlib.util
import json
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "src/main/resources/data/arsenalgraft/conquest"


def main():
    """输出可复核的来源报告；未核实的手工规则明确单列。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server-pack", required=True, type=Path)
    parser.add_argument("--client-pack", required=True, type=Path)
    parser.add_argument("--sources-pack", required=True, type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    spec = importlib.util.spec_from_file_location("conquest_generator", ROOT / "tools/generate-conquest-data.py")
    generator = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(generator)
    read = lambda name: json.loads((DATA / (name + ".json")).read_text(encoding="utf-8"))
    objects, rows, audit = read("natural-objects"), read("sources"), read("source-audit")
    errors, manual = [], []
    verified, java = set(), set()
    with ZipFile(args.server_pack) as server, ZipFile(args.client_pack) as client, ZipFile(args.sources_pack) as sources:
        names = set(server.namelist())
        items = {Path(n).stem for n in client.namelist() if n.startswith("assets/minecraft/models/item/") and n.endswith(".json")}
        blocks = {Path(n).stem for n in client.namelist() if n.startswith("assets/minecraft/blockstates/") and n.endswith(".json")}
        cached = {}
        for dimension, entries in objects.items():
            for item, origins in entries.items():
                for origin in origins:
                    if origin.startswith("data/"):
                        if origin not in names:
                            errors.append(f"来源不存在: {dimension}/{item}: {origin}")
                            continue
                        if origin not in cached:
                            value = generator.read_nbt(server.read(origin)) if origin.endswith(".nbt") else json.loads(server.read(origin))
                            cached[origin] = {v.removeprefix("minecraft:") for v in generator.visit(value)
                                              if isinstance(v, str) and v.startswith("minecraft:")}
                        family = generator.ALIASES.get(item, item)
                        if not any(generator.ALIASES.get(candidate, candidate) == family for candidate in cached[origin]):
                            errors.append(f"来源未包含对象: {dimension}/{item}: {origin}")
                        verified.add(origin)
                    elif origin.startswith("terrain/"):
                        path = "data/minecraft/worldgen/noise_settings/" + origin.split("/")[1] + ".json"
                        if path not in names:
                            errors.append(f"地形来源不存在: {path}")
                        verified.add(path)
                    elif origin.startswith("java/"):
                        path = origin.removeprefix("java/")
                        if path not in sources.namelist():
                            errors.append(f"代码来源不存在: {path}")
                        java.add((dimension, item, path))
                    elif not origin.startswith("vanilla/"):
                        errors.append(f"不可作为来源证据: {origin}")
                if all(origin.startswith("vanilla/") for origin in origins):
                    manual.append({"dimension": dimension, "object": item, "rules": origins})
        for row in rows:
            key = row["resource"]
            if key.startswith("minecraft:") and key.split(":", 1)[1] not in items:
                errors.append(f"交付物品未注册: {key}")
            if key.startswith("arsenalgraft:block/") and key.split("/", 1)[1] not in blocks:
                errors.append(f"交付方块未注册: {key}")
        for item, recipe_ids in audit["processed_from_materials"].items():
            for recipe in recipe_ids:
                if f"data/minecraft/recipe/{recipe}.json" not in names:
                    errors.append(f"加工配方不存在: {item}/{recipe}")
    exclusive = {"music_disc_pigstep": "the_nether", "elytra": "the_end", "dragon_breath": "the_end", "dragon_egg": "the_end"}
    for item, expected in exclusive.items():
        found = {dimension for dimension, entries in objects.items() if item in entries}
        if found != {expected}:
            errors.append(f"维度独占来源错误: {item}: {sorted(found)}")
    if "zoglin" in audit["creatures"]["the_nether"]:
        errors.append("僵尸疣猪兽不能在猪灵安全维度自然转化")
    if audit["unresolved"]:
        errors.append(f"存在未解析对象: {audit['unresolved']}")
    result = {
        "status": "FAIL" if errors else "PASS",
        "scope": "原版文件存在与对象关系、代码来源路径、交付注册名、加工配方、已知维度独占与跨维度转化排除；手工生态／交易规则单列，不声称自动证明所有 Java 分支。",
        "source_rows": len(rows), "dimensions": dict(Counter(row["dimension"] for row in rows)),
        "verified_resource_files": len(verified), "java_products": sorted(java),
        "manual_only_objects": manual, "errors": errors,
    }
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({key: value for key, value in result.items() if key != "manual_only_objects"}, ensure_ascii=False))
    raise SystemExit(bool(errors))


if __name__ == "__main__":
    main()
