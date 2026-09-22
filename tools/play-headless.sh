#!/usr/bin/env bash
# Arsenal Graft —— 无头实机「玩家模式」：私有 Xvfb 常驻客户端 + 真实输入（xdotool）+ 截图助手。
#
# 为什么单独一个入口：tools/run-client-headless.sh 是 AutoShot 场景入口 —— 跑完即收尾、以结果 JSON 判定。
# 「扮演玩家试玩」需要一个能长时间存活、能被逐步操作的客户端，所以本脚本沿用同一套安全守卫，
# 只把生命周期交给玩家：
#   ① 显示：显式 unset DISPLAY/WAYLAND_DISPLAY，自建 Xvfb（:90-:120 里挑空闲号），绝不落到真实桌面。
#   ② 并发：本仓库已有客户端在跑就拒绝启动（并发客户端是死机主因）。
#   ③ 收尾：stop 只杀本会话记录的进程组与自己的 Xvfb；另有超时看门狗兜底。
#
# 用法：
#   tools/play-headless.sh doctor                 # 检查依赖（Xvfb/xdotool/import/python3/java）
#   tools/play-headless.sh prepare                # 备份 run/options.txt 并写入试玩选项（一次性）
#   tools/play-headless.sh start [--world <名>] [--timeout <秒>] [--log <路径>]
#   tools/play-headless.sh status
#   tools/play-headless.sh shot [名字]            # 截图，打印 PNG 路径
#   tools/play-headless.sh key <键> [键...]       # XTEST 按键（自动聚焦游戏窗口）
#   tools/play-headless.sh hold <键> <毫秒>       # 按住某键
#   tools/play-headless.sh look <dx> <dy>         # 相对鼠标移动（转视角）
#   tools/play-headless.sh click <x> <y> [按钮]   # 绝对移动并点击（GUI）
#   tools/play-headless.sh mine <毫秒>            # 按住左键（挖掘／攻击）
#   tools/play-headless.sh use                    # 右键一次
#   tools/play-headless.sh chat <文本>            # 打开聊天输入并回车
#   tools/play-headless.sh wait <毫秒>
#   tools/play-headless.sh logtail [行数]
#   tools/play-headless.sh stop
#   tools/play-headless.sh restore                # 还原 run/options.txt
#
# 会话状态写在 run/play/（run/ 不入版本控制）：session.env / client.log / shots/。

set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATE_DIR="$REPO/run/play"
SESSION="$STATE_DIR/session.env"
SHOTS="$STATE_DIR/shots"
CLIENT_LOG="$STATE_DIR/client.log"
OPTIONS="$REPO/run/options.txt"
OPTIONS_BAK="$STATE_DIR/options.txt.bak"
WATCHDOG="$STATE_DIR/watchdog.pid"

die() { printf '\033[31m[play] %s\033[0m\n' "$*" >&2; exit 1; }
say() { printf '\033[36m[play] %s\033[0m\n' "$*"; }
need() { command -v "$1" >/dev/null 2>&1 || die "缺少 $1"; }

load_session() { [ -f "$SESSION" ] || die "没有活动会话（先 start）"; set -a; . "$SESSION"; set +a; }
xdo() { DISPLAY=":$DISP" xdotool "$@"; }

# pgrep 覆盖：pgrep -f 会把**调用者自己**也算进去（仓库路径与 devlaunch.Main 同时出现在一条
# bash -c 命令行里时命中），后果是守卫自锁（明明没有客户端却拒绝启动）或收尾时误杀自己的 shell
# —— 仓库 skill §3.6 记过同类事故。这里统一把当前进程的祖先 PID 从 -f 结果里剔除。
self_pids() {
    local p=$$
    while [ "$p" -gt 1 ]; do
        printf '%s\n' "$p"
        p="$(ps -o ppid= -p "$p" 2>/dev/null | tr -d ' ' || true)"
        [ -n "$p" ] || break
    done
}

