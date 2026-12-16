# IBM i 磁盘空间监控与智能存储治理方案

本方案包含两个完全解耦、面向生产环境设计的自动化模块：

1. **模块一：多 ASP 磁盘空间增量扫描与监控系统**（基于配置表分批提交后台 Job、`QTEMP` 内存中转、`MERGE` 零多余写入更新、实时清理已删除幽灵对象）。
2. **模块二：物理文件智能重组（`RGZPFM`）维护系统**（独立停机窗口运行、白名单控制、已删除记录比例阈值校验、审计日志留存）。

---

## 一、 架构设计与核心原则

* **跨 ASP 统一纳管**：自动区分 `*SYSBAS`（`ASP_NUMBER = 1`）与独立 ASP（如 `IASPAAA`，`ASP_NUMBER >= 33`），同时覆盖 `/QSYS.LIB` 库对象（`.FILE`、`.PGM`、`.JRNRCV` 等）与普通 IFS 流文件（`.csv`、`.log` 等）。
* **真实物理空间计算**：采用 `ALLOCATED_SIZE / 1048576.0` 计算实际磁盘块占用（MB），使用 `COALESCE` 兼容虚拟文件系统及特殊对象。
* **增量写入与零碎片**：通过 `QTEMP` 内存表 + `MERGE INTO` 语法，仅当对象大小或成员数实际变化时才执行磁盘更新（减少 80%~95% 无效写入）；通过 `NOT EXISTS` 反查精准清除已删除的幽灵对象。
* **读写分离与安全隔离**：空间采集（只读）与 `RGZPFM` 重组（排他写锁）彻底拆分，避免锁冲突影响核心业务交易。

---

## 二、 模块一：磁盘空间增量扫描与监控

### 1. 数据库表结构（DDL）

将以下建表语句中的 `MYLIB` 替换为实际存放监控工具的业务库名：

```sql
-- 1.1 扫描任务配置表
CREATE TABLE MYLIB.DISK_SCAN_CFG (
    SEQ_NO        INTEGER       GENERATED ALWAYS AS IDENTITY,
    ASP_NUMBER    INTEGER       NOT NULL,          -- 1 = *SYSBAS, 33+ = 具体 IASP 编号
    SCAN_TYPE     VARCHAR(10)   NOT NULL,          -- 'LIB' (业务库) 或 'IFS' (普通目录)
    TARGET_PATH   VARCHAR(500)  NOT NULL,          -- 扫描起点，如 '/QSYS.LIB/PRODLIB1.LIB' 或 '/'
    MATCH_PREFIX  VARCHAR(500)  NOT NULL,          -- 清理幽灵记录的匹配前缀，如 'PRODLIB1' 或 '/'
    EXCLUDE_QSYS  CHAR(1)       DEFAULT 'N',       -- 扫根目录 '/' 或 '/IASP' 时设为 'Y'
    ACTIVE_FLAG   CHAR(1)       DEFAULT 'Y',       -- 'Y'=启用, 'N'=停用
    RUN_STATUS    VARCHAR(15)   DEFAULT 'READY',   -- 'READY', 'RUNNING', 'SUCCESS', 'ERROR'
    LAST_START    TIMESTAMP,                       -- 最近一次开始时间
    LAST_END      TIMESTAMP,                       -- 最近一次结束时间
    ELAPSED_SEC   INTEGER,                         -- 耗时(秒)
    REMARK        VARCHAR(100),
    PRIMARY KEY (SEQ_NO)
);

-- 配置初始化示例（注意：各配置项的扫描范围不要重叠）
INSERT INTO MYLIB.DISK_SCAN_CFG (ASP_NUMBER, SCAN_TYPE, TARGET_PATH, MATCH_PREFIX, EXCLUDE_QSYS, REMARK) VALUES
(1,  'LIB', '/QSYS.LIB/PRODLIB1.LIB', 'PRODLIB1', 'N', '*SYSBAS 核心交易库1'),
(1,  'LIB', '/QSYS.LIB/PRODLIB2.LIB', 'PRODLIB2', 'N', '*SYSBAS 核心交易库2'),
(1,  'IFS', '/',                      '/',        'Y', '*SYSBAS 普通IFS目录(排除QSYS)'),
(33, 'LIB', '/IASPAAA/QSYS.LIB',      '%',        'N', 'IASPAAA 全部业务库'),
(33, 'IFS', '/IASPAAA',               '/IASPAAA', 'Y', 'IASPAAA 普通IFS目录');

-- 1.2 磁盘占用最新状态快照表
CREATE TABLE MYLIB.DISK_USAGE_CURR (
    ASP_NUMBER      INTEGER       NOT NULL,
    CATEGORY        VARCHAR(15)   NOT NULL,        -- 'QSYS_LIB' 或 'IFS_DIR'
    LIB_OR_FULL_DIR VARCHAR(500)  NOT NULL,        -- 库名 或 IFS完整父目录路径
    OBJ_NAME        VARCHAR(128)  NOT NULL,        -- 对象名 或 文件名
    OBJ_TYPE        VARCHAR(20)   NOT NULL,        -- 对象类型(FILE/PGM/JRNRCV) 或 *STMF
    ITEM_COUNT      INTEGER,                       -- 包含的成员/条目数
    TOTAL_BYTES     BIGINT        NOT NULL,        -- 真实物理占用字节数
    TOTAL_MB        DECIMAL(12, 2),                -- 真实物理占用 MB
    LAST_CHANGED    TIMESTAMP     DEFAULT CURRENT_TIMESTAMP, -- 大小实际发生变化的时间
    LAST_SCANNED    TIMESTAMP     DEFAULT CURRENT_TIMESTAMP, -- 最近扫描时间
    PRIMARY KEY (ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR, OBJ_NAME, OBJ_TYPE)
);
```

