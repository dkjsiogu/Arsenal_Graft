#!/usr/bin/env python3
"""在已准备的隔离工作区运行 AutoShot，并保留源码指纹、结果、截图和录像。"""

import argparse
from datetime import datetime, timezone
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import select
import shutil
import signal
import socket
import subprocess
import sys
import time


def source_manifest(project):
    """计算实际参加构建的源码和构建配置指纹。

    Args:
        project: 隔离工程目录。

    Returns:
        包含逐文件 SHA-256 和汇总指纹的字典。
    """
    paths = [p for p in (project / "src").rglob("*") if p.is_file() and "__pycache__" not in p.parts]
    paths += [project / name for name in ("build.gradle", "gradle.properties", "settings.gradle", "gradlew")]
    paths += [p for p in (project / "gradle").rglob("*") if p.is_file()]
    files = {str(p.relative_to(project)): hashlib.sha256(p.read_bytes()).hexdigest()
             for p in sorted(paths)}
    digest = hashlib.sha256(json.dumps(files, sort_keys=True).encode("utf-8")).hexdigest()
    return {"sha256": digest, "files": files}


def evaluate_results(run, scenarios, started_at, exit_code, timed_out):
    """核对本轮结构化结果，零退出码和旧结果均不能单独判为通过。

    Args:
        run: 本轮游戏目录。
        scenarios: 明确要求完成的 AutoShot 前缀。
        started_at: 本轮开始的 Unix 时间。
        exit_code: Gradle 真实退出码。
        timed_out: 看门狗是否超时。

    Returns:
        (通过与否, 失败原因列表, 已读取的场景结果)。
    """
    reasons, results = [], []
    if timed_out:
        reasons.append("客户端超时")
    if exit_code != 0:
        reasons.append(f"Gradle 退出码 {exit_code}")
    if not scenarios:
        reasons.append("未指定需要完成的场景")
    for scenario in scenarios:
        path = run / "validation" / f"{scenario}.json"
        try:
            result = json.loads(path.read_text(encoding="utf-8"))
            timestamp = re.sub(r"(\.\d{6})\d+(?=Z|[+-]\d{2}:\d{2}$)", r"\1", result["timestamp"])
            written_at = datetime.fromisoformat(timestamp.replace("Z", "+00:00")).timestamp()
            checks = result["checks"]
            if result["scenario"] != scenario:
                reasons.append(f"场景不匹配: {scenario}")
            if written_at < started_at or path.stat().st_mtime < started_at:
                reasons.append(f"旧结果不能用于本轮: {scenario}")
            if result["status"] != "PASS" or result["completion"] is not True:
                reasons.append(f"场景失败或未完成: {scenario}: {result.get('scope', '')}")
            if not isinstance(checks, list) or any(check.get("passed") is not True for check in checks):
                reasons.append(f"存在失败断言: {scenario}")
            results.append(result)
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            reasons.append(f"结果缺失或无效: {scenario}: {error}")
    return not reasons, reasons, results


def owned_groups(process):
    """返回本轮进程及其子进程的进程组。

    Args:
        process: 以独立会话启动的进程。

    Returns:
        本轮拥有的进程组集合。
    """
    if process is None:
        return set()
    rows = subprocess.check_output(["ps", "-eo", "pid=,ppid=,pgid="], text=True).splitlines()
    entries = [tuple(map(int, row.split())) for row in rows]
    owned = {process.pid}
    while True:
        expanded = owned | {pid for pid, parent, _ in entries if parent in owned}
        if expanded == owned:
            break
        owned = expanded
    return {group for pid, _, group in entries if pid in owned} | {process.pid}


def stop_owned(process, groups):
    """停止已记录的本轮进程组，包括 Gradle 另建的单次守护进程。

    Args:
        process: 本轮进程或 None。
        groups: 运行过程中记录的进程组。

    Returns:
        None。
    """
    if process is None:
        return
    groups |= owned_groups(process)
    groups.discard(os.getpgrp())
    for group in groups:
        try:
            os.killpg(group, signal.SIGTERM)
        except ProcessLookupError:
            pass
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        for group in groups:
            try:
                os.killpg(group, signal.SIGKILL)
            except ProcessLookupError:
                pass
        process.wait(timeout=5)


