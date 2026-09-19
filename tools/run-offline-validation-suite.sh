#!/usr/bin/env bash
# Arsenal Graft 离线验证套件
#
# 覆盖 docs/validation-standards.md 第 2 节（编译、单测与离线检查）的完整离线部分：
#   gradle build（真实 FML JUnit + compileValidationJavaGuard）
#   node 机械臂离线工具（kinematics / 视觉冒烟 / 渲染 / 运动与配色分析）
#   python 单测（tools/run-client-validation.py 的解析逻辑）
#   runCombatSimulator（战斗数值生态报告）
#
# 用法：
#   bash tools/run-offline-validation-suite.sh [证据目录]
# 默认证据目录：build/onboarding-evidence（build/ 已在 .gitignore 中）
#
# 退出码：0 = 全部步骤通过；1 = 至少一个步骤失败。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EVIDENCE="${1:-$ROOT/build/onboarding-evidence}"
JAVA_HOME_FALLBACK="/usr/lib/jvm/graalvm-jdk-21.0.10+8.1"

if [ -z "${JAVA_HOME:-}" ] && [ -d "$JAVA_HOME_FALLBACK" ]; then
  export JAVA_HOME="$JAVA_HOME_FALLBACK"
fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"

cd "$ROOT"
mkdir -p "$EVIDENCE"
: > "$EVIDENCE/suite.log"

FAILED=0
STEP_NAMES=()
STEP_STATUS=()

run_step() {
  local name="$1"
  shift
  local log="$EVIDENCE/$name.log"
  STEP_NAMES+=("$name")
  printf '\n===== %s =====\n$ %s\n' "$name" "$*" | tee -a "$EVIDENCE/suite.log"
  if "$@" > "$log" 2>&1; then
    STEP_STATUS+=("PASS")
    printf 'PASS %s -> %s\n' "$name" "$log" | tee -a "$EVIDENCE/suite.log"
  else
    local code=$?
    STEP_STATUS+=("FAIL($code)")
    FAILED=1
    printf 'FAIL %s (exit %s) -> %s\n' "$name" "$code" "$log" | tee -a "$EVIDENCE/suite.log"
    tail -n 30 "$log" | tee -a "$EVIDENCE/suite.log"
  fi
}

{
  echo "# Arsenal Graft 离线验证环境"
  date -Is
  echo
  uname -a
  echo
  echo "## Java"
  java -version 2>&1 || echo "java 不可用"
  echo "JAVA_HOME=${JAVA_HOME:-<unset>}"
  echo
  echo "## Node / Python"
  node --version 2>&1 || echo "node 不可用"
  python3 --version 2>&1 || echo "python3 不可用"
  echo
  echo "## 无头渲染依赖（实机场景需要）"
  command -v Xvfb || echo "Xvfb: 缺失"
  command -v glxinfo || echo "glxinfo: 缺失"
  command -v ffmpeg || echo "ffmpeg: 缺失"
  echo
  echo "## Git"
  git rev-parse --abbrev-ref HEAD 2>&1
  git rev-parse HEAD 2>&1
  git status --short 2>&1
  echo
  echo "## 磁盘"
  df -h "$ROOT" 2>&1
} > "$EVIDENCE/00-environment.txt" 2>&1

run_step 10-gradle-build "$ROOT/gradlew" --console=plain build
run_step 20-verify-kinematics node tools/verify-kinematics.cjs
run_step 21-mechanical-arm-visual-check node tools/mechanical-arm-visual-check.cjs
run_step 22-render-arm-hand node tools/render-arm.cjs mode=hand weapon=sword
run_step 23-render-arm-sheet node tools/render-arm.cjs mode=sheet style=1
run_step 24-analyze-arm-motion node tools/analyze-arm-motion.cjs
if [ -f "$ROOT/build/model-preview/arm-hand-sword.png" ]; then
  run_step 25-analyze-arm-palette node tools/analyze-arm-palette.cjs build/model-preview/arm-hand-sword.png
fi
run_step 40-python-tests python3 -X utf8 -m unittest discover -s src/test/python -p 'test_*.py' -v
run_step 50-combat-simulator "$ROOT/gradlew" --console=plain runCombatSimulator

# FML JUnit 结果必须看 XML 的真实执行数，不能只看 BUILD SUCCESSFUL。
python3 - "$ROOT" "$EVIDENCE" <<'PY' > "$EVIDENCE/60-junit-summary.txt" 2>&1
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET

root, evidence = sys.argv[1], sys.argv[2]
files = sorted(glob.glob(os.path.join(root, "build", "test-results", "test", "TEST-*.xml")))
total = failures = errors = skipped = 0
worst = []
for path in files:
    node = ET.parse(path).getroot()
    tests = int(node.get("tests", 0))
    bad = int(node.get("failures", 0)) + int(node.get("errors", 0))
    total += tests
    failures += int(node.get("failures", 0))
    errors += int(node.get("errors", 0))
    skipped += int(node.get("skipped", 0))
    if bad or int(node.get("skipped", 0)):
        worst.append({"suite": node.get("name"), "tests": tests, "failures": int(node.get("failures", 0)),
                      "errors": int(node.get("errors", 0)), "skipped": int(node.get("skipped", 0)),
                      "timestamp": node.get("timestamp")})
summary = {
    "classes": len(files),
    "methods": total,
    "failures": failures,
    "errors": errors,
    "skipped": skipped,
    "policy_budget": {"classes": 115, "methods": 810},
    "problem_suites": worst,
}
print(json.dumps(summary, ensure_ascii=False, indent=2))
PY

{
  echo "# 离线验证套件结果"
  date -Is
  echo
  echo "| 步骤 | 结果 |"
  echo "| --- | --- |"
  for i in "${!STEP_NAMES[@]}"; do
    echo "| ${STEP_NAMES[$i]} | ${STEP_STATUS[$i]} |"
  done
  echo
  echo "## FML JUnit 实际结果"
  echo '```json'
  cat "$EVIDENCE/60-junit-summary.txt"
  echo '```'
  echo
  if [ "$FAILED" -eq 0 ]; then
    echo "套件结论：全部通过。"
  else
    echo "套件结论：存在失败步骤，见上方表格与对应日志。"
  fi
} > "$EVIDENCE/70-summary.md" 2>&1

cat "$EVIDENCE/70-summary.md"
exit "$FAILED"
