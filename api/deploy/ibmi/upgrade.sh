#!/QOpenSys/usr/bin/sh
#
# upgrade.sh - 升级 IBM i REST API
#
# 流程：校验新 jar -> 停止旧作业 -> 备份旧 jar -> 替换 -> 重新提交启动作业
#
# 用法：
#   upgrade.sh [新 jar 路径]
#   不传参数时使用 $UPLOAD_DIR/$JAR_NAME（默认 /home/ibmiapi/upload/...）。
#
# 环境变量：
#   APP_BASE     基础目录，默认 /home/ibmiapi
#   JAR_NAME     目标 jar 名，默认 ibmirestapi-0.1.0-SNAPSHOT.jar
#   UPLOAD_DIR   新 jar 上传目录，默认 $APP_BASE/upload
#   KEEP_BACKUPS 保留的旧 jar 份数，默认 5
#   USE_SC=1     如果有 service-commander，用 sc restart 而不是 SBMJOB
#
# 注意：本脚本必须保持 LF 换行。
set -eu

APP_NAME="${APP_NAME:-ibmirestapi}"
APP_BASE="${APP_BASE:-/home/ibmiapi}"
APP_HOME="${APP_HOME:-$APP_BASE/app}"
UPLOAD_DIR="${UPLOAD_DIR:-$APP_BASE/upload}"
BACKUP_DIR="${BACKUP_DIR:-$APP_HOME/backup}"

JAR_NAME="${JAR_NAME:-ibmirestapi-0.1.0-SNAPSHOT.jar}"
KEEP_BACKUPS="${KEEP_BACKUPS:-5}"

JOB_NAME="${JOB_NAME:-IBMIAPI}"
SYSTEM_CMD="${SYSTEM_CMD:-/QOpenSys/usr/bin/system}"

NEW_JAR="${1:-$UPLOAD_DIR/$JAR_NAME}"
TARGET_JAR="$APP_HOME/$JAR_NAME"
STAMP="$(date +%Y%m%d-%H%M%S)"

die() {
  echo "ERROR: $*" >&2
  exit 1
}

[ -f "$NEW_JAR" ] || die "new jar not found: $NEW_JAR"
[ -f "$APP_HOME/start.sh" ] || die "start.sh not found in $APP_HOME"
[ -f "$APP_HOME/stop.sh" ] || die "stop.sh not found in $APP_HOME"

echo "Upgrade $APP_NAME"
echo "  new jar : $NEW_JAR"
echo "  target  : $TARGET_JAR"

# 1) 停止旧作业（不存在时 stop.sh 也不会中断升级）。
echo "Stopping old job ..."
"$APP_HOME/stop.sh" || echo "WARNING: stop.sh returned non-zero, continue anyway." >&2

# 2) 备份旧 jar，并只保留最近 KEEP_BACKUPS 份。
if [ -f "$TARGET_JAR" ]; then
  mkdir -p "$BACKUP_DIR"
  BACKUP_JAR="$BACKUP_DIR/${JAR_NAME%.jar}-$STAMP.jar"
  cp -p "$TARGET_JAR" "$BACKUP_JAR"
  echo "Backed up old jar to $BACKUP_JAR"

  set -- "$BACKUP_DIR"/"${JAR_NAME%.jar}"-*.jar
  if [ -e "$1" ] && [ "$#" -gt "$KEEP_BACKUPS" ]; then
    ls -1t "$BACKUP_DIR"/"${JAR_NAME%.jar}"-*.jar | tail -n +$((KEEP_BACKUPS + 1)) | while read -r old; do
      rm -f "$old"
      echo "Removed old backup $old"
    done
  fi
fi

# 3) 替换 jar（先写临时文件再 mv，避免中断后留下半个 jar）。
cp "$NEW_JAR" "$TARGET_JAR.new"
mv "$TARGET_JAR.new" "$TARGET_JAR"
echo "Installed $TARGET_JAR"

# 4) 重新启动。
if [ "${USE_SC:-0}" = "1" ] && command -v sc >/dev/null 2>&1; then
  echo "Starting with service-commander ..."
  sc start "$APP_NAME"
else
  echo "Submitting start job $JOB_NAME ..."
  "$SYSTEM_CMD" "SBMJOB CMD(CALL PGM(QP2SHELL) PARM('$APP_HOME/start.sh')) JOB($JOB_NAME) JOBQ(QSYSNOMAX)"
fi

echo "Upgrade done. Check WRKACTJOB and $APP_BASE/logs/."
echo "Rollback: cp $BACKUP_DIR/<old>.jar $TARGET_JAR && $APP_HOME/start.sh (via SBMJOB)"