### 2. 对外查询视图（SQL Views）

供监控大屏、运维报表或其他业务应用直接调用：

```sql
-- 视图 1：按 ASP 与分类汇总
CREATE OR REPLACE VIEW MYLIB.V_DISK_ASP_SUMMARY AS
SELECT 
    ASP_NUMBER,
    CASE WHEN ASP_NUMBER = 1 THEN '*SYSBAS' ELSE 'IASP_' || CHAR(ASP_NUMBER) END AS ASP_NAME,
    CATEGORY,
    COUNT(*) AS OBJECT_COUNT,
    DECIMAL(SUM(TOTAL_BYTES) / 1048576.0, 14, 2) AS TOTAL_MB,
    DECIMAL(SUM(TOTAL_BYTES) / 1073741824.0, 12, 2) AS TOTAL_GB
FROM MYLIB.DISK_USAGE_CURR
GROUP BY ASP_NUMBER, CATEGORY;

-- 视图 2：按 Library（库）或 IFS 目录汇总排名
CREATE OR REPLACE VIEW MYLIB.V_DISK_LIB_DIR_SUMMARY AS
SELECT 
    ASP_NUMBER,
    CATEGORY,
    LIB_OR_FULL_DIR,
    COUNT(*) AS OBJECT_COUNT,
    DECIMAL(SUM(TOTAL_BYTES) / 1048576.0, 14, 2) AS TOTAL_MB,
    DECIMAL(SUM(TOTAL_BYTES) / 1073741824.0, 12, 2) AS TOTAL_GB,
    MAX(LAST_CHANGED) AS LAST_ACTIVITY_TIME
FROM MYLIB.DISK_USAGE_CURR
GROUP BY ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR;

-- 视图 3：大对象排行榜（TOP 100 空间消耗大户）
CREATE OR REPLACE VIEW MYLIB.V_DISK_TOP100_OBJECTS AS
SELECT 
    ASP_NUMBER,
    CATEGORY,
    LIB_OR_FULL_DIR,
    OBJ_NAME,
    OBJ_TYPE,
    ITEM_COUNT,
    TOTAL_MB,
    DECIMAL(TOTAL_BYTES / 1073741824.0, 10, 2) AS TOTAL_GB,
    LAST_CHANGED
FROM MYLIB.DISK_USAGE_CURR
ORDER BY TOTAL_BYTES DESC
FETCH FIRST 100 ROWS ONLY;

-- 视图 4：最近 24 小时内空间发生过变动的对象
CREATE OR REPLACE VIEW MYLIB.V_DISK_RECENT_CHANGED AS
SELECT 
    ASP_NUMBER,
    CATEGORY,
    LIB_OR_FULL_DIR,
    OBJ_NAME,
    OBJ_TYPE,
    TOTAL_MB,
    LAST_CHANGED
FROM MYLIB.DISK_USAGE_CURR
WHERE LAST_CHANGED >= CURRENT TIMESTAMP - 24 HOURS
ORDER BY TOTAL_MB DESC;
```