pgrep() {
    local out filtered="" pid anc
    out="$(command pgrep "$@" 2>/dev/null || true)"
    if [ "${1:-}" = "-f" ] && [ -n "$out" ]; then
        anc=" $(self_pids | tr '\n' ' ') "
        for pid in $out; do
            case "$anc" in *" $pid "*) ;; *) filtered="$filtered$pid"$'\n' ;; esac
        done
    else
        filtered="$out"
    fi
    [ -n "$filtered" ] || return 1
    printf '%s' "$filtered"
}

game_window() {
    # X 服务器在模组加载/着色器编译期间会被打到 400%+ CPU，xdotool search 会偶发返回空，
    # 所以这里必须重试；单次失败不代表窗口不在（本脚本第一次试玩就踩到）。
    local wid i
    for i in 1 2 3 4 5 6; do
        wid="$(xdo search --name 'Minecraft' 2>/dev/null | head -n 1 || true)"
        [ -n "$wid" ] && { printf '%s' "$wid"; return 0; }
        sleep 0.5
    done
    return 0
}

focus_game() {
    local wid
    wid="$(game_window)"
    [ -n "$wid" ] || die "找不到 Minecraft 窗口（DISPLAY=:$DISP）"
    xdo windowfocus --sync "$wid" 2>/dev/null || xdo windowactivate --sync "$wid" 2>/dev/null || true
    printf '%s' "$wid"
}

client_alive() { [ -n "${CLIENT_PGID:-}" ] && kill -0 "-$CLIENT_PGID" 2>/dev/null; }

# ---------------- doctor ----------------
cmd_doctor() {
    local ok=1
    for tool in Xvfb xdotool python3; do
        if command -v "$tool" >/dev/null 2>&1; then say "✓ $tool: $(command -v "$tool")"; else say "✗ $tool 缺失"; ok=0; fi
    done
    # gradle 认 JAVA_HOME（本机 default-java 指向 11，必须显式给 21），所以 java 以 JAVA_HOME 为准。
    local java_bin=""
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then java_bin="$JAVA_HOME/bin/java"
    elif command -v java >/dev/null 2>&1; then java_bin="$(command -v java)"; fi
    if [ -n "$java_bin" ]; then say "✓ java: $java_bin"; else say "✗ java 缺失（export JAVA_HOME=/usr/lib/jvm/graalvm-21）"; ok=0; fi
    if command -v import >/dev/null 2>&1; then say "✓ import(ImageMagick): $(command -v import)"; else say "· import 缺失，截图退路是游戏内 F2"; fi
    say "JAVA_HOME=${JAVA_HOME:-<未设置，gradle 会失败；需 export JAVA_HOME=/usr/lib/jvm/graalvm-21>}"
    say "仓库: $REPO"
    [ "$ok" -eq 1 ] || die "依赖不全"
}

# ---------------- prepare / restore ----------------
cmd_prepare() {
    need python3
    mkdir -p "$STATE_DIR" "$SHOTS"
    [ -f "$OPTIONS" ] || die "找不到 $OPTIONS（先跑一次 runClient 生成）"
    if [ ! -f "$OPTIONS_BAK" ]; then
        cp "$OPTIONS" "$OPTIONS_BAK"
        say "已备份 run/options.txt → run/play/options.txt.bak"
    fi
    python3 - "$OPTIONS" <<'PY'
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
want = {
    "guiScale": "2",              # 固定 GUI 缩放：点击坐标可算、可复现
    "renderDistance": "8",        # 软件渲染（llvmpipe）下 32 会拖死帧率
    "simulationDistance": "6",
    "graphicsMode": "0",          # 快速画质
    "pauseOnLostFocus": "false",  # 无 WM 下焦点会抖，暂停会冻住世界
    "rawMouseInput": "false",     # Xvfb 下没有 XInput2 原始事件，必须退回光标位移
    "fov": "0.0",                 # 70°，转视角换算用得上
    "mouseSensitivity": "0.5",    # 0.15°/鼠标像素
    "tutorialStep": "none",
    "onboardAccessibility": "false",
    "skipMultiplayerWarning": "true",
    "autoJump": "false",
    "hideGui": "false",
    "chatVisibility": "0",
    "narrator": "0",
    "fullscreen": "false",
}
lines = path.read_text(encoding="utf-8").splitlines()
seen, out = set(), []
for line in lines:
    key = line.split(":", 1)[0] if ":" in line else None
    if key in want:
        out.append(f"{key}:{want[key]}")
        seen.add(key)
    else:
        out.append(line)
out.extend(f"{key}:{value}" for key, value in want.items() if key not in seen)
path.write_text("\n".join(out) + "\n", encoding="utf-8")
print("[play] 试玩选项已写入: " + ", ".join(f"{k}={v}" for k, v in want.items()))
PY
}

