#!/QOpenSys/usr/bin/sh
#
# backup-control.sh - 在 IBM i 上备份控制库，并只保留最近 N 份
#
# 原理：
#   1. 在临时库（默认 QTEMP）创建 SAVF
#   2. SAVOBJ 把控制库整库保存到 SAVF
#   3. CPYTOSTMF 把 SAVF 复制到 IFS，文件名带时间戳
#   4. 删除超过保留份数的旧备份
#
# 用法：
#   backup-control.sh
#
# 环境变量：
#   CONTROL_LIB   控制库名，默认 IBMIAPI
#   BACKUP_DIR    IFS 备份目录，默认 /home/ibmiapi/backup
#   KEEP          保留份数，默认 7
#   SAVF_LIB      SAVF 所在库，默认 QTEMP
#   SAVF_NAME     SAVF 名，默认 CTLSAVF
#
# 恢复步骤见同目录 README.md。
#
# 注意：本脚本必须保持 LF 换行。
set -eu

CONTROL_LIB="${CONTROL_LIB:-IBMIAPI}"
BACKUP_DIR="${BACKUP_DIR:-/home/ibmiapi/backup}"
KEEP="${KEEP:-7}"
SAVF_LIB="${SAVF_LIB:-QTEMP}"
SAVF_NAME="${SAVF_NAME:-CTLSAVF}"

SYSTEM_CMD="${SYSTEM_CMD:-/QOpenSys/usr/bin/system}"

STAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_FILE="$BACKUP_DIR/${CONTROL_LIB}-${STAMP}.savf"

run_cl() {
  if [ -x "$SYSTEM_CMD" ]; then
    "$SYSTEM_CMD" "$1"
  else
    system "$1"
  fi
}

mkdir -p "$BACKUP_DIR"

echo "Backing up library $CONTROL_LIB -> $BACKUP_FILE"

# 每次使用新的 SAVF，避免残留旧内容。
run_cl "DLTF FILE(${SAVF_LIB}/${SAVF_NAME})" || true
run_cl "CRTSAVF FILE(${SAVF_LIB}/${SAVF_NAME}) TEXT('control library backup')"

# 整库保存。如果库不存在，SAVOBJ 会报错，脚本随 set -e 退出。
run_cl "SAVOBJ OBJ(*ALL) LIB(${CONTROL_LIB}) DEV(*SAVF) SAVF(${SAVF_LIB}/${SAVF_NAME})"

run_cl "CPYTOSTMF FROMMBR('/QSYS.LIB/${SAVF_LIB}.LIB/${SAVF_NAME}.FILE') TOSTMF('${BACKUP_FILE}') STMFOPT(*REPLACE) CVTDTA(*NONE)"

run_cl "DLTF FILE(${SAVF_LIB}/${SAVF_NAME})" || true

echo "Backup written: $BACKUP_FILE"

# 保留最近 KEEP 份（按修改时间倒序）。
set -- "$BACKUP_DIR"/"$CONTROL_LIB"-*.savf
if [ -e "$1" ] && [ "$#" -gt "$KEEP" ]; then
  ls -1t "$BACKUP_DIR"/"$CONTROL_LIB"-*.savf | tail -n +$((KEEP + 1)) | while read -r old; do
    rm -f "$old"
    echo "Removed old backup: $old"
  done
fi

echo "Done. Kept up to $KEEP backups in $BACKUP_DIR"