### 3. 主控分发程序：`DSKSCANMGR`（SQLRPGLE）

读取配置表中所有 `ACTIVE_FLAG = 'Y'` 的记录，仅传递数字主键 `SEQ_NO` 提交后台作业（规避 `SBMJOB` 长字符串截断风险）：

```rpgle
**FREE
Ctl-Opt DftActGrp(*No) ActGrp(*Caller);

Dcl-S SeqNo   Int(10);
Dcl-S CmdStr  Varchar(500);
Dcl-S JobName Char(10);

Exec Sql Declare CfgCursor Cursor For
    Select SEQ_NO
      From MYLIB.DISK_SCAN_CFG
     Where ACTIVE_FLAG = 'Y'
     Order By SEQ_NO;

Exec Sql Open CfgCursor;

Dow 1 = 1;
    Exec Sql Fetch Next From CfgCursor Into :SeqNo;
    If SqlCode <> 0;
        Leave;
    EndIf;

    // 拼装后台作业名与调用命令
    JobName = 'DSK_' + %EditC(SeqNo: 'X');
    CmdStr = 'SBMJOB CMD(CALL PGM(MYLIB/DSKSCANWRK) PARM(' +
             %Char(SeqNo) + ')) JOB(' + %Trim(JobName) + ') JOBQ(QBATCH)';

    Exec Sql Call QSYS2.QCMDEXC(:CmdStr);
EndDo;

Exec Sql Close CfgCursor;
*InLR = *On;
Return;
```

### 4. 后台工作程序：`DSKSCANWRK`（SQLRPGLE）

执行状态追踪、IFS 扫描、`QTEMP` 聚合、`MERGE` 增量更新以及幽灵记录清理：

