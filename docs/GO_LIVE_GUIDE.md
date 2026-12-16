# 上线部署指南（以部署到 US400CND 为例）

> 日期：2026-12-15
> 目标：把 `ibmirestapi`（API）、`ibmiportal`（门户 BFF + 前端）、`ibmirestapi/web`（管理台）部署到 IBM i 并上线。
> 配套文档：`DEPLOYMENT.md`（细节步骤）、`CONTROL_DB_REFERENCE.md`（控制库表与示例数据）、`PRODUCTION_CHECKLIST.md`、`SECURITY`（见 `api/SECURITY.md`）。

> ⚠️ 本文出现的用户名和密码（`CNDAPIUSR/CND123` 等）**只是示例**，不是真实凭据。生产必须使用真实值，并通过环境变量或密钥管理注入，绝不能提交到仓库。

## 0. 目标架构

```
IBM i US400CND（API 与门户 BFF 部署在这里）
├── ibmirestapi API       :8080   ← 连接四台 IBM i
│     ├── 本机 US400CND    CNDAPIUSR
│     ├── US400CN          CNAPIUSR
│     ├── US400HKD         HKDAPIUSR
│     └── US400HK          HKAPIUSR
├── portal-backend (BFF)  :8082   ← 门户前端代理
├── 控制库 IBMIADMIN              ← 菜单/授权/客户端/申请/偏好…
└── 审计库（可与控制库同库）        ← AUDIT_LOG

浏览器
├── 管理台 5174（静态文件，由 IHS/HTTP Server 托管）
└── 用户门户 5175（静态文件，可由 IHS 或 BFF 托管）
```

## 1. 前置条件

| 项 | 要求 |
|---|---|
| IBM i | 7.5，已装 Java 11（`5770-JV1`）、PASE（`CALL QP2TERM`） |
| Java PTF | 安装最新 Java 组 PTF |
| 用户 profile | 服务账号、控制库账号、审计库账号、管理员账号 |
| Db2 for i | 业务库账号有表权限；控制库/审计库账号有建表权限 |
| IFS | 应用目录、配置目录、日志目录、密钥文件目录 |
| 网络 | 客户端能访问 8080 / 8082 / 5174 / 5175 |
| 前端 | 一台 Windows 或 Linux 构建机（Node 22+）或直接在 IBM i PASE 构建 |

## 2. 阶段一：IBM i 准备

### 2.1 用户 profile（示例）
```
CRTUSRPRF USRPRF(CNDAPIUSR)  TEXT('API service CND')  USRCLS(*USER)
CRTUSRPRF USRPRF(CNAPIUSR)   TEXT('API service CN')
CRTUSRPRF USRPRF(HKDAPIUSR)  TEXT('API service HKD')
CRTUSRPRF USRPRF(HKAPIUSR)   TEXT('API service HK')
CRTUSRPRF USRPRF(IBMIAPI)    TEXT('API runtime user')
```
说明：
- `*APIUSR` 是 **JDBC 服务账号**，不是登录用户；
- 运行 API 的作业用户（`IBMIAPI`）与连接数据库的服务账号可以不同；
- 不要给 `*ALLOBJ`，按需授权业务库的 `*USE` / `*OBJOPR` / `*READ` / `*ADD` / `*UPD` / `*DLT`。

### 2.2 IFS 目录
```
MKDIR '/home/ibmiapi/app'
MKDIR '/home/ibmiapi/config'
MKDIR '/home/ibmiapi/logs'
MKDIR '/home/ibmiapi/secrets'
MKDIR '/home/ibmiapi/attachments'
CHGAUT OBJ('/home/ibmiapi') USER(IBMIAPI) DTAAUT(*RWX) OBJAUT(*ALL)
```
脚本与密钥文件权限 700：
```sh
chmod 700 /home/ibmiapi/start.sh /home/ibmiapi/secrets/jwt-keys.properties
```

### 2.3 控制库 / 审计库
在 IBM i 上创建库（或复用已有库）：
```
CRTLIB LIB(IBMIADMIN) TEXT('IBM i REST API control database')
```
控制库与审计库可以是同一个库，也可以是两个库。应用第一次启动时会自动建表（需要建表权限）。

