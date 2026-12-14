# IBM i 备份与恢复（控制库）

## 1. 备份

`backup-control.sh` 用 `SAVOBJ` 备份控制库，把 SAVF 复制到 IFS，并只保留最近 N 份。

```sh
chmod 755 backup-control.sh
./backup-control.sh
```

| 变量 | 默认值 | 说明 |
|---|---|---|
| `CONTROL_LIB` | `IBMIAPI` | 要备份的控制库 |
| `BACKUP_DIR` | `/home/ibmiapi/backup` | IFS 备份目录 |
| `KEEP` | `7` | 保留份数 |
| `SAVF_LIB` | `QTEMP` | 临时 SAVF 所在库 |
| `SAVF_NAME` | `CTLSAVF` | 临时 SAVF 名 |

示例：备份 `CTLLIB`，保留 14 份：

```sh
CONTROL_LIB=CTLLIB KEEP=14 /home/ibmiapi/deploy/ibmi/backup-control.sh
```

定时备份（每天 02:00）：

```
ADDJOBSCDE JOB(BKUPCONTROL) +
  CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/deploy/ibmi/backup-control.sh')) +
  FRQ(*WEEKLY) SCDDATE(*NONE) SCDDAY(*ALL) SCDTIME('02:00:00') +
  JOBD(QGPL/QDFTJOBD) USER(IBMIAPI)
```

> 建议先把备份目录同步到离线介质或其他机器（`SAV` 到磁带、或 `scp` 到备份服务器）。

## 2. 恢复

恢复分两步：**IFS 备份文件 → SAVF**，再 **SAVF → 库**。

### 2.1 查看可用备份

```sh
ls -lt /home/ibmiapi/backup/*.savf
```

### 2.2 把备份拷回 SAVF

在 IBM i 命令行（或 `system` / QShell）：

```
CRTSAVF FILE(QTEMP/CTLSAVF) TEXT('restore control library')
CPYFRMSTMF FROMSTMF('/home/ibmiapi/backup/IBMIAPI-20261214-020000.savf') +
  TOMBR('/QSYS.LIB/QTEMP.LIB/CTLSAVF.FILE') MBROPT(*REPLACE) CVTDTA(*NONE)
```

### 2.3 恢复到库

先确认没有作业在用该库（例如先停 API）：

```
ENDJOB JOB(IBMIAPI) OPTION(*CNTRLD) DELAY(30)
```

恢复到原库（`RSTLIB` 默认会还原成保存时的库名）：

```
RSTOBJ OBJ(*ALL) SAVLIB(IBMIAPI) DEV(*SAVF) SAVF(QTEMP/CTLSAVF) MBROPT(*ALL) ALWOBJDIF(*ALL)
```

> `RSTOBJ ... MBROPT(*ALL)` 会覆盖已存在的对象。生产环境建议先恢复到临时库
> （`RSTLIB(IBMIAPI_TMP)`）核对内容，再在维护窗口切换到正式库。

恢复到另一个库名：

```
RSTLIB SAVLIB(IBMIAPI) DEV(*SAVF) SAVF(QTEMP/CTLSAVF) RSTLIB(IBMIAPI_RST)
```

恢复完成后：

```
DLTF FILE(QTEMP/CTLSAVF)
```

### 2.4 恢复后检查

- `DSPLIB IBMIAPI` 确认对象数量和修改时间；
- 检查控制表内容（`RUNSQL SELECT ...`）；
- 重新启动 API：`SBMJOB CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/app/start.sh')) JOB(IBMIAPI)`；
- 用接口或 Swagger 做一次冒烟验证。
