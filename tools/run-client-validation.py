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
import subprocess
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
        gradle_args = args.gradle_args[1:] if args.gradle_args[:1] == ["--"] else args.gradle_args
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