## 3. 阶段二：构建与上传

在构建机：
```powershell
# API
cd D:\AS400\ibmirestapi\api
mvn -B clean package

# 门户 BFF
cd D:\AS400\ibmiportal\portal-backend
mvn -B clean package

# 管理台 / 门户前端
cd D:\AS400\ibmirestapi\web;     npm ci; npm run build
cd D:\AS400\ibmiportal\portal-frontend; npm ci; npm run build
```

上传到 IFS：
```
/home/ibmiapi/app/ibmirestapi-0.1.0-SNAPSHOT.jar
/home/ibmiapi/app/portal-backend-0.1.0-SNAPSHOT.jar
/home/ibmiapi/web-dist/           (管理台 dist)
/home/ibmiapi/portal-dist/        (门户 dist)
```
（可用 NetServer 共享、SFTP 或 FTP。）

## 4. 阶段三：外部配置

`/home/ibmiapi/config/application.yml`（会覆盖 jar 内默认值）：

```yaml
app:
  # ---- 四台 IBM i 的连接（凭证来自环境变量）----
  servers:
    US400CND:
      mock: false
      host: localhost
      jdbc-url: "jdbc:as400://localhost;prompt=false;translate binary=true"
      username: ${US400CND_DB_USER}
      password: ${US400CND_DB_PASS}
      default-library: ORDERLIB
      capabilities: [core, orders, calendar]
      allowed-tables: [ORDERLIB.ORDERS, ORDERLIB.CALENDAR]
    US400CN:
      mock: false
      host: 10.0.0.21
      jdbc-url: "jdbc:as400://10.0.0.21;prompt=false;translate binary=true"
      username: ${US400CN_DB_USER}
      password: ${US400CN_DB_PASS}
      capabilities: [core]
    US400HKD:
      mock: false
      host: 10.0.0.12
      jdbc-url: "jdbc:as400://10.0.0.12;prompt=false;translate binary=true"
      username: ${US400HKD_DB_USER}
      password: ${US400HKD_DB_PASS}
      capabilities: [core, customers]
      allowed-tables: [CUSTLIB.CUSTOMERS]
    US400HK:
      mock: false
      host: 10.0.0.22
      jdbc-url: "jdbc:as400://10.0.0.22;prompt=false;translate binary=true"
      username: ${US400HK_DB_USER}
      password: ${US400HK_DB_PASS}
      capabilities: [core]

  # ---- 控制库 / 审计库 ----
  control:
    jdbc-url: "jdbc:as400://localhost;currentSchema=IBMIADMIN;prompt=false;translate binary=true"
    username: ${CONTROL_DB_USER}
    password: ${CONTROL_DB_PASS}
  audit:
    jdbc-url: "jdbc:as400://localhost;currentSchema=IBMIADMIN;prompt=false;translate binary=true"
    username: ${AUDIT_DB_USER}
    password: ${AUDIT_DB_PASS}

  # ---- 安全 ----
  security:
    strict: true
    jwt:
      key-store: /home/ibmiapi/secrets/jwt-keys.properties
    clients:
      - id: ibmiops
        secret: ${IBMI_CLIENT_IOPS_SECRET}   # 必须是 BCrypt 哈希
        scopes: [ibmi.read, orders.read, orders.write, customers.read, calendar.read, calendar.write]
        servers: [US400CND, US400HKD, US400CN, US400HK]
```

注意事项：

