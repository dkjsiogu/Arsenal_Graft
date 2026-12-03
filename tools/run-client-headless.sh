#!/usr/bin/env bash
# Arsenal Graft —— 无头实机（AutoShot）唯一入口。
#
# 为什么必须走这里（2026-09-21 事故）：
#   有 agent 用 `DISPLAY=:0 ./gradlew runClient` 直接把客户端开到用户真实桌面上，
#   还连开三次，最后整机死机。项目本来就有无头跑法（Xvfb + 软件 GL），只是没有单一入口，
#   规则埋在上百行的 skill 里，agent 漏读就会重犯。本脚本把"安全路径"变成"唯一好走的路"。
#
# 四条硬守卫：
#   ① 显示：一律 xvfb-run 自建虚拟显示，并显式 unset 调用者的 DISPLAY —— 不可能落到真实桌面。
#   ② 并发：本仓库已有客户端在跑就拒绝启动（并发客户端是死机主因）。
#   ③ 判据：跑完读 run/validation/<场景>.json，status=PASS 且 completion=true 才算成功。
#   ④ 内存：整轮关进 systemd 用户 scope（内存上限＝min(8, 可用内存-2) GiB，交换上限 512 MiB、
#      限 CPU），可用内存不足 6 GiB 的预算就拒绝启动；运行中整机可用内存跌破下限则只杀本轮。
#      2026-12-03 事故：软件 GL 客户端把 16 GiB 机器压进换页风暴，整机卡死一小时后重启。
#
# 用法：
#   tools/run-client-headless.sh <场景> [<场景> ...] [选项]
#   tools/run-client-headless.sh voidAspectAutoShot
#   tools/run-client-headless.sh terminalShot configAutoShot --world devworld
#
# 选项：
#   --world <存档>     传给 -Darsenalgraft.quickPlaySingleplayer（默认 devworld）
#   --timeout <秒>     整轮硬超时，默认 900
#   --gui-scale <n>    -Darsenalgraft.validationGuiScale（可选，隔离运行建议 2）
#   --log <路径>       日志文件（默认 /tmp/arsenalgraft-headless-<时间戳>.log）
#   --no-verify        跳过结果 JSON 校验（只取日志时用；默认必须校验）
#   --prop <k=v>       额外转发一个 -D 系统属性到客户端（可重复；续接场景用它传
#                      arsenalgraft.conquestSurvivalResumePhase=<阶段>）
#
# Windows 上本脚本会明确拒绝：那边没有 Xvfb，按 .claude/skills/mcmodtest/SKILL.md
# 用 `gradlew runClient -Darsenalgraft.<场景>=true` 直接跑（Windows 无桌面抢占问题）。

set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCENARIOS=()
WORLD="devworld"
TIMEOUT=900
GUI_SCALE=""
LOG=""
VERIFY=1
PROPS_EXTRA=()

die() { printf '\033[31m[headless] %s\033[0m\n' "$*" >&2; exit 1; }
say() { printf '\033[36m[headless] %s\033[0m\n' "$*"; }

while [ $# -gt 0 ]; do
    case "$1" in
        --world)     WORLD="${2:?--world 需要参数}"; shift 2 ;;
        --timeout)   TIMEOUT="${2:?--timeout 需要参数}"; shift 2 ;;
        --gui-scale) GUI_SCALE="${2:?--gui-scale 需要参数}"; shift 2 ;;
        --log)       LOG="${2:?--log 需要参数}"; shift 2 ;;
        --no-verify) VERIFY=0; shift ;;
        --prop)      PROPS_EXTRA+=("-D${2:?--prop 需要 k=v}"); shift 2 ;;
        -h|--help)   sed -n '2,30p' "$0"; exit 0 ;;
        -*)          die "未知选项 $1" ;;
        *)           SCENARIOS+=("$1"); shift ;;
    esac
done

[ "${#SCENARIOS[@]}" -gt 0 ] || die "至少要给一个场景名，例如 voidAspectAutoShot"
[ -n "$LOG" ] || LOG="/tmp/arsenalgraft-headless-$(date +%Y%m%d-%H%M%S).log"