cmd_restore() {
    [ -f "$OPTIONS_BAK" ] || die "没有备份（run/play/options.txt.bak）"
    cp "$OPTIONS_BAK" "$OPTIONS"
    say "已还原 run/options.txt"
}

# ---------------- start / stop ----------------
cmd_start() {
    need Xvfb; need xdotool
    local world="" timeout=3600
    while [ $# -gt 0 ]; do
        case "$1" in
            --world)   world="${2:?--world 需要参数}"; shift 2 ;;
            --timeout) timeout="${2:?--timeout 需要参数}"; shift 2 ;;
            --log)     CLIENT_LOG="${2:?--log 需要参数}"; shift 2 ;;
            *)         die "未知选项 $1" ;;
        esac
    done

    if [ -f "$SESSION" ]; then
        load_session
        if client_alive; then
            die "已有会话在跑（pgid $CLIENT_PGID，显示 :$DISP）。先 stop。"
        fi
        say "清理陈旧会话记录"
        cmd_stop >/dev/null 2>&1 || true
    fi

    local running
    running="$(pgrep -f "$REPO.*devlaunch.Main" 2>/dev/null || true)"
    [ -z "$running" ] || die "本仓库已有客户端在跑（pid: $(echo "$running" | tr '\n' ' ')）——并发客户端是死机主因，先收尾。"

    [ -z "${DISPLAY:-}" ] || say "调用者的 DISPLAY=$DISPLAY 已被忽略（只用自建虚拟显示）"
    unset DISPLAY
    unset WAYLAND_DISPLAY

    local disp=""
    for n in $(seq 90 120); do
        if [ ! -e "/tmp/.X11-unix/X$n" ] && ! pgrep -f "Xvfb :$n " >/dev/null 2>&1; then disp="$n"; break; fi
    done
    [ -n "$disp" ] || die "找不到空闲显示号（:90-:120 都被占用）"

    mkdir -p "$STATE_DIR" "$SHOTS"
    Xvfb ":$disp" -screen 0 1600x900x24 +extension GLX -nolisten tcp -noreset >"$STATE_DIR/xvfb.log" 2>&1 &
    local xvfb_pid=$!
    local i
    for i in $(seq 1 50); do [ -e "/tmp/.X11-unix/X$disp" ] && break; sleep 0.1; done
    [ -e "/tmp/.X11-unix/X$disp" ] || { kill "$xvfb_pid" 2>/dev/null || true; die "Xvfb :$disp 没起来（见 run/play/xvfb.log）"; }

    local args=()
    [ -n "$world" ] && args+=("-Darsenalgraft.quickPlaySingleplayer=$world")
    say "启动客户端：存档=${world:-<标题页，由玩家自建世界>}  显示=:$disp  超时=${timeout}s"
    say "日志：$CLIENT_LOG"
    : >"$CLIENT_LOG"
    DISPLAY=":$disp" LIBGL_ALWAYS_SOFTWARE=1 nice -n 5 setsid "$REPO/gradlew" -p "$REPO" runClient \
        "${args[@]}" --console=plain --no-configuration-cache >>"$CLIENT_LOG" 2>&1 &
    local pid=$!
    sleep 0.5
    local pgid
    pgid="$(ps -o pgid= -p "$pid" 2>/dev/null | tr -d ' ' || true)"
    [ -n "$pgid" ] || pgid="$pid"

    cat >"$SESSION" <<EOF
