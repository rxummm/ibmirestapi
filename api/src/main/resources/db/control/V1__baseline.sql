-- IBM i 控制库表结构（Db2 for i / H2 MODE=DB2）-- 基线版本 V1。
-- 目标库：IBM i 上的控制库，例如 IBMIADMIN
-- 约定：对象名大写；CHAR(1) 表示布尔（Y/N）；时间用 TIMESTAMP。
-- 由 ControlSchemaService 按版本执行，已执行的版本记录在 SCHEMA_VERSION。
-- 注意：AUDIT_LOG 及其索引由 AuditService 在审计库中自动创建，此处不再重复。

-- ============================================================
-- 1. 服务器注册表
-- ============================================================
CREATE TABLE IBMI_SERVER (
  SERVER_ID       VARCHAR(20)  NOT NULL,
  DESCRIPTION     VARCHAR(120),
  HOST            VARCHAR(120),
  PORT            INT,
  DEFAULT_LIBRARY VARCHAR(20),
  MOCK            CHAR(1)      DEFAULT 'N',
  POOL_SIZE       INT          DEFAULT 3,
  JDBC_URL        VARCHAR(300),
  ENABLED         CHAR(1)      DEFAULT 'Y',
  CREATED_AT      TIMESTAMP,
  UPDATED_AT      TIMESTAMP,
  PRIMARY KEY (SERVER_ID)
);

CREATE TABLE IBMI_SERVER_CAPABILITY (
  SERVER_ID  VARCHAR(20) NOT NULL,
  CAPABILITY VARCHAR(40) NOT NULL,
  PRIMARY KEY (SERVER_ID, CAPABILITY)
);

CREATE TABLE IBMI_SERVER_TABLE (
  SERVER_ID    VARCHAR(20) NOT NULL,
  LIBRARY_NAME VARCHAR(20) NOT NULL,
  TABLE_NAME   VARCHAR(40) NOT NULL,
  PRIMARY KEY (SERVER_ID, LIBRARY_NAME, TABLE_NAME)
);

-- ============================================================
-- 2. 调用方（client）
-- ============================================================
CREATE TABLE API_CLIENT (
  CLIENT_ID   VARCHAR(80)  NOT NULL,
  SECRET_HASH VARCHAR(100),
  ENABLED     CHAR(1)      DEFAULT 'Y',
  CREATED_AT  TIMESTAMP,
  UPDATED_AT  TIMESTAMP,
  PRIMARY KEY (CLIENT_ID)
);

CREATE TABLE API_CLIENT_SCOPE (
  CLIENT_ID  VARCHAR(80) NOT NULL,
  SCOPE_NAME VARCHAR(60) NOT NULL,
  PRIMARY KEY (CLIENT_ID, SCOPE_NAME)
);

CREATE TABLE API_CLIENT_SERVER (
  CLIENT_ID VARCHAR(80) NOT NULL,
  SERVER_ID VARCHAR(20) NOT NULL,
  PRIMARY KEY (CLIENT_ID, SERVER_ID)
);

-- ============================================================
-- 3. 菜单与授权（C 方案）
-- ============================================================

CREATE TABLE MENU (
  MENU_KEY   VARCHAR(60)  NOT NULL,
  PARENT_KEY VARCHAR(60),
  TITLE_KEY  VARCHAR(120) NOT NULL,
  PATH       VARCHAR(120),
  ICON       VARCHAR(40),
  SORT_NO    INT          DEFAULT 0,
  ZONE       VARCHAR(16)  DEFAULT 'WORK',
  ENABLED    CHAR(1)      DEFAULT 'Y',
  PRIMARY KEY (MENU_KEY)
);

-- 授权唯一真源：一个主体对一个菜单只有一行。
-- CAP: USE（可用）| VIEW（可见但需授权）| NONE（隐藏/封禁）
CREATE TABLE ACCESS_GRANT (
  ID           VARCHAR(36) NOT NULL,
  SUBJECT_TYPE VARCHAR(16) NOT NULL,
  SUBJECT_ID   VARCHAR(80) NOT NULL,
  MENU_KEY     VARCHAR(60) NOT NULL,
  CAP          VARCHAR(8)  NOT NULL,
  SOURCE       VARCHAR(16) NOT NULL,
  STATUS       VARCHAR(16) DEFAULT 'ACTIVE',
  REASON       VARCHAR(255),
  EXPIRY_AT    TIMESTAMP,
  CREATED_AT   TIMESTAMP,
  UPDATED_AT   TIMESTAMP,
  PRIMARY KEY (ID),
  UNIQUE (SUBJECT_TYPE, SUBJECT_ID, MENU_KEY)
);

-- 菜单权限申请单
CREATE TABLE ACCESS_REQUEST (
  ID           VARCHAR(36)  NOT NULL,
  USERNAME     VARCHAR(10)  NOT NULL,
  SERVER_ID    VARCHAR(20)  NOT NULL,
  MENU_KEY     VARCHAR(60)  NOT NULL,
  REASON       VARCHAR(500) NOT NULL,
  STATUS       VARCHAR(16)  DEFAULT 'PENDING',
  APPROVER     VARCHAR(10),
  APPROVE_NOTE VARCHAR(500),
  GRANT_ID     VARCHAR(36),
  CREATED_AT   TIMESTAMP,
  DECIDED_AT   TIMESTAMP,
  PRIMARY KEY (ID)
);