```rpgle
**FREE
Ctl-Opt DftActGrp(*No) ActGrp(*Caller);

Dcl-Pi *N;
    P_SeqNo Packed(15: 5);
End-Pi;

Dcl-S wSeqNo       Int(10);
Dcl-S wAspNum      Int(10);
Dcl-S wScanType    Varchar(10);
Dcl-S wTargetPath  Varchar(500);
Dcl-S wMatchPrefix Varchar(500);
Dcl-S wExcludeQsys Char(1);
Dcl-S wObjTypeList Varchar(50);

wSeqNo = %Int(P_SeqNo);

// 1. 读取配置
Exec Sql
    Select ASP_NUMBER, SCAN_TYPE, TARGET_PATH, MATCH_PREFIX, EXCLUDE_QSYS
      Into :wAspNum, :wScanType, :wTargetPath, :wMatchPrefix, :wExcludeQsys
      From MYLIB.DISK_SCAN_CFG
     Where SEQ_NO = :wSeqNo;

If SqlCode <> 0;
    *InLR = *On;
    Return;
EndIf;

Monitor;
    // 2. 更新状态为 RUNNING，记录开始时间
    Exec Sql
        Update MYLIB.DISK_SCAN_CFG
           Set RUN_STATUS  = 'RUNNING',
               LAST_START  = Current Timestamp,
               LAST_END    = Null,
               ELAPSED_SEC = Null
         Where SEQ_NO = :wSeqNo;

    If wExcludeQsys = 'Y';
        wObjTypeList = '*ALL *NOQSYS';
    Else;
        wObjTypeList = '*ALL';
    EndIf;

    // 3. 创建当前 Job 独占的 QTEMP 内存临时表
    Exec Sql Drop Table QTEMP.SCAN_TMP;
    Exec Sql
        Declare Global Temporary Table QTEMP.SCAN_TMP (
            ASP_NUMBER      Integer       Not Null,
            CATEGORY        Varchar(15)   Not Null,
            LIB_OR_FULL_DIR Varchar(500)  Not Null,
            OBJ_NAME        Varchar(128)  Not Null,
            OBJ_TYPE        Varchar(20)   Not Null,
            ITEM_COUNT      Integer,
            TOTAL_BYTES     BigInt        Not Null,
            TOTAL_MB        Decimal(12, 2),
            Primary Key (ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR, OBJ_NAME, OBJ_TYPE)
        ) With Replace On Commit Preserve Rows Not Logged;

    // 4. 扫描 IFS 并写入 QTEMP 临时表
    Exec Sql
        Insert Into QTEMP.SCAN_TMP
        With RAW_DATA As (
            Select
                ASP_NUMBER,
                Case When PATH_NAME Like '%QSYS.LIB/%.LIB/%' Then 'QSYS_LIB' Else 'IFS_DIR' End As CATEGORY,
                Coalesce(
                    RegExp_Substr(PATH_NAME, 'QSYS\.LIB/([^/]+)\.LIB', 1, 1, 'i', 1),
                    RegExp_Substr(PATH_NAME, '^(.+)/[^/]+$', 1, 1, 'i', 1),
                    '/'
                ) As LIB_OR_FULL_DIR,
                Coalesce(
                    RegExp_Substr(PATH_NAME, 'QSYS\.LIB/[^/]+\.LIB/([^/.]+)\.', 1, 1, 'i', 1),
                    RegExp_Substr(PATH_NAME, '/([^/]+)$', 1, 1, 'i', 1)
                ) As OBJ_NAME,
                Coalesce(
                    RegExp_Substr(PATH_NAME, 'QSYS\.LIB/[^/]+\.LIB/[^/.]+\.([^/]+)', 1, 1, 'i', 1),
                    OBJECT_TYPE
                ) As OBJ_TYPE,
                Coalesce(ALLOCATED_SIZE, 0) As ALLOC_BYTES
            From Table(QSYS2.IFS_OBJECT_STATISTICS(
                START_PATH_NAME     => :wTargetPath,
                SUBTREE_DIRECTORIES => 'YES',
                OBJECT_TYPE_LIST    => :wObjTypeList,
                IGNORE_ERRORS       => 'YES'
            ))
            Where OBJECT_TYPE Not In ('*DIR', '*LIB', '*FLR')
              And PATH_NAME Not Like '%/QSYS.LIB'
              And PATH_NAME Not Like '%.LIB'
        )
        Select
            ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR, OBJ_NAME, OBJ_TYPE,
            Count(*), Sum(ALLOC_BYTES), Decimal(Sum(ALLOC_BYTES) / 1048576.0, 12, 2)
        From RAW_DATA
        Group By ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR, OBJ_NAME, OBJ_TYPE;

    // 5. MERGE 增量更新正式结果表（大小和成员数无变化则跳过）
    Exec Sql
        Merge Into MYLIB.DISK_USAGE_CURR As T
        Using QTEMP.SCAN_TMP As S
        On (
            T.ASP_NUMBER = S.ASP_NUMBER And T.CATEGORY = S.CATEGORY And
            T.LIB_OR_FULL_DIR = S.LIB_OR_FULL_DIR And T.OBJ_NAME = S.OBJ_NAME And
            T.OBJ_TYPE = S.OBJ_TYPE
        )
        When Matched And (T.TOTAL_BYTES <> S.TOTAL_BYTES Or T.ITEM_COUNT <> S.ITEM_COUNT) Then
            Update Set
                T.ITEM_COUNT   = S.ITEM_COUNT,
                T.TOTAL_BYTES  = S.TOTAL_BYTES,
                T.TOTAL_MB     = S.TOTAL_MB,
                T.LAST_CHANGED = Current Timestamp,
                T.LAST_SCANNED = Current Timestamp
        When Not Matched Then
            Insert (
                ASP_NUMBER, CATEGORY, LIB_OR_FULL_DIR, OBJ_NAME, OBJ_TYPE,
                ITEM_COUNT, TOTAL_BYTES, TOTAL_MB, LAST_CHANGED, LAST_SCANNED
            )
            Values (
                S.ASP_NUMBER, S.CATEGORY, S.LIB_OR_FULL_DIR, S.OBJ_NAME, S.OBJ_TYPE,
                S.ITEM_COUNT, S.TOTAL_BYTES, S.TOTAL_MB, Current Timestamp, Current Timestamp
            );

    // 6. 精准清理已删除的幽灵对象
    If wScanType = 'LIB';
        Exec Sql
            Delete From MYLIB.DISK_USAGE_CURR As T
             Where T.ASP_NUMBER = :wAspNum
               And T.CATEGORY   = 'QSYS_LIB'
               And T.LIB_OR_FULL_DIR Like Trim(:wMatchPrefix)
               And Not Exists (
                   Select 1 From QTEMP.SCAN_TMP As S
                    Where S.ASP_NUMBER = T.ASP_NUMBER And S.CATEGORY = T.CATEGORY
                      And S.LIB_OR_FULL_DIR = T.LIB_OR_FULL_DIR
                      And S.OBJ_NAME = T.OBJ_NAME And S.OBJ_TYPE = T.OBJ_TYPE
               );
    Else;
        Exec Sql
            Delete From MYLIB.DISK_USAGE_CURR As T
             Where T.ASP_NUMBER = :wAspNum
               And T.CATEGORY   = 'IFS_DIR'
               And T.LIB_OR_FULL_DIR Like Trim(:wMatchPrefix) Concat '%'
               And Not Exists (
                   Select 1 From QTEMP.SCAN_TMP As S
                    Where S.ASP_NUMBER = T.ASP_NUMBER And S.CATEGORY = T.CATEGORY
                      And S.LIB_OR_FULL_DIR = T.LIB_OR_FULL_DIR
                      And S.OBJ_NAME = T.OBJ_NAME And S.OBJ_TYPE = T.OBJ_TYPE
               );
    EndIf;

    // 7. 更新状态为 SUCCESS，记录耗时
    Exec Sql
        Update MYLIB.DISK_SCAN_CFG
           Set RUN_STATUS  = 'SUCCESS',
               LAST_END    = Current Timestamp,
               ELAPSED_SEC = TimestampDiff(2, Char(Current Timestamp - LAST_START))
         Where SEQ_NO = :wSeqNo;

On-Error;
    // 异常捕获并标记 ERROR
    Exec Sql
        Update MYLIB.DISK_SCAN_CFG
           Set RUN_STATUS  = 'ERROR',
               LAST_END    = Current Timestamp,
               ELAPSED_SEC = TimestampDiff(2, Char(Current Timestamp - LAST_START))
         Where SEQ_NO = :wSeqNo;
EndMon;

Exec Sql Commit;
*InLR = *On;
Return;
```

