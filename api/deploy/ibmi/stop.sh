#!/QOpenSys/usr/bin/sh
#
# stop.sh - 停止 IBM i REST API
#
# 优先使用 start.sh 留下的 pid 文件发 TERM 信号，
# 然后按作业名使用 IBM i 的 ENDJOB 命令结束作业。
#
# 环境变量：
#   JOB_NAME    作业名，默认 IBMIAPI（SBMJOB 时使用的名字）
#   JOB_USER    作业用户，默认当前用户
#   JOB_NUMBER  作业号（可选；不填时 IBM i 会在所有作业中按作业名查找）
#   DELAY       受控结束等待秒数，默认 30
#
# 注意：本脚本必须保持 LF 换行。
set -eu

APP_NAME="${APP_NAME:-ibmirestapi}"
APP_BASE="${APP_BASE:-/home/ibmiapi}"
RUN_DIR="${RUN_DIR:-$APP_BASE/run}"

JOB_NAME="${JOB_NAME:-IBMIAPI}"
JOB_USER="${JOB_USER:-$(id -un)}"
JOB_NUMBER="${JOB_NUMBER:-}"
DELAY="${DELAY:-30}"

SYSTEM_CMD="${SYSTEM_CMD:-/QOpenSys/usr/bin/system}"
PID_FILE="$RUN_DIR/$APP_NAME.pid"

run_cl() {
  if [ -x "$SYSTEM_CMD" ]; then
    "$SYSTEM_CMD" "$1"
  else
    system "$1"
  fi
}

# 1) 如果有 pid 文件，先发 TERM，让 Spring Boot 有机会优雅关闭。
if [ -f "$PID_FILE" ]; then
  PID="$(cat "$PID_FILE" 2>/dev/null || true)"
  if [ -n "${PID:-}" ] && kill -0 "$PID" 2>/dev/null; then
    echo "Sending TERM to PID $PID ..."
    kill -TERM "$PID" 2>/dev/null || true
  fi
fi

# 2) 按作业名结束作业。JOB 只给名字时，IBM i 会在所有作业中搜索该名字。
if [ -n "$JOB_NUMBER" ]; then
  JOB_SPEC="$JOB_NUMBER/$JOB_USER/$JOB_NAME"
else
  JOB_SPEC="$JOB_NAME"
fi

echo "Ending job $JOB_SPEC (controlled, delay ${DELAY}s) ..."
if run_cl "ENDJOB JOB($JOB_SPEC) OPTION(*CNTRLD) DELAY(${DELAY})"; then
  echo "Job $JOB_SPEC ended (or end request accepted)."
else
  echo "Controlled end failed, trying OPTION(*IMMED) ..." >&2
  run_cl "ENDJOB JOB($JOB_SPEC) OPTION(*IMMED)" || \
    echo "WARNING: ENDJOB failed. Check WRKACTJOB / WRKJOB for $JOB_NAME." >&2
fi

rm -f "$PID_FILE"