# ---- 平台守卫：Xvfb 只存在于 Linux/WSL 的 X 环境 -----------------------------------
command -v xvfb-run >/dev/null 2>&1 || command -v Xvfb >/dev/null 2>&1 \
    || die "本机没有 Xvfb/xvfb-run。Windows 请按 .claude/skills/mcmodtest/SKILL.md 直接跑 gradlew runClient（不要设 DISPLAY）。"

# ---- 守卫①：显示。忽略调用者的 DISPLAY，改由 xvfb-run 自建虚拟显示 -------------------
if [ -n "${DISPLAY:-}" ]; then
    say "调用者的 DISPLAY=$DISPLAY 已被忽略（本脚本只跑虚拟显示，绝不落到真实桌面）"
fi
unset DISPLAY
unset WAYLAND_DISPLAY

# 选一个空闲显示号，便于收尾精确清理（只杀自己这一个）
DISP=""
for n in $(seq 90 120); do
    if [ ! -e "/tmp/.X11-unix/X$n" ] && ! pgrep -f "Xvfb :$n " >/dev/null 2>&1; then DISP="$n"; break; fi
done
[ -n "$DISP" ] || die "找不到空闲显示号（:90-:120 都被占用）"

# ---- 守卫②：并发。本仓库已有客户端在跑就拒绝 ---------------------------------------
RUNNING="$(pgrep -f "$REPO.*devlaunch.Main" 2>/dev/null || true)"
[ -z "$RUNNING" ] || die "本仓库已有客户端在跑（pid: $(echo "$RUNNING" | tr '\n' ' ')）。并发客户端会拖死机器，先等它结束或手动收尾。"

# ---- 守卫④（预检）：内存预算。宁可拒跑，也不让整机换页卡死 -------------------------
MEM_MAX_G="${ARSENAL_HEADLESS_MEM_MAX_G:-8}"
MEM_MIN_G="${ARSENAL_HEADLESS_MEM_MIN_G:-6}"
FLOOR_MB="${ARSENAL_HEADLESS_FLOOR_MB:-900}"
AVAIL_G="$(awk '/^MemAvailable:/{print int($2/1048576)}' /proc/meminfo)"
[ "$((AVAIL_G - 2))" -ge "$MEM_MAX_G" ] || MEM_MAX_G="$((AVAIL_G - 2))"
[ "$MEM_MAX_G" -ge "$MEM_MIN_G" ] \
    || die "可用内存只有 ${AVAIL_G} GiB，留给本轮的预算不足 ${MEM_MIN_G} GiB。先关掉占内存的程序再跑（硬跑会拖死整机）。"
command -v systemd-run >/dev/null 2>&1 && systemd-run --user --scope -q true >/dev/null 2>&1 \
    || die "本机无法用 systemd-run --user 建内存受限 scope；不在没有上限的情况下启动客户端。"
CPU_QUOTA="${ARSENAL_HEADLESS_CPU_PERCENT:-$(( $(nproc) * 60 ))}"
export LP_NUM_THREADS="${LP_NUM_THREADS:-6}"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -XX:MaxRAMPercentage=${ARSENAL_HEADLESS_HEAP_PERCENT:-38}"
GUARD_DIR="$(mktemp -d)"
trap 'rm -rf "$GUARD_DIR"' EXIT

# ---- 场景存在性守卫：属性名必须真在 validation 源集里被读 ---------------------------
for s in "${SCENARIOS[@]}"; do
    grep -rq "arsenalgraft\.$s" "$REPO/src/validation/java" \
        || die "场景 $s 在 src/validation 里找不到对应属性（arsenalgraft.$s）；确认拼写，或见 .claude/skills/mcmodheadless/SKILL.md"
done

# ---- 清掉旧结果，防陈旧 PASS ------------------------------------------------------
mkdir -p "$REPO/run/validation"
for s in "${SCENARIOS[@]}"; do rm -f "$REPO/run/validation/$s.json"; done

