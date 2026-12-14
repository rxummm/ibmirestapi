# 部署指南

## 1. 组件与运行位置

| 组件 | 目录 | 运行位置 | 运行时 |
|---|---|---|---|
| REST API | `ibmirestapi/api` | IBM i（PASE）或任意 JVM 机器 | Java 11 |
| BFF | `ibmiops/ibmiops-backend` | 与 API 同机或独立机器 | Java 11 |
| 前端 | `ibmiops/ibmiops-frontend` | 静态文件（BFF 或 HTTP Server） | 浏览器 |
| MCP 适配器 | `ibmirestapi/mcp` | AI 客户端所在机器或 IBM i PASE | Node.js 22.17+ |

## 2. 本机开发

| 服务 | 目录 | 端口 | 访问 |
|---|---|---|---|
| REST API | `ibmirestapi/api` | 8080 | http://localhost:8080/swagger-ui/index.html |
| BFF | `ibmiops/ibmiops-backend` | 8081 | - |
| ibmiops 控制台 | `ibmiops/ibmiops-frontend` | 5173 | http://localhost:5173 |
| web 管理台 | `ibmirestapi/web` | 5174 | http://localhost:5174 |

```powershell
# 后端（各一个终端）
cd D:\AS400\ibmirestapi\api;            mvn spring-boot:run
cd D:\AS400\ibmiops\ibmiops-backend;    mvn spring-boot:run

# 前端（各一个终端）
cd D:\AS400\ibmiops\ibmiops-frontend;   npm run dev
cd D:\AS400\ibmirestapi\web;            npm run dev
```

默认配置里的 IBM i 服务器是 H2 mock，不需要真实机器。管理台登录：服务器 `US400CND`，mock 账号 `ADMIN1 / admin-pass` 或 `USER1 / user-pass`。通用测试账号 `ADMIN / 123` 在四台服务器上都可登录（正式上线前删除）。

## 3. 部署 API 到 IBM i

### 3.1 前置条件

- IBM i 7.5，已安装 Java 11（`5770-JV1`）
- PASE 可用（`CALL QP2TERM` 或 `STRQSH`）
- 专用用户（最小权限，禁止 `*ALLOBJ`）
- Db2 for i 的业务账号（只读/读写按需）
- 网络允许客户端访问 API 端口（默认 8080）

### 3.2 构建

```powershell
cd D:\AS400\ibmirestapi\api
mvn package
# 产物：target\ibmirestapi-0.1.0-SNAPSHOT.jar
```

### 3.3 上传与目录

通过 NetServer 共享或 SFTP 上传，并在 IBM i 上建目录：

```
MKDIR '/home/ibmiapi/app'
MKDIR '/home/ibmiapi/config'
MKDIR '/home/ibmiapi/logs'
```

```
/home/ibmiapi/app/ibmirestapi-0.1.0-SNAPSHOT.jar
/home/ibmiapi/config/application.yml
/home/ibmiapi/logs/
```

### 3.4 外部配置

`/home/ibmiapi/config/application.yml`（覆盖 jar 内默认值）：

```yaml
app:
  servers:
    US400CND:
      mock: false
      host: localhost
      # 显式覆盖 H2 的 jdbc-url，否则仍会用 mock 的 URL
      jdbc-url: "jdbc:as400://localhost;prompt=false;translate binary=true"
      username: ${IBMI_DB_USER}
      password: ${IBMI_DB_PASS}
      default-library: ORDERLIB
      capabilities: [core, orders]
      allowed-tables: [ORDERLIB.ORDERS]

logging:
  file:
    name: /home/ibmiapi/logs/ibmirestapi.log
```

凭据只放环境变量，不写进文件。

### 3.5 启动脚本

`/home/ibmiapi/start.sh`：

```sh
#!/QOpenSys/usr/bin/sh
export JAVA_HOME=/QOpenSys/QIBM/ProdData/JavaVM/jdk11/64bit
export PATH=$JAVA_HOME/bin:$PATH
export IBMI_DB_USER=...
export IBMI_DB_PASS=...
export IBMI_CLIENT_IOPS_SECRET=...

cd /home/ibmiapi/app
exec $JAVA_HOME/bin/java -Xms256m -Xmx1024m \
  -jar ibmirestapi-0.1.0-SNAPSHOT.jar \
  --spring.config.additional-location=file:/home/ibmiapi/config/
```

注意：`start.sh` 必须是 **LF 换行**（Windows 上编辑后要转换，否则 IBM i 上会报错）。

### 3.6 提交为后台作业