---

## 三、 模块二：物理文件智能重组（`RGZPFM`）

### 1. 数据库表结构（DDL）

```sql
-- 2.1 重组白名单配置表
CREATE TABLE MYLIB.RGZ_TARGET_CFG (
    SEQ_NO        INTEGER       GENERATED ALWAYS AS IDENTITY,
    LIB_NAME      VARCHAR(10)   NOT NULL,          -- 库名
    FILE_NAME     VARCHAR(10)   NOT NULL,          -- 物理文件名
    MBR_NAME      VARCHAR(10)   DEFAULT '*FIRST',  -- 成员名 ('*FIRST' 或 '*ALL')
    MIN_DEL_PCT   DECIMAL(5, 2) DEFAULT 30.00,     -- 最小已删除记录比例阈值 (%)
    MIN_DEL_ROWS  BIGINT        DEFAULT 10000,     -- 最小已删除行数阈值
    LOCK_OPT      VARCHAR(10)   DEFAULT '*EXCLRD', -- '*EXCLRD'(允许并发读) 或 '*EXCL'(独占)
    ACTIVE_FLAG   CHAR(1)       DEFAULT 'Y',       -- 'Y'=启用, 'N'=停用
    LAST_RGZ_TIME TIMESTAMP,                       -- 最近一次成功重组时间
    LAST_STATUS   VARCHAR(20),                     -- 'SUCCESS', 'SKIPPED_*', 'FAILED_LOCKED'
    REMARK        VARCHAR(100),
    PRIMARY KEY (LIB_NAME, FILE_NAME, MBR_NAME)
);

-- 2.2 重组执行审计日志表
CREATE TABLE MYLIB.RGZ_EXEC_LOG (
    LOG_ID        INTEGER       GENERATED ALWAYS AS IDENTITY,
    EXEC_TIME     TIMESTAMP     DEFAULT CURRENT_TIMESTAMP,
    LIB_NAME      VARCHAR(10)   NOT NULL,
    FILE_NAME     VARCHAR(10)   NOT NULL,
    MBR_NAME      VARCHAR(10)   NOT NULL,
    ACTIVE_ROWS   BIGINT,
    DELETED_ROWS  BIGINT,
    DEL_PCT       DECIMAL(5, 2),
    BEFORE_MB     DECIMAL(12, 2),
    AFTER_MB      DECIMAL(12, 2),
    SAVED_MB      DECIMAL(12, 2),
    ELAPSED_SEC   INTEGER,
    STATUS        VARCHAR(20),  -- 'SUCCESS', 'FAILED'
    ERR_MSG       VARCHAR(200)
);
```