ARGS=(-Darsenalgraft.quickPlaySingleplayer="$WORLD")
PROPS=""
for s in "${SCENARIOS[@]}"; do
    ARGS+=("-Darsenalgraft.$s=true")
    PROPS="$PROPS $s"
done
[ -n "$GUI_SCALE" ] && ARGS+=("-Darsenalgraft.validationGuiScale=$GUI_SCALE")
[ "${#PROPS_EXTRA[@]}" -gt 0 ] && ARGS+=("${PROPS_EXTRA[@]}")

say "仓库: $REPO"
say "场景:$PROPS   存档: $WORLD   虚拟显示: :$DISP   超时: ${TIMEOUT}s"
say "日志: $LOG"
say "命令: LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -n $DISP ./gradlew runClient ${ARGS[*]} --console=plain --no-configuration-cache"

# ---- 跑（基础设施抖动可重试一次；场景判定绝不重试、绝不改判） ----------------------
# 环境事实：本机访问 sessionserver.mojang.com 会随机超时（与 github.com:443 同源的网络封锁），
# 客户端会因此以 255 退出。这类“没跑出判定”的失败重试一次；一旦产生了结果 JSON，
# 无论 PASS/FAIL 都直接采信（参考仓库对“闸门必须真会红”的要求，不许把红重试成绿）。
watch_memory() {
    local unit="$1" group avail
    set +e +u
    while sleep 3; do
        group="$(systemctl --user show -p ControlGroup --value "$unit" 2>/dev/null)"
        if [ -n "$group" ] && [ -r "/sys/fs/cgroup$group/memory.peak" ]; then
            cat "/sys/fs/cgroup$group/memory.peak" >"$GUARD_DIR/peak"
            awk '/^oom_kill /{print $2}' "/sys/fs/cgroup$group/memory.events" >"$GUARD_DIR/oom"
        fi
        avail="$(awk '/^MemAvailable:/{print int($2/1024)}' /proc/meminfo)"
        if [ "$avail" -lt "$FLOOR_MB" ]; then
            echo "$avail" >"$GUARD_DIR/aborted"
            systemctl --user kill --signal=KILL "$unit" 2>/dev/null
            return
        fi
    done
}

run_attempt() {
    set +e
    local unit="arsenal-headless-$$-$RANDOM"
    watch_memory "$unit.scope" &
    local watcher=$!
    LIBGL_ALWAYS_SOFTWARE=1 systemd-run --user --scope -q --unit="$unit" \
        -p MemoryMax="${MEM_MAX_G}G" -p MemorySwapMax=512M -p CPUQuota="${CPU_QUOTA}%" \
        nice -n 5 timeout --kill-after=30 "$TIMEOUT" \
        xvfb-run -n "$DISP" --server-args="-screen 0 1600x900x24 +extension GLX -nolisten tcp" \
        "$REPO/gradlew" -p "$REPO" runClient "${ARGS[@]}" --console=plain --no-configuration-cache \
        </dev/null >>"$LOG" 2>&1
    RC=$?
    kill "$watcher" 2>/dev/null
    wait "$watcher" 2>/dev/null
    set -e
}

verdict_count() {
    local n=0
    for s in "${SCENARIOS[@]}"; do [ -f "$REPO/run/validation/$s.json" ] && n=$((n + 1)); done
    echo "$n"
}

: >"$LOG"
run_attempt
ATTEMPT=1
if [ "$(verdict_count)" -eq 0 ] && [ "$RC" -ne 0 ]; then
    if grep -qa 'sessionserver.mojang.com' "$LOG"; then
        say "第 1 次未产生判定，且日志含 Mojang 会话服务器超时（本机网络抖动）——重试一次"
        run_attempt
        ATTEMPT=2
    fi
fi
if grep -qa 'sessionserver.mojang.com.*timed out' "$LOG"; then
    say "⚠ 本轮日志含 Mojang 会话服务器超时；若判定为 FAIL，需排除网络因素后再下结论"