def workspace_is_current(project, source):
    """工作区源码是否与仓库当前源码一致。

    陈旧工作区会让“旧代码的行为”伪装成本轮结果：four5 曾经因为 peer2 没同步，
    两个 host 抢同一端口，日志看起来像产品 `BindException`，白查了好几轮。

    Args:
        project: 隔离工程目录。
        source: 原工程根目录。

    Returns:
        一致返回 True，否则 False。
    """
    return source_manifest(project)["sha256"] == source_manifest(source)["sha256"]


def parse_gradle_properties(gradle_args):
    """从 Gradle 参数里取出 -Darsenalgraft.* 系统属性。

    Args:
        gradle_args: 传给 gradle 的原始参数列表。

    Returns:
        属性名到值的字典（只保留 arsenalgraft.*）。
    """
    properties = {}
    for argument in gradle_args:
        if argument.startswith("-Darsenalgraft.") and "=" in argument:
            key, value = argument[2:].split("=", 1)
            properties[key] = value
    return properties


def port_is_free(port):
    """回环端口当前是否空闲。

    Args:
        port: 端口号。

    Returns:
        空闲返回 True。
    """
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            probe.bind(("127.0.0.1", port))
        except OSError:
            return False
    return True


def multiplayer_preflight(properties):
    """并发验收的前置断言：配置错了在启动客户端之前就拒绝。

    覆盖三类曾经真实发生的误诊：主机端口被占（伪装成 BindException）、
    共享目录用相对路径（各工作区各解析一份）、并发客机身份缺失或重复（同名互踢）。

    Args:
        properties: `parse_gradle_properties` 的结果。

    Returns:
        失败原因字符串；配置可用时返回 None。
    """
    role = properties.get("arsenalgraft.conquestMultiplayerRole", "host")
    shared = properties.get("arsenalgraft.conquestMultiplayerDir")
    port = properties.get("arsenalgraft.conquestMultiplayerPort")
    names = [name.strip() for name in properties.get("arsenalgraft.concurrencyGuestNames", "").split(",") if name.strip()]
    if shared is not None and not os.path.isabs(shared):
        return f"conquestMultiplayerDir 必须是绝对路径，实际为 {shared}（相对路径会按各工作区解析，两端串不到一起）"
    if port is not None:
        try:
            port_number = int(port)
        except ValueError:
            return f"conquestMultiplayerPort 不是端口号：{port}"
        # 只有主机需要端口空闲；客机的端口本来就应该被主机占着。
        if role == "host" and not port_is_free(port_number):
            return (f"回环端口 {port_number} 已被占用，无法开始本轮（残留监听、另一轮运行或端口写错？）"
                    "；这类失败会被误读成产品缺陷，因此在这里直接拒绝")
    if properties.get("arsenalgraft.concurrencyGuests") and names:
        duplicates = sorted({name for name in names if names.count(name) > 1})
        if duplicates:
            return f"并发客机身份重复：{duplicates}（同一个离线身份会被服务端当成重复登录互踢）"
        if role in ("guest", "idle"):
            guest = properties.get("arsenalgraft.conquestMultiplayerGuest")
            if not guest:
                return "并发模式下的客机必须显式提供 conquestMultiplayerGuest（缺失会静默退回默认身份）"
            if guest not in names:
                return f"本机身份 {guest} 不在主机声明的并发客机名单里：{names}"
    return None