### 2. 智能重组执行程序：`DSKRGZPGM`（SQLRPGLE）

```rpgle
**FREE
Ctl-Opt DftActGrp(*No) ActGrp(*Caller);

Dcl-S wSeqNo       Int(10);
Dcl-S wLibName     Varchar(10);
Dcl-S wFileName    Varchar(10);
Dcl-S wMbrName     Varchar(10);
Dcl-S wMinDelPct   Packed(5: 2);
Dcl-S wMinDelRows  Int(20);
Dcl-S wLockOpt     Varchar(10);

Dcl-S wActRows     Int(20);
Dcl-S wDelRows     Int(20);
Dcl-S wCurDelPct   Packed(5: 2);
Dcl-S wBeforeBytes Int(20);
Dcl-S wAfterBytes  Int(20);
Dcl-S wBeforeMB    Packed(12: 2);
Dcl-S wAfterMB     Packed(12: 2);
Dcl-S wSavedMB     Packed(12: 2);

Dcl-S wStartTime   Timestamp;
Dcl-S wElapsedSec  Int(10);
Dcl-S wCmdStr      Varchar(500);
Dcl-S wErrMsg      Varchar(200);

// 1. 遍历启用的白名单表
Exec Sql Declare RgzCursor Cursor For
    Select SEQ_NO, Trim(LIB_NAME), Trim(FILE_NAME), Trim(MBR_NAME),
           MIN_DEL_PCT, MIN_DEL_ROWS, Trim(LOCK_OPT)
      From MYLIB.RGZ_TARGET_CFG
     Where ACTIVE_FLAG = 'Y'
     Order By SEQ_NO;

Exec Sql Open RgzCursor;

Dow 1 = 1;
    Exec Sql Fetch Next From RgzCursor
        Into :wSeqNo, :wLibName, :wFileName, :wMbrName,
             :wMinDelPct, :wMinDelRows, :wLockOpt;

    If SqlCode <> 0;
        Leave;
    EndIf;

    // 2. 实时查询系统表统计信息
    wActRows = 0;
    wDelRows = 0;
    wBeforeBytes = 0;

    Exec Sql
        Select Coalesce(Sum(NUMBER_ROWS), 0),
               Coalesce(Sum(NUMBER_DELETED_ROWS), 0),
               Coalesce(Sum(DATA_SIZE), 0)
          Into :wActRows, :wDelRows, :wBeforeBytes
          From QSYS2.SYSTABLESTAT
         Where TABLE_SCHEMA = :wLibName
           And TABLE_NAME   = :wFileName
           And (:wMbrName = '*ALL' Or SYSTEM_TABLE_MEMBER = :wMbrName);

    If SqlCode <> 0 Or (wActRows + wDelRows) = 0;
        Exec Sql
            Update MYLIB.RGZ_TARGET_CFG
               Set LAST_STATUS = 'SKIPPED_EMPTY'
             Where SEQ_NO = :wSeqNo;
        Iter;
    EndIf;

    wCurDelPct = Decimal((DecFloat(wDelRows) / DecFloat(wActRows + wDelRows)) * 100, 5, 2);

    // 3. 校验删除比例与删除行数阈值
    If wCurDelPct < wMinDelPct Or wDelRows < wMinDelRows;
        Exec Sql
            Update MYLIB.RGZ_TARGET_CFG
               Set LAST_STATUS = 'SKIPPED_LOW_DEL'
             Where SEQ_NO = :wSeqNo;
        Iter;
    EndIf;

    // 4. 执行安全重组 (允许取消 ALWCANCEL(*YES))
    wStartTime = %Timestamp();
    wBeforeMB  = Decimal(wBeforeBytes / 1048576.0, 12, 2);

    Monitor;
        If wMbrName = '*ALL';
            wCmdStr = 'RGZPFM FILE(' + wLibName + '/' + wFileName + ') ' +
                      'MBR(*ALL) ALWCANCEL(*YES) LOCK(' + wLockOpt + ')';
        Else;
            wCmdStr = 'RGZPFM FILE(' + wLibName + '/' + wFileName + ') ' +
                      'MBR(' + wMbrName + ') ALWCANCEL(*YES) LOCK(' + wLockOpt + ')';
        EndIf;

        Exec Sql Call QSYS2.QCMDEXC(:wCmdStr);

        // 5. 计算释放空间并记录审计日志
        Exec Sql
            Select Coalesce(Sum(DATA_SIZE), 0)
              Into :wAfterBytes
              From QSYS2.SYSTABLESTAT
             Where TABLE_SCHEMA = :wLibName
               And TABLE_NAME   = :wFileName
               And (:wMbrName = '*ALL' Or SYSTEM_TABLE_MEMBER = :wMbrName);

        wAfterMB    = Decimal(wAfterBytes / 1048576.0, 12, 2);
        wSavedMB    = wBeforeMB - wAfterMB;
        wElapsedSec = %Diff(%Timestamp(): wStartTime: *Seconds);

        Exec Sql
            Update MYLIB.RGZ_TARGET_CFG
               Set LAST_RGZ_TIME = Current Timestamp,
                   LAST_STATUS   = 'SUCCESS'
             Where SEQ_NO = :wSeqNo;

        Exec Sql
            Insert Into MYLIB.RGZ_EXEC_LOG (
                LIB_NAME, FILE_NAME, MBR_NAME, ACTIVE_ROWS, DELETED_ROWS, DEL_PCT,
                BEFORE_MB, AFTER_MB, SAVED_MB, ELAPSED_SEC, STATUS
            )
            Values (
                :wLibName, :wFileName, :wMbrName, :wActRows, :wDelRows, :wCurDelPct,
                :wBeforeMB, :wAfterMB, :wSavedMB, :wElapsedSec, 'SUCCESS'
            );

    On-Error;
        // 6. 捕获锁冲突等异常，跳过当前表继续处理下一张
        wElapsedSec = %Diff(%Timestamp(): wStartTime: *Seconds);
        Exec Sql Get Diagnostics Condition 1 :wErrMsg = MESSAGE_TEXT;

        Exec Sql
            Update MYLIB.RGZ_TARGET_CFG
               Set LAST_STATUS = 'FAILED_LOCKED'
             Where SEQ_NO = :wSeqNo;

        Exec Sql
            Insert Into MYLIB.RGZ_EXEC_LOG (
                LIB_NAME, FILE_NAME, MBR_NAME, ACTIVE_ROWS, DELETED_ROWS, DEL_PCT,
                BEFORE_MB, AFTER_MB, SAVED_MB, ELAPSED_SEC, STATUS, ERR_MSG
            )
            Values (
                :wLibName, :wFileName, :wMbrName, :wActRows, :wDelRows, :wCurDelPct,
                :wBeforeMB, :wBeforeMB, 0, :wElapsedSec, 'FAILED', :wErrMsg
            );
    EndMon;

    Exec Sql Commit;
EndDo;

Exec Sql Close RgzCursor;
*InLR = *On;
Return;
```