fi

# ---- 收尾：只清自己这一个显示与本仓库的客户端 ---------------------------------------
pgrep -f "Xvfb :$DISP " >/dev/null 2>&1 && pkill -f "Xvfb :$DISP " 2>/dev/null || true
LEFT="$(pgrep -f "$REPO.*devlaunch.Main" 2>/dev/null || true)"
[ -n "$LEFT" ] && { say "清理残留客户端: $LEFT"; kill $LEFT 2>/dev/null || true; }

if [ -f "$GUARD_DIR/peak" ]; then
    say "内存峰值 $(awk '{printf "%.1f", $1/1073741824}' "$GUARD_DIR/peak") GiB / 上限 ${MEM_MAX_G} GiB"
fi
[ ! -f "$GUARD_DIR/aborted" ] \
    || die "整机可用内存跌到 $(cat "$GUARD_DIR/aborted") MiB，已只杀掉本轮（日志: $LOG）"
if [ -f "$GUARD_DIR/oom" ] && [ "$(cat "$GUARD_DIR/oom")" -gt 0 ] 2>/dev/null; then
    say "⚠ 本轮触发过内存上限（oom_kill=$(cat "$GUARD_DIR/oom")）；失败时先看内存而不是场景"
fi
if [ "$RC" -eq 124 ] || [ "$RC" -eq 137 ]; then
    die "超时 ${TIMEOUT}s 被强杀（日志尾部见 $LOG）"
fi
if [ "$RC" -ne 0 ] && [ "$(verdict_count)" -eq 0 ]; then
    die "gradle 退出码 $RC 且没有产生任何结果 JSON（第 ${ATTEMPT} 次尝试，日志见 $LOG）"
fi
[ "$RC" -eq 0 ] || say "gradle 退出码 $RC，但已有结果 JSON —— 以 JSON 判定为准（尝试次数 ${ATTEMPT}）"

# ---- 守卫③：结果 JSON 才是判据 ----------------------------------------------------
FAILED=0
for s in "${SCENARIOS[@]}"; do
    J="$REPO/run/validation/$s.json"
    if [ ! -f "$J" ]; then
        say "✗ $s: 没有结果文件 $J（场景没跑到 complete()）"
        FAILED=1
        continue
    fi
    if [ "$VERIFY" -eq 0 ]; then
        say "· $s: 已生成结果文件（--no-verify，未校验）"
        continue
    fi
    OUT="$(python3 - "$J" <<'PY'
import json, sys
d = json.load(open(sys.argv[1], encoding='utf-8'))
checks = d.get('checks') or []
bad = [c for c in checks if not c.get('passed')]
waiver = d.get('checksWaiver')
# 与 build.gradle 的结果契约同口径：空断言必须配非空豁免理由，否则本脚本会给出
# 比构建层更松的"假绿"（2026-10-09 加严只做在 build 层，这里补齐）。
vacuous = not checks and (waiver is None or str(waiver).strip() == '')
ok = d.get('status') == 'PASS' and d.get('completion') is True and not bad and not vacuous
print(('PASS' if ok else 'FAIL') + ' status=%s completion=%s checks=%d/%d%s' % (
    d.get('status'), d.get('completion'), len(checks) - len(bad), len(checks),
    ' waiver=空' if vacuous else ''))
if vacuous:
    print('   空断言且没写 checksWaiver 理由：本场景等于什么都没验')
if bad:
    for c in bad[:5]:
        print('   失败断言: %s — %s' % (c.get('name'), c.get('detail')))
PY
)"
    say "$([ "${OUT%% *}" = PASS ] && echo '✓' || echo '✗') $s: ${OUT#* }"
    [ "${OUT%% *}" = PASS ] || FAILED=1
done

[ "$FAILED" -eq 0 ] || die "有场景未通过（日志: $LOG）"
say "全部场景 PASS。日志: $LOG   截图: $REPO/run/screenshots/"