DISP=$disp
XVFB_PID=$xvfb_pid
CLIENT_PID=$pid
CLIENT_PGID=$pgid
CLIENT_LOG=$CLIENT_LOG
STARTED_AT=$(date +%s)
TIMEOUT=$timeout
EOF

    nohup bash -c "sleep $timeout; '$REPO/tools/play-headless.sh' stop >/dev/null 2>&1" >/dev/null 2>&1 &
    echo $! >"$WATCHDOG"

    local wid=""
    for i in $(seq 1 300); do
        wid="$(DISPLAY=":$disp" xdotool search --name 'Minecraft' 2>/dev/null | head -n 1 || true)"
        [ -n "$wid" ] && break
        if ! kill -0 "$pid" 2>/dev/null && ! kill -0 "-$pgid" 2>/dev/null; then
            cmd_stop >/dev/null 2>&1 || true
            die "客户端进程已退出（见 $CLIENT_LOG 尾部）"
        fi
        sleep 1
    done
    [ -n "$wid" ] || { cmd_stop >/dev/null 2>&1 || true; die "等不到 Minecraft 窗口（见 $CLIENT_LOG）"; }
    say "窗口就绪 wid=$wid（pgid=$pgid）"
}

cmd_stop() {
    [ -f "$SESSION" ] || { say "没有活动会话"; return 0; }
    load_session
    if kill -0 "-$CLIENT_PGID" 2>/dev/null; then
        say "结束客户端进程组 $CLIENT_PGID"
        kill -TERM "-$CLIENT_PGID" 2>/dev/null || true
        local i
        for i in $(seq 1 24); do kill -0 "-$CLIENT_PGID" 2>/dev/null || break; sleep 0.5; done
        kill -KILL "-$CLIENT_PGID" 2>/dev/null || true
    fi
    [ -n "${XVFB_PID:-}" ] && kill "$XVFB_PID" 2>/dev/null || true
    local left
    left="$(pgrep -f "$REPO.*devlaunch.Main" 2>/dev/null || true)"
    if [ -n "$left" ]; then say "清理残留客户端: $(echo "$left" | tr '\n' ' ')"; kill $left 2>/dev/null || true; fi
    [ -f "$WATCHDOG" ] && kill "$(cat "$WATCHDOG")" 2>/dev/null || true
    rm -f "$SESSION" "$WATCHDOG"
    say "已收尾（只杀了本会话的客户端与 Xvfb）"
}

cmd_status() {
    if [ ! -f "$SESSION" ]; then say "没有活动会话"; return 0; fi
    load_session
    say "显示=:$DISP  客户端 pgid=$CLIENT_PGID  启动=$(date -d "@$STARTED_AT" '+%H:%M:%S')  超时=${TIMEOUT}s"
    if client_alive; then say "客户端：在跑"; else say "客户端：已退出"; fi
    local wid; wid="$(game_window)"
    say "窗口：${wid:-<无>}"
    if [ -n "$wid" ]; then
        DISPLAY=":$DISP" xdotool getwindowgeometry "$wid" 2>/dev/null | tr '\n' ' ' || true
        echo
    fi
    say "日志尾部："
    tail -n 6 "$CLIENT_LOG" 2>/dev/null || true
}

# ---------------- 玩家动作 ----------------
cmd_shot() {
    load_session
    mkdir -p "$SHOTS"
    local name="${1:-shot}"
    local out="$SHOTS/$(date +%H%M%S)-$name.png"
    if command -v import >/dev/null 2>&1; then
        # 同上：X 忙时 import 会偶发失败，重试几次再退回 F2。
        local i
        for i in 1 2 3 4 5; do
            if DISPLAY=":$DISP" import -window root "$out" 2>/dev/null; then printf '%s\n' "$out"; return 0; fi
            sleep 0.5
        done
    fi
    local before newest
    before="$(ls -1t "$REPO/run/screenshots"/*.png 2>/dev/null | head -n 1 || true)"
    focus_game >/dev/null
    xdo key --clearmodifiers F2
    local i
    for i in $(seq 1 40); do
        newest="$(ls -1t "$REPO/run/screenshots"/*.png 2>/dev/null | head -n 1 || true)"
        [ -n "$newest" ] && [ "$newest" != "$before" ] && { printf '%s\n' "$newest"; return 0; }
        sleep 0.25
    done
    die "截图失败（import 与 F2 都没产出文件）"
}