-- 审批人名单：配置后只有命中的管理员可以批准/拒绝申请。
-- SCOPE_TYPE: ALL（全部）| ZONE（按菜单 ZONE）| GROUP（按菜单归属组）
CREATE TABLE ACCESS_APPROVER (
  ID         VARCHAR(36)  NOT NULL,
  SCOPE_TYPE VARCHAR(16)  NOT NULL,
  SCOPE_ID   VARCHAR(128) NOT NULL,
  USERNAME   VARCHAR(80)  NOT NULL,
  ENABLED    CHAR(1)      DEFAULT 'Y',
  REMARK     VARCHAR(255),
  CREATED_AT TIMESTAMP,
  PRIMARY KEY (ID),
  UNIQUE (SCOPE_TYPE, SCOPE_ID, USERNAME)
);

-- 通知中心：审批结果等站内消息，按登录用户读取。
CREATE TABLE NOTIFICATION (
  ID         VARCHAR(36)  NOT NULL,
  USERNAME   VARCHAR(80)  NOT NULL,
  TITLE      VARCHAR(120),
  CONTENT    VARCHAR(500),
  LINK       VARCHAR(255),
  READ_FLAG  CHAR(1)      DEFAULT 'N',
  CREATED_AT TIMESTAMP,
  PRIMARY KEY (ID)
);

-- ============================================================
-- 4. 登录失败限流（多节点共享；应用不可用时回退到内存实现）
-- ============================================================
CREATE TABLE LOGIN_ATTEMPT (
  ID           VARCHAR(36)  NOT NULL,
  SUBJECT      VARCHAR(120) NOT NULL,
  ATTEMPT_TIME TIMESTAMP    NOT NULL,
  PRIMARY KEY (ID)
);

CREATE INDEX IDX_LOGIN_ATTEMPT ON LOGIN_ATTEMPT (SUBJECT, ATTEMPT_TIME);

-- ============================================================
-- 4b. 权限纪元（ACCESS_GRANT / MENU 变更后 +1，用于令牌即时失效）
-- ============================================================
CREATE TABLE ACCESS_EPOCH (
  ID    VARCHAR(10) NOT NULL,
  EPOCH BIGINT,
  PRIMARY KEY (ID)
);

-- ============================================================
-- 4c. 幂等键（24 小时内同一 client + key 只处理一次）
-- ============================================================
CREATE TABLE IDEMPOTENCY_KEY (
  CLIENT_ID   VARCHAR(80)  NOT NULL,
  KEY_VALUE   VARCHAR(200) NOT NULL,
  METHOD      VARCHAR(10),
  PATH        VARCHAR(255),
  CREATED_AT  TIMESTAMP,
  STATUS_CODE INT,
  PRIMARY KEY (CLIENT_ID, KEY_VALUE)
);

-- ============================================================
-- 4d. 索引（查询常用列）
-- ============================================================
CREATE INDEX IDX_ACCESS_GRANT_SUBJECT ON ACCESS_GRANT (SUBJECT_TYPE, SUBJECT_ID);
CREATE INDEX IDX_ACCESS_REQUEST_STATUS ON ACCESS_REQUEST (STATUS);
CREATE INDEX IDX_IDEMPOTENCY_CREATED ON IDEMPOTENCY_KEY (CREATED_AT);

-- ============================================================
-- 4e. 用户偏好与 TOTP MFA
-- ============================================================
CREATE TABLE USER_PREFERENCE (
  USERNAME   VARCHAR(80)   NOT NULL,
  PREF_KEY   VARCHAR(80)   NOT NULL,
  PREF_VALUE VARCHAR(1000),
  UPDATED_AT TIMESTAMP,
  PRIMARY KEY (USERNAME, PREF_KEY)
);

CREATE TABLE USER_MFA (
  USERNAME   VARCHAR(80) NOT NULL,
  SECRET     VARCHAR(64) NOT NULL,
  ENABLED    CHAR(1)     DEFAULT 'N',
  CREATED_AT TIMESTAMP,
  PRIMARY KEY (USERNAME)
);

-- ============================================================
-- 5. 种子示例（按需手工执行）
-- ============================================================
-- 菜单：
-- INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE)
-- VALUES ('core.home', NULL, 'menu.home', '/', 'Home', 10, 'WORK');
-- INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE)
-- VALUES ('core.data', NULL, 'menu.data', '/data', 'Folder', 20, 'WORK');
-- 授权：
-- INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)
-- VALUES ('g1', 'EVERYONE', '*', 'core.home', 'USE', 'BASELINE', 'ACTIVE');
-- INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)
-- VALUES ('g2', 'GROUP', 'GRPUSER', 'core.data', 'VIEW', 'BASELINE', 'ACTIVE');
-- INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)
-- VALUES ('g3', 'USER', 'USER1', 'core.data', 'NONE', 'ADMIN', 'ACTIVE');