1. **必须覆盖 `jdbc-url`**：基础配置里是 H2 地址，不覆盖就不会连 Db2 for i。
2. `strict: true`（prod profile 已设置）会拒绝启动的情况：仍有 mock 服务器、mock 鉴权、H2 控制库/审计库、明文 client secret、没有 JWT 密钥。
3. **暂时不要把服务器注册表放进 `IBMI_SERVER`**：当前 `ControlRepository` 会用库里的行整体替换 yml 配置，而该表没有账号/密码列，会导致凭证丢失（见 `PERMISSION_MODEL.md` §7）。在方案 C 或 `PASSWORD_REF` 实现之前，保持 `IBMI_SERVER` 为空。
4. client secret 必须是 BCrypt（`$2a$` / `$2b$` / `$2y$`）。可用 `htpasswd -bnBC 12 "" "your-secret" | tr -d ':\n'` 生成。
5. **jt400 的非 SQL 能力**（`ProgramCall`、`CommandCall`、IFS 读写等）与 JDBC 使用同一份服务器账号配置（`app.servers.<ID>.username/password`，由环境变量注入），不要硬编码。`CommandCall` 必须使用命令白名单，不能接受任意命令字符串。
6. 连接池与 jt400 会话最终都受 IBM i 对象权限约束：服务账号对业务库、程序、命令的权限需要在 IBM i 上单独授权。
7. 远程服务器的 JDBC URL 建议启用 SSL（`secure=true`），需要 IBM i 侧的证书配置。

## 5. 阶段四：环境变量与启动脚本

### 5.1 `/home/ibmiapi/start.sh`（PASE，推荐）

```sh
#!/QOpenSys/usr/bin/sh
set -e

# ---- Java ----
export JAVA_HOME=/QOpenSys/QBM/ProdData/JavaVM/jdk11/64bit
export PATH="$JAVA_HOME/bin:$PATH"

# ---- 应用目录 ----
export APP_HOME=/home/ibmiapi/app
export APP_CONFIG=/home/ibmiapi/config
export APP_LOGS=/home/ibmiapi/logs
export SPRING_PROFILES_ACTIVE=prod

# ---- 四台 IBM i 服务账号（示例值，生产请换成真实值）----
export US400CND_DB_USER=CNDAPIUSR
export US400CND_DB_PASS=CND123
export US400CN_DB_USER=CNAPIUSR
export US400CN_DB_PASS=CN123
export US400HKD_DB_USER=HKDAPIUSR
export US400HKD_DB_PASS=HKD123
export US400HK_DB_USER=HKAPIUSR
export US400HK_DB_PASS=HK123

# ---- 控制库 / 审计库 ----
export CONTROL_DB_USER=IBMIADMIN
export CONTROL_DB_PASS=CHANGE_ME
export AUDIT_DB_USER=IBMIADMIN
export AUDIT_DB_PASS=CHANGE_ME

# ---- client secret（BCrypt）----
export IBMI_CLIENT_IOPS_SECRET='$2a$12$...'

# ---- 运行 ----
exec "$JAVA_HOME/bin/java" \
  -Xms256m -Xmx1024m \
  -Dfile.encoding=UTF-8 \
  -jar "$APP_HOME/ibmirestapi-0.1.0-SNAPSHOT.jar" \
  --spring.config.additional-location="file:$APP_CONFIG/"
```

（上面的 `JAVA_HOME` 实际路径是 `/QOpenSys/QIBM/ProdData/JavaVM/jdk11/64bit`，请以机器上的实际路径为准。）

### 5.2 CL 提交（5250）

```
/* 设置作业级环境变量 */
ADDENVVAR ENVVAR('US400CND_DB_USER') VALUE('CNDAPIUSR') LEVEL(*JOB)
ADDENVVAR ENVVAR('US400CND_DB_PASS') VALUE('CND123')    LEVEL(*JOB)
ADDENVVAR ENVVAR('US400CN_DB_USER')  VALUE('CNAPIUSR')  LEVEL(*JOB)
ADDENVVAR ENVVAR('US400CN_DB_PASS')  VALUE('CN123')     LEVEL(*JOB)
ADDENVVAR ENVVAR('US400HKD_DB_USER') VALUE('HKDAPIUSR') LEVEL(*JOB)
ADDENVVAR ENVVAR('US400HKD_DB_PASS') VALUE('HKD123')    LEVEL(*JOB)
ADDENVVAR ENVVAR('US400HK_DB_USER')  VALUE('HKAPIUSR')  LEVEL(*JOB)
ADDENVVAR ENVVAR('US400HK_DB_PASS')  VALUE('HK123')     LEVEL(*JOB)

/* 提交作业 */
SBMJOB CMD(CALL PGM(QP2SHELL) PARM('/home/ibmiapi/start.sh')) +
       JOB(IBMIAPI) JOBD(QGPL/QDFTJOBD)
```