---

## 四、 实施步骤与生产运维建议

### 1. 部署与编译步骤

1. **创建数据库对象**：在 ACS Run SQL Scripts 或 `STRSQL` 中执行上述两模块的建表（`CREATE TABLE`）和建视图（`CREATE VIEW`）语句。
2. **创建源码文件与编译程序**：将三个 SQLRPGLE 源码上传至 `MYLIB/QRPGLESRC`，使用 `COMMIT(*NONE)` 编译（免除对未开启日志表的事务报错）：

```cl
CRTSQLRPGI OBJ(MYLIB/DSKSCANMGR) SRCFILE(MYLIB/QRPGLESRC) COMMIT(*NONE) DBGVIEW(*SOURCE)
CRTSQLRPGI OBJ(MYLIB/DSKSCANWRK) SRCFILE(MYLIB/QRPGLESRC) COMMIT(*NONE) DBGVIEW(*SOURCE)
CRTSQLRPGI OBJ(MYLIB/DSKRGZPGM)  SRCFILE(MYLIB/QRPGLESRC) COMMIT(*NONE) DBGVIEW(*SOURCE)
```

3. **配置任务计划（`ADDJOBSCDE`）**：
   * **每日空间扫描**（例如每天凌晨 02:00 运行）：

```cl
ADDJOBSCDE JOB(DISK_SCAN) CMD(CALL PGM(MYLIB/DSKSCANMGR)) FRQ(*WEEKLY) SCDDATE(*NONE) SCDDAY(*ALL) SCDTIME('02:00:00')
```

   * **每周日智能重组**（例如每周日凌晨 04:00 业务低峰期运行）：