cmd_key() {
    load_session
    [ $# -gt 0 ] || die "key 需要至少一个键名"
    focus_game >/dev/null
    xdo key --clearmodifiers --delay 40 "$@"
}

cmd_hold() {
    load_session
    local k="${1:?hold 需要键名}" ms="${2:?hold 需要毫秒}"
    focus_game >/dev/null
    xdo keydown "$k"
    sleep "$(awk -v ms="$ms" 'BEGIN { printf "%.3f", ms / 1000 }')"
    xdo keyup "$k"
}

cmd_look() {
    load_session
    local dx="${1:?look 需要 dx}" dy="${2:?look 需要 dy}"
    focus_game >/dev/null
    # 大步长会被静默丢弃（本轮实测：一次竖直 +300 完全没生效，拆成 20px 小步才转到位），
    # 所以统一拆成 ≤20px 的小步，并在步间留一点时间让游戏逐帧消费。
    local step_x step_y remain_x="$dx" remain_y="$dy"
    while [ "$remain_x" -ne 0 ] || [ "$remain_y" -ne 0 ]; do
        if [ "$remain_x" -gt 20 ]; then step_x=20; remain_x=$((remain_x - 20))
        elif [ "$remain_x" -lt -20 ]; then step_x=-20; remain_x=$((remain_x + 20))
        else step_x="$remain_x"; remain_x=0; fi
        if [ "$remain_y" -gt 20 ]; then step_y=20; remain_y=$((remain_y - 20))
        elif [ "$remain_y" -lt -20 ]; then step_y=-20; remain_y=$((remain_y + 20))
        else step_y="$remain_y"; remain_y=0; fi
        xdo mousemove_relative --sync -- "$step_x" "$step_y"
        sleep 0.03
    done
}

cmd_click() {
    load_session
    local x="${1:?click 需要 x}" y="${2:?click 需要 y}" btn="${3:-1}"
    focus_game >/dev/null
    xdo mousemove --sync "$x" "$y"
    sleep 0.15
    xdo click "$btn"
}

cmd_mine() {
    load_session
    local ms="${1:?mine 需要毫秒}"
    local secs
    secs="$(awk -v ms="$ms" 'BEGIN { printf "%.3f", ms / 1000 }')"
    focus_game >/dev/null
    # 必须在**同一次** xdotool 调用里按下→保持→松开：分成三个进程（三条 X 连接）时，
    # 游戏侧看不到"持续按住"的状态，挖方块不会累积破坏进度（本轮踩过）。
    xdo mousedown 1 sleep "$secs" mouseup 1
}

cmd_use() {
    load_session
    focus_game >/dev/null
    xdo click 3
}

cmd_chat() {
    load_session
    local text="${1:?chat 需要文本}"
    focus_game >/dev/null
    xdo key --clearmodifiers t
    sleep 0.4
    xdo type --clearmodifiers --delay 30 "$text"
    sleep 0.3
    xdo key --clearmodifiers Return
}

cmd_wait() {
    local ms="${1:?wait 需要毫秒}"
    sleep "$(awk -v ms="$ms" 'BEGIN { printf "%.3f", ms / 1000 }')"
}

cmd_logtail() {
    load_session
    tail -n "${1:-40}" "$CLIENT_LOG"
}

cmd="${1:-}"
shift || true
case "$cmd" in
    doctor)  cmd_doctor "$@" ;;
    prepare) cmd_prepare "$@" ;;
    restore) cmd_restore "$@" ;;
    start)   cmd_start "$@" ;;
    stop)    cmd_stop "$@" ;;
    status)  cmd_status "$@" ;;
    shot)    cmd_shot "$@" ;;
    key)     cmd_key "$@" ;;
    hold)    cmd_hold "$@" ;;
    look)    cmd_look "$@" ;;
    click)   cmd_click "$@" ;;
    mine)    cmd_mine "$@" ;;
    use)     cmd_use "$@" ;;
    chat)    cmd_chat "$@" ;;
    wait)    cmd_wait "$@" ;;
    logtail) cmd_logtail "$@" ;;
    -h|--help|help|"") sed -n '2,40p' "$0" ;;
    *) die "未知命令 $cmd（-h 看用法）" ;;
esac