更稳妥的方式：把这些 `ADDENVVAR` 放进启动 CL 程序或 Service Commander 配置，而不是在命令行里输入密码。

### 5.3 Windows 开发环境（BAT）

```bat
@echo off
set US400CND_DB_USER=sa
set US400CND_DB_PASS=
set CONTROL_DB_USER=sa
set CONTROL_DB_PASS=
cd /d D:\AS400\ibmirestapi\api
java -jar target\ibmirestapi-0.1.0-SNAPSHOT.jar
```

## 6. 阶段五：启动与验证

```sh
# 启动
SBMJOB ...（见 5.2）

# 健康检查（IBM i 上的 PASE 或任意客户端）
curl -s http://localhost:8080/actuator/health
# {"status":"UP"}

# 登录并查服务器
curl -s -X POST http://localhost:8080/api/v1/admin/auth/login \
  -H "Content-Type: application/json" \
  -d '{"serverId":"US400CND","username":"ADMIN","password":"..."}'
```

检查：
- 作业日志 `WRKJOB IBMIAPI`；
- 日志文件 `/home/ibmiapi/logs/`；
- 控制库已建表（`SCHEMA_VERSION` 有记录）；
- 生产环境 Swagger 默认关闭（`SWAGGER_ENABLED=false`）。

## 7. 阶段六：初始化数据

1. 管理员登录管理台，给 `EVERYONE` / `GROUP` 配置基线授权（`MENU` + `ACCESS_GRANT`），见 `CONTROL_DB_REFERENCE.md`。
2. 配置审批人（`ACCESS_APPROVER`）。
3. 需要 AI 客户端时，配置 `ai-agent` client 与 scope。
4. 门户用户可以使用 `/access` 申请菜单权限。

## 8. 阶段七：部署前端

```sh
# 管理台（静态）
# 把 web/dist 放到 IHS 站点，例如 /www/ibmi/htdocs/admin/
# 门户前端
# 把 portal-frontend/dist 放到 /www/ibmi/htdocs/portal/
```

门户 BFF 启动：
```sh
export PORTAL_COOKIE_SECURE=true
export PORTAL_ALLOWED_ORIGINS=https://your-host
export PORTAL_CORS_ALLOWED_ORIGINS=https://your-host
export IBMI_API_BASE_URL=http://localhost:8080
/java 路径... -jar /home/ibmiapi/app/portal-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=prod
```

## 9. 阶段八：备份、监控、升级、回滚

- **备份**：`deploy/ibmi/backup-control.sh`（`SAVOBJ` 控制库，保留最近 N 份）。
- **监控**：`/actuator/health`、`/actuator/prometheus`，或 Zabbix/Nagios 检查端口与健康接口；告警规则见 `deploy/monitoring/`。
- **升级**：`api/deploy/ibmi/upgrade.sh`（备份旧 jar → 停 → 换 → 启）。
- **回滚**：把备份的 jar 换回并重启；控制库迁移是向前兼容的，回滚应用前请确认迁移版本。

## 10. 上线检查清单

- [ ] `prod` profile 启动，`strict=true`
- [ ] 无 mock 服务器、无 mock 鉴权
- [ ] JWT key-store 已配置且重启后复用
- [ ] client secret 全为 BCrypt
- [ ] 控制库/审计库指向 Db2 for i，URL 带 `currentSchema`
- [ ] 四个服务账号可连接各自服务器
- [ ] `IBMI_SERVER` 保持为空（避免凭证丢失）
- [ ] 删除测试账号（`ADMIN/123`、`QSECOFR/qsecofr-pass`）
- [ ] Swagger 关闭
- [ ] HTTPS + 安全 Cookie
- [ ] 备份作业已配置
- [ ] 健康检查 `UP`，登录与查询实测通过

## 11. 已知限制

- 控制库 `IBMI_SERVER` 没有账号/密码列，服务器注册表暂不能完全迁库（见 §4 注意事项）。
- 附件 IFS 存储已实现但未在真实 IBM i 验证。
- 连接池 reload 不会重建控制库/审计库连接。
- 原生 JDBC（作业身份）只可能适用于本机，远程三台仍需密码。