```
CRTJOBD JOBD(IBMIAPI/IBMIAPI) JOBQ(QSYSNOMAX) USER(IBMIAPI) TEXT('IBM i REST API')
SBMJOB CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/start.sh')) +
       JOB(IBMIAPI) JOBD(IBMIAPI/IBMIAPI)
```

开机自启可选：

- `ADDJOBSCDE` 添加计划作业；
- 子系统描述里加 autostart job entry；
- 或 Service Commander（`yum install service-commander`），定义 service 后 `sc start ibmirestapi`。

### 3.7 验证

```powershell
$t = (Invoke-RestMethod -Method Post -Uri "http://<IBM i 主机>:8080/api/v1/auth/token" `
  -ContentType "application/x-www-form-urlencoded" `
  -Body "grant_type=client_credentials&client_id=ibmiops&client_secret=...&scope=ibmi.read").access_token
Invoke-RestMethod -Uri "http://<IBM i 主机>:8080/api/v1/servers" -Headers @{ Authorization = "Bearer $t" }
```

排查：`WRKACTJOB` 找 `IBMIAPI` 作业，`WRKJOB` 看作业日志，或看 IFS 里的日志文件。

### 3.8 升级与回滚

1. 上传新 jar（可先叫 `ibmirestapi-new.jar`）。
2. `ENDJOB JOB(IBMIAPI)` 停止旧作业。
3. 替换 jar，重新 `SBMJOB`。
4. 出问题就换回旧 jar 重启。

### 3.9 脚本部署（推荐）

仓库里提供了一套可直接放到 IBM i 上使用的脚本：

| 文件 | 说明 |
|---|---|
| `api/deploy/ibmi/start.sh` | 启动（Java 11、外部配置、`-Xms/-Xmx`、日志） |
| `api/deploy/ibmi/stop.sh` | 停止（pid + 按作业名 `ENDJOB`） |
| `api/deploy/ibmi/upgrade.sh` | 升级（上传新 jar、停旧、备份旧 jar、启动） |
| `api/deploy/ibmi/service-commander.yaml` | Service Commander 示例（ibmirestapi、portal-backend） |
| `deploy/ibmi/backup-control.sh` | 控制库 `SAVOBJ` 备份 + 保留最近 N 份 |

简要步骤：

1. 在 IBM i 上建目录：`/home/ibmiapi/{app,config,logs,run,upload}`（`MKDIR`）。
2. 上传 jar 到 `app/`，上传脚本到 `app/`，并 `chmod 755 *.sh`。
3. 配置 `config/application.yml` 和 `config/env.sh`（凭据只放 env.sh，权限 600）。
4. 启动：

   ```
   SBMJOB CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/app/start.sh')) +
          JOB(IBMIAPI) JOBQ(QSYSNOMAX)
   ```

5. 升级：把新 jar 放到 `upload/`，执行 `/home/ibmiapi/app/upgrade.sh`。
6. 控制库备份：`/home/ibmiapi/deploy/ibmi/backup-control.sh`（恢复命令见 `deploy/ibmi/README.md`）。

脚本必须是 **LF 换行**；仓库 `.gitattributes` 已对 `*.sh` 设置 `eol=lf`。详细说明见
`api/deploy/ibmi/README.md` 与 `deploy/ibmi/README.md`。

## 4. 部署 BFF 与前端

- BFF 与 API 相同：Java 11 jar，默认端口 8081，`ibmi.api.base-url` 指向 API。
- 前端：`npm run build` 生成 `dist/`，两种托管方式：
  1. 拷到 IBM i HTTP Server 的站点目录；
  2. 或放进 BFF 的 `src/main/resources/static/` 由 BFF 同源托管（生产环境最简单，无需 CORS）。
- 开发时的 `/bff` 代理只在 Vite dev server 生效，生产要靠反向代理或同源托管。

## 5. 部署 MCP 适配器

- Node.js 22.17+（IBM i 上用 Open Source 的 Node 包）。
- `npm ci --omit=dev`，用 `node src/index.js`（stdio）由 AI 客户端拉起。
- 详细配置见 `MCP.md`。

## 6. 常见问题

| 现象 | 排查 |
|---|---|
| 作业启动即退出 | `WRKJOB` 看 Java 版本、`JAVA_HOME`、jar 路径 |
| 连接 IBM i 失败 | `mock` 是否已改 false、`jdbc-url` 是否仍指向 H2、主机/账号 |
| 端口不通 | IBM i 防火墙/包规则、API 绑定地址 |
| 内存不足 | 调整 `-Xmx`，检查存储池 |
| 权限错误 | 作业用户对 IFS 目录和 Db2 表的权限 |
| 脚本报 `\r` 错误 | `start.sh` 用了 CRLF，转成 LF |
