#!/QOpenSys/usr/bin/sh
#
# start.sh - 在 IBM i（PASE / QShell）上启动 IBM i REST API
#
# 目录约定（均可通过环境变量覆盖）：
#   /home/ibmiapi/app      jar 所在目录
#   /home/ibmiapi/config   外部配置（application.yml、env.sh）
#   /home/ibmiapi/logs    日志目录
#   /home/ibmiapi/run     pid 文件目录
#
# 外部配置：
#   - application.yml 通过 --spring.config.additional-location 加载
#   - env.sh 里放数据库账号/密钥等环境变量（不要写进 application.yml）
#
# 注意：本脚本必须保持 LF 换行。
set -eu

APP_NAME="${APP_NAME:-ibmirestapi}"

APP_BASE="${APP_BASE:-/home/ibmiapi}"
APP_HOME="${APP_HOME:-$APP_BASE/app}"
CONFIG_DIR="${CONFIG_DIR:-$APP_BASE/config}"
LOG_DIR="${LOG_DIR:-$APP_BASE/logs}"
RUN_DIR="${RUN_DIR:-$APP_BASE/run}"

JAR_NAME="${JAR_NAME:-ibmirestapi-0.1.0-SNAPSHOT.jar}"

# 外部环境变量（数据库账号、client secret 等）。先加载，下面的默认值才可被覆盖。
if [ -f "$CONFIG_DIR/env.sh" ]; then
  # shellcheck disable=SC1090
  . "$CONFIG_DIR/env.sh"
fi

# IBM i 上 Java 11 的默认位置（5770-JV1）。
JAVA_HOME="${JAVA_HOME:-/QOpenSys/QIBM/ProdData/JavaVM/jdk11/64bit}"
JAVA_XMS="${JAVA_XMS:-256m}"
JAVA_XMX="${JAVA_XMX:-1024m}"
JAVA_OPTS="${JAVA_OPTS:-}"
SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-}"

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

JAR_PATH="$APP_HOME/$JAR_NAME"
OUT_LOG="$LOG_DIR/$APP_NAME.out.log"
ERR_LOG="$LOG_DIR/$APP_NAME.err.log"
PID_FILE="$RUN_DIR/$APP_NAME.pid"

if [ ! -x "$JAVA_HOME/bin/java" ]; then
  echo "ERROR: java not found at $JAVA_HOME/bin/java" >&2
  exit 1
fi
if [ ! -f "$JAR_PATH" ]; then
  echo "ERROR: jar not found: $JAR_PATH" >&2
  exit 1
fi

mkdir -p "$LOG_DIR" "$RUN_DIR"

# 记录 pid，供 stop.sh 先发 TERM 信号（exec 后 pid 不变）。
echo "$$" > "$PID_FILE"

echo "Starting $APP_NAME"
echo "  jar       : $JAR_PATH"
echo "  config    : $CONFIG_DIR"
echo "  logs      : $OUT_LOG / $ERR_LOG"
echo "  java      : $JAVA_HOME"
echo "  heap      : -Xms$JAVA_XMS -Xmx$JAVA_XMX"

cd "$APP_HOME"

set -- -Xms"$JAVA_XMS" -Xmx"$JAVA_XMX" \
  -Dfile.encoding=UTF-8 \
  -Djava.awt.headless=true \
  -jar "$JAR_PATH" \
  --spring.config.additional-location="file:$CONFIG_DIR/"

if [ -n "$SPRING_PROFILES_ACTIVE" ]; then
  set -- "$@" --spring.profiles.active="$SPRING_PROFILES_ACTIVE"
fi
if [ -n "$JAVA_OPTS" ]; then
  # 允许 JAVA_OPTS 带多个参数（如 "-XX:+HeapDumpOnOutOfMemoryError"）。
  # shellcheck disable=SC2086
  set -- $JAVA_OPTS "$@"
fi

# exec：java 进程直接替换 shell，作业结束时进程也随之结束。
exec "$JAVA_HOME/bin/java" "$@" >> "$OUT_LOG" 2>> "$ERR_LOG"
