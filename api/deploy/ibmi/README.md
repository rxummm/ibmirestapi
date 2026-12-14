# IBM i 部署脚本（ibmirestapi）

在 IBM i 7.5（PASE）上部署 / 升级 REST API 的脚本集合。

| 文件 | 作用 |
|---|---|
| `start.sh` | 启动 API：设置 Java 11、加载外部配置、配置堆大小、写日志 |
| `stop.sh` | 停止 API：先按 pid 发 TERM，再按作业名执行 `ENDJOB` |
| `upgrade.sh` | 升级：上传新 jar → 停旧 → 备份旧 jar → 替换 → 启动 |
| `service-commander.yaml` | Service Commander 示例（ibmirestapi、portal-backend） |

## 1. 目录约定

```
/home/ibmiapi/
├── app/                      # start.sh / stop.sh / jar
├── config/
│   ├── application.yml       # 外部配置（覆盖 jar 内默认值）
│   └── env.sh                # 数据库账号、密钥等环境变量
├── logs/                     # ibmirestapi.out.log / ibmirestapi.err.log
├── run/                      # ibmirestapi.pid
├── upload/                   # 新 jar 上传目录（upgrade.sh 使用）
└── app/backup/               # 旧 jar 备份
```

创建目录：

```
MKDIR '/home/ibmiapi/app'
MKDIR '/home/ibmiapi/config'
MKDIR '/home/ibmiapi/logs'
MKDIR '/home/ibmiapi/run'
MKDIR '/home/ibmiapi/upload'
```

## 2. 首次部署

1. 构建并上传 jar（NetServer / SFTP）到 `/home/ibmiapi/app/`。
2. 上传本目录脚本到 `/home/ibmiapi/app/`。
3. 准备 `/home/ibmiapi/config/application.yml`（见 `docs/DEPLOYMENT.md` 3.4）。
4. 准备 `/home/ibmiapi/config/env.sh`（权限 `600`，不要提交到仓库）：

   ```sh
   export IBMI_DB_USER='...'
   export IBMI_DB_PASS='...'
   export IBMI_CLIENT_IOPS_SECRET='...'
   ```

5. 赋可执行权限：

   ```
   chmod 755 /home/ibmiapi/app/start.sh /home/ibmiapi/app/stop.sh /home/ibmiapi/app/upgrade.sh
   chmod 600 /home/ibmiapi/config/env.sh
   ```

6. 提交为后台作业：

   ```
   SBMJOB CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/app/start.sh')) +
          JOB(IBMIAPI) JOBQ(QSYSNOMAX)
   ```

7. 验证：`WRKACTJOB` 查看 `IBMIAPI` 作业，或访问
   `http://<host>:8080/swagger-ui/index.html`。

## 3. 停止

```
/home/ibmiapi/app/stop.sh
```

默认按作业名 `IBMIAPI` 结束。若同一作业名有多个实例，可指定作业号和用户：

```
JOB_NAME=IBMIAPI JOB_USER=IBMIAPI JOB_NUMBER=123456 /home/ibmiapi/app/stop.sh
```

## 4. 升级与回滚

把新 jar 上传到 `/home/ibmiapi/upload/`（保持同名），然后：

```
/home/ibmiapi/app/upgrade.sh
# 或指定文件
/home/ibmiapi/app/upgrade.sh /home/ibmiapi/upload/ibmirestapi-0.1.0-SNAPSHOT.jar
```

- 旧 jar 备份在 `/home/ibmiapi/app/backup/`，默认保留最近 5 份（`KEEP_BACKUPS`）。
- 回滚：把备份 jar 拷回 `app/` 覆盖，再 `SBMJOB` 启动。

## 5. Service Commander（可选）

```
yum install service-commander
mkdir -p /QOpenSys/etc/sc/services
# 把 service-commander.yaml 拆成两个文件：
#   ibmirestapi.yaml
#   portal-backend.yaml
sc list
sc start ibmirestapi
sc check ibmirestapi
```

## 6. 可调环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `APP_BASE` | `/home/ibmiapi` | 基础目录 |
| `JAR_NAME` | `ibmirestapi-0.1.0-SNAPSHOT.jar` | jar 文件名 |
| `JAVA_HOME` | `/QOpenSys/QIBM/ProdData/JavaVM/jdk11/64bit` | Java 11 |
| `JAVA_XMS` / `JAVA_XMX` | `256m` / `1024m` | 堆大小 |
| `JAVA_OPTS` | 空 | 额外的 JVM 参数 |
| `SPRING_PROFILES_ACTIVE` | 空 | Spring profile |
| `JOB_NAME` | `IBMIAPI` | 作业名 |
| `DELAY` | `30` | `ENDJOB` 受控结束等待秒数 |

## 7. CRLF / LF 注意事项（重要）

IBM i 的 PASE shell 不接受 CRLF。若在 Windows 上编辑过脚本，上传后必须转成 LF，否则会出现
`\r: not found`、`syntax error` 之类的错误。

转换方法（任选其一）：

```powershell
# Windows 本地：Git 配置 core.autocrlf 后重新 checkout，或用 PowerShell 转换
$p = 'api\deploy\ibmi\start.sh'
(Get-Content $p -Raw) -replace "`r`n", "`n" | Set-Content $p -NoNewline
```

```sh
# IBM i 上
sed 's/\r$//' start.sh > start.sh.lf && mv start.sh.lf start.sh
# 或（若安装了 dos2unix）
dos2unix start.sh
```

检查：

```
od -c start.sh | head
# 行尾应只有 \n，不应出现 \r \n
```

仓库根目录 `.gitattributes` 已配置 `*.sh text eol=lf`，从 Git checkout 出来的脚本默认就是 LF。

## 8. 排查

| 现象 | 排查 |
|---|---|
| 作业立即结束 | `WRKJOB` 看作业日志；检查 `JAVA_HOME`、jar 路径、`err.log` |
| `\r` 相关错误 | 脚本是 CRLF，转成 LF |
| `ENDJOB` 失败 | `WRKACTJOB` 确认作业名/用户/作业号，必要时用 `ENDJOBABN` |
| 端口占用 | `NETSTAT *CNN` 查看 8080 是否被其他作业占用 |
| 内存不足 | 调大 `JAVA_XMX`，检查存储池 |