def main():
    """运行一项隔离验收；返回值供 CI 或批处理可靠判断失败。

    Returns:
        0 表示所需场景全部完成，1 表示失败或超时。
    """
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True,
                        help="包含 project、seed-run、gradle-cache、review.init.gradle 的隔离目录")
    parser.add_argument("--scenario", action="append", required=True, help="必须完成的 AutoShot 前缀，可重复")
    parser.add_argument("--timeout", type=int, default=300)
    parser.add_argument("--record", action="store_true")
    parser.add_argument("--fixture", type=Path)
    parser.add_argument("--archive", type=Path, help="把本轮证据另存到持久目录，排除历史 run 和依赖 jar")
    parser.add_argument("--allow-stale-source", action="store_true",
                        help="允许工作区源码与仓库不一致（默认拒绝：陈旧工作区会把旧行为伪装成本轮结果）")
    parser.add_argument("label")
    parser.add_argument("gradle_args", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    if any(not name.replace("_", "").replace("-", "").isalnum() for name in [args.label, *args.scenario]):
        parser.error("场景名称只能包含字母、数字、下划线和连字符")
    root = args.workspace.resolve()
    project = root / "project"
    source = Path(__file__).resolve().parents[1]
    if root == source or source in root.parents or project.resolve() == source:
        parser.error("工作区必须位于原工程之外，避免改动原存档")
    for required in (project / "gradlew", root / "seed-run/saves", root / "gradle-cache", root / "review.init.gradle"):
        if not required.exists():
            parser.error(f"隔离环境缺少 {required}")
    gradle_args = args.gradle_args[1:] if args.gradle_args[:1] == ["--"] else args.gradle_args
    if not args.allow_stale_source:
        current, expected = source_manifest(project)["sha256"], source_manifest(source)["sha256"]
        if current != expected:
            snapshot = root.parent / "build-snapshot.py"
            print(f"拒绝运行 {args.label}：工作区源码陈旧（旧代码会把旧行为伪装成本轮结果）。\n"
                  f"  工作区 {current}\n  仓库   {expected}\n"
                  f"  先同步：python3 {snapshot} {root.name} <新证据标签>\n"
                  f"  确实要用旧源码时显式加 --allow-stale-source。", file=sys.stderr, flush=True)
            return 1
    reason = multiplayer_preflight(parse_gradle_properties(gradle_args))
    if reason:
        print(f"拒绝运行 {args.label}：并发前置断言失败。\n  {reason}", file=sys.stderr, flush=True)
        return 1
    lock = (root / "client-validation.lock").open("a", encoding="utf-8")
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    evidence = root / "evidence" / args.label
    evidence.mkdir(parents=True, exist_ok=False)
    run = project / "run"
    if run.exists():
        shutil.move(str(run), evidence / "prior-run")
    shutil.copytree(root / "seed-run", run)
    if args.fixture:
        shutil.copytree(args.fixture, run, dirs_exist_ok=True)
    shutil.copy2(root / "review.init.gradle", evidence / "review.init.gradle")
    shutil.copy2(__file__, evidence / "run-client-validation.py")
    (run / "screenshots").mkdir(exist_ok=True)
    manifest = source_manifest(project)
    (evidence / "sources.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    git = subprocess.run(["git", "rev-parse", "HEAD"], cwd=source, text=True, capture_output=True)
    status = {"label": args.label, "timed_out": False, "exit_code": None,
              "source_base_commit": git.stdout.strip() if git.returncode == 0 else None,
              "tested_source_sha256": manifest["sha256"], "expected_scenarios": args.scenario}
    started, started_at = time.monotonic(), time.time()
    status["started_at"] = datetime.fromtimestamp(started_at, timezone.utc).isoformat()
    xvfb = game = video = None
    game_groups = set()
    log_path = evidence / "console.log"
    error = None
    try:
        read_fd, write_fd = os.pipe()
        with (evidence / "xvfb.log").open("wb") as log:
            xvfb = subprocess.Popen(["Xvfb", "-displayfd", str(write_fd), "-screen", "0", "1600x900x24",
                                     "+extension", "GLX", "-nolisten", "tcp", "-noreset"],
                                    pass_fds=(write_fd,), stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        os.close(write_fd)
        try:
            display_number = bytearray()
            display_deadline = time.monotonic() + 15
            # Xvfb 可能分两次写数字和换行；收到整行前关闭读端会让它因 EPIPE 退出。
            while b"\n" not in display_number:
                remaining = display_deadline - time.monotonic()
                if remaining <= 0 or not select.select([read_fd], [], [], remaining)[0]:
                    raise RuntimeError("独立 Xvfb 未能在 15 秒内就绪")
                chunk = os.read(read_fd, 64)
                if not chunk:
                    raise RuntimeError("独立 Xvfb 在显示初始化完成前退出")
                display_number.extend(chunk)
            display = ":" + display_number.decode("ascii").strip()
        finally:
            os.close(read_fd)
        env = dict(os.environ, DISPLAY=display, LIBGL_ALWAYS_SOFTWARE="1")
        with (evidence / "graphics.txt").open("wb") as graphics:
            subprocess.run(["glxinfo", "-B"], env=env, stdout=graphics, stderr=subprocess.STDOUT, timeout=20, check=True)
        command = ["bash", str(project / "gradlew"), "--gradle-user-home", str(root / "gradle-cache"),
                   "--offline", "--no-daemon", "--max-workers=2",
                   "-Dorg.gradle.jvmargs=-Xmx640m -XX:ActiveProcessorCount=2", "-Dorg.gradle.parallel=false",
                   "--no-configuration-cache", "--init-script", str(root / "review.init.gradle"),
                   "--console=plain", *gradle_args]
        status.update(command=command, display=display)
        print(json.dumps({"started": args.label, "log": str(log_path), "sources": manifest["sha256"]}), flush=True)
        with log_path.open("wb") as log:
            game = subprocess.Popen(command, cwd=project, env=env, stdout=log,
                                    stderr=subprocess.STDOUT, start_new_session=True)
        if args.record:
            with (evidence / "video.log").open("wb") as log:
                video = subprocess.Popen(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "warning",
                                          "-f", "x11grab", "-video_size", "1600x900", "-framerate", "12",
                                          "-i", display + ".0", "-c:v", "libx264", "-preset", "ultrafast",
                                          "-crf", "26", "-pix_fmt", "yuv420p", "-threads", "1",
                                          str(evidence / "capture.mp4")], env=env, stdout=log,
                                         stderr=subprocess.STDOUT, start_new_session=True)
        last_report = started
        while game.poll() is None:
            game_groups |= owned_groups(game)
            now = time.monotonic()
            if now - started > args.timeout:
                status["timed_out"] = True
                break
            if now - last_report >= 25:
                print(f"{args.label}: {int(now - started)} 秒，{len(list((run / 'screenshots').glob('*.png')))} 张截图", flush=True)
                last_report = now
            time.sleep(1)
        if game.poll() is None:
            stop_owned(game, game_groups)
        status["exit_code"] = game.returncode
    except (OSError, RuntimeError, subprocess.SubprocessError) as exception:
        error = str(exception)
    finally:
        stop_owned(video, set())
        stop_owned(game, game_groups)
        stop_owned(xvfb, set())
        passed, reasons, results = evaluate_results(run, args.scenario, started_at,
                                                   status["exit_code"], status["timed_out"])
        if error:
            reasons.append(error)
            passed = False
        if source_manifest(project)["sha256"] != manifest["sha256"]:
            reasons.append("运行期间隔离工程源码发生变化，本轮证据失效")
            passed = False
        status.update(status="PASS" if passed else "FAIL", reasons=reasons, validation_results=results,
                      elapsed_seconds=round(time.monotonic() - started, 2),
                      screenshots=sorted(p.name for p in (run / "screenshots").glob("*.png")))
        shutil.move(str(run), evidence / "run")
        (evidence / "result.json").write_text(json.dumps(status, ensure_ascii=False, indent=2), encoding="utf-8")
        if args.archive:
            shutil.copytree(evidence, args.archive.resolve() / args.label,
                            ignore=lambda directory, names: {"prior-run"} if Path(directory) == evidence
                            else {"mods"} if Path(directory) == evidence / "run" else set())
        print(json.dumps({"label": args.label, "status": status["status"], "reasons": reasons,
                          "elapsed_seconds": status["elapsed_seconds"], "screenshots": len(status["screenshots"]),
                          "evidence": str(evidence)}, ensure_ascii=False), flush=True)
        lock.close()
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