```cl
ADDJOBSCDE JOB(DISK_RGZ) CMD(CALL PGM(MYLIB/DSKRGZPGM)) FRQ(*WEEKLY) SCDDATE(*NONE) SCDDAY(*SUN) SCDTIME('04:00:00')
```

### 2. 运维避坑指南

* **权限要求**：执行 `DSKSCANWRK` 的调度用户必须拥有 **`*ALLOBJ`（所有对象）** 特殊权限，否则在扫描受限目录或系统库时会跳过对象或产生大量 `NULL`。
* **配置互斥原则**：配置 `DISK_SCAN_CFG` 时，切勿让两个任务的扫描范围重叠（例如：不能同时配置一条扫 `/QSYS.LIB` 全库，又配置一条单独扫 `/QSYS.LIB/PRODLIB1.LIB`），否则会导致两路并发的幽灵清理逻辑互相删除对方的数据。
* **并发 I/O 控制**：`QBATCH` 队列若配置了多线程活动作业，建议控制同时运行的 `DSK_*` 作业不超过 **3~4 个**，避免高并发遍历文件系统挤占核心交易磁盘 I/O。
* **快速筛选 `RGZPFM` 候选表**：可通过以下 SQL 定期发现碎片率高的业务表，评估后加入 `RGZ_TARGET_CFG` 白名单：

```sql
SELECT 
    TABLE_SCHEMA AS LIB_NAME,
    TABLE_NAME AS FILE_NAME,
    NUMBER_ROWS AS ACTIVE_ROWS,
    NUMBER_DELETED_ROWS AS DELETED_ROWS,
    DECIMAL((DECFLOAT(NUMBER_DELETED_ROWS) / (NUMBER_ROWS + NUMBER_DELETED_ROWS)) * 100, 5, 2) AS DEL_PCT,
    DECIMAL(DATA_SIZE / 1048576.0, 12, 2) AS TOTAL_MB
FROM QSYS2.SYSTABLESTAT
WHERE (NUMBER_ROWS + NUMBER_DELETED_ROWS) > 10000
  AND NUMBER_DELETED_ROWS > 0
  AND TABLE_SCHEMA NOT LIKE 'Q%'
ORDER BY NUMBER_DELETED_ROWS DESC
FETCH FIRST 30 ROWS ONLY;
```
