# IBM i Data Queue (`*DTAQ`) 生产级高并发架构与开发实战指南

本指南基于现代 **IBM i 7.3+（SQL Services）** 与 **Spring Boot + JT400** 技术栈编写，涵盖从基础概念、队列创建、持久化防丢、跨语言收发代码、并发控制、异常隔离（毒丸消息）、自动弹性伸缩到 TLS 安全加密的全链路落地方案。

---

## 目录
1. [架构总览与核心机制](#1-架构总览与核心机制)
2. [IBM i 基础设施与持久化配置（CL & SQL）](#2-ibm-i-基础设施与持久化配置cl--sql)
3. [RPG 端实现：三种队列模式（FIFO / LIFO / KEYED）](#3-rpg-端实现三种队列模式fifo--lifo--keyed)
4. [RPG 端高可用：并发消费、动态扩缩容与自动伸缩](#4-rpg-端高可用并发消费动态扩缩容与自动伸缩)
5. [异常处理：毒丸消息隔离与死信重放（DLQ）](#5-异常处理毒丸消息隔离与死信重放dlq)
6. [Java 端实现：Spring Boot + JT400 连接池与异步非阻塞模型](#6-java-端实现spring-boot--jt400-连接池与异步非阻塞模型)
7. [安全加固：开启 TLS/SSL 加密通信](#7-安全加固开启-tlsssl-加密通信)
8. [生产运维监控与数据库锁冲突排查](#8-生产运维监控与数据库锁冲突排查)
9. [上线前检查清单（Checklist）](#9-上线前检查清单checklist)

---

## 1. 架构总览与核心机制

### 1.1 典型业务场景：电商订单异步处理与状态回传
```text
+-------------------+     1. 写入请求 (FIFO)      +-----------------------+
|                   | -------------------------> |   ORD_REQ (*DTAQ)     |
|  Spring Boot 应用 |                            +-----------+-----------+
|  (JT400 连接池)   |                                        | 2. 多实例竞争消费
|                   |                                        v
|  CompletableFuture|     4. 按 Key 回写应答     +-----------------------+
|  异步多路复用监听  | <------------------------- | RPG 消费集群 (ORDCONS)|
+-------------------+     ORD_RESP (KEYED)       +-----------+-----------+
                                                             | 3. 异常隔离
                                                             v
                                                 +-----------------------+
                                                 | ORD_DLQ & ORD_ERR_LOG |
                                                 +-----------------------+
```

### 1.2 三种队列排序类型对比
| 类型 | 排序规则 | 适用场景 | 关键参数 |
| :--- | :--- | :--- | :--- |
| **`*FIFO`** | 先进先出 | 普通异步任务、日志采集、订单流转（保证顺序） | `SEQ(*FIFO)` |
| **`*LIFO`** | 后进先出 | 紧急插队任务、最新状态覆盖处理 | `SEQ(*LIFO)` |
| **`*KEYED`** | 按键值检索 | **同步请求-应答模式（Request-Reply）**，按订单号/流水号精确取回回执 | `SEQ(*KEYED) KEYLEN(20)` |

---

## 2. IBM i 基础设施与持久化配置（CL & SQL）

默认情况下，Data Queue 数据保存在内存中，遇到异常宕机（非正常 IPL）会丢失未消费消息。**生产环境核心队列必须绑定日志（Journaling）。**

### 2.1 创建独立子系统与作业队列（隔离批处理资源）
避免常驻消费作业与普通报表在 `QBATCH` 中抢占并发槽位：
```cl
/* 1. 创建专用作业队列，最大活动作业数设为无限制 */
CRTJOBQ JOBQ(MYLIB/FASTJOBQ) TEXT('High Concurrency DTAQ Worker Queue')

/* 2. 创建专用子系统（或将 FASTJOBQ 挂载到现有空闲子系统） */
CRTSBSD SBSD(MYLIB/ORDSBS) POOLS((1 *BASE)) MAXJOBS(*NOMAX) TEXT('Order Worker Subsystem')
ADDJOBQE SBSD(MYLIB/ORDSBS) JOBQ(MYLIB/FASTJOBQ) MAXACT(*NOMAX) SEQNBR(10)
STRSBS SBSD(MYLIB/ORDSBS)
```

### 2.2 配置日志（Journaling）与创建队列
```cl
/* 1. 创建日志接收器与日志（若业务库已有 QSQJRN 可跳过） */
CRTJRNRCV JRNRCV(MYLIB/QSQJRN0001) THRESHOLD(100000) TEXT('Journal Receiver for DTAQ')
CRTJRN JRN(MYLIB/QSQJRN) JRNRCV(MYLIB/QSQJRN0001) MNGRCV(*SYSTEM) DLTRCV(*YES)

/* 2. 创建主请求队列（FIFO，开启日志持久化） */
CRTDTAQ DTAQ(MYLIB/ORD_REQ) MAXLEN(512) SEQ(*FIFO) JRN(MYLIB/QSQJRN) TEXT('Order Request Queue')

/* 3. 创建应答队列（KEYED，Key长度20字节，开启日志持久化） */
CRTDTAQ DTAQ(MYLIB/ORD_RESP) MAXLEN(512) SEQ(*KEYED) KEYLEN(20) JRN(MYLIB/QSQJRN) TEXT('Order Response Queue')

/* 4. 创建死信队列（FIFO，用于隔离异常报文） */
CRTDTAQ DTAQ(MYLIB/ORD_DLQ) MAXLEN(512) SEQ(*FIFO) JRN(MYLIB/QSQJRN) TEXT('Order Dead Letter Queue')

/* 补充：为已存在的 Data Queue 补开日志 */
/* STRJRNOBJ OBJ(MYLIB/ORD_REQ) OBJTYPE(*DTAQ) JRN(MYLIB/QSQJRN) */
```

### 2.3 创建错误审计表（用于毒丸消息落库与重放）
```sql
CREATE TABLE MYLIB.ORD_ERR_LOG (
    ERR_ID        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ERR_TIME      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    JOB_NAME      VARCHAR(10),
    ORDER_ID      VARCHAR(20),
    ERR_REASON    VARCHAR(500),
    RAW_PAYLOAD   VARCHAR(512),
    REPLAY_STATUS VARCHAR(10) DEFAULT 'PENDING' -- PENDING / READY / REPLAYED
);
```

---

## 3. RPG 端实现：三种队列模式（FIFO / LIFO / KEYED）

现代 IBM i 推荐直接使用 `QSYS2.SEND_DATA_QUEUE` 存储过程和 `QSYS2.RECEIVE_DATA_QUEUE` 表函数，无需声明繁琐的原生 API 参数原型。

### 3.1 FIFO 与 LIFO 收发示例
*(注：FIFO 和 LIFO 的 RPG 代码完全一致，排序行为由 `CRTDTAQ` 的 `SEQ` 参数决定)*
```rpgle
**FREE
ctl-opt dftactgrp(*no) actgrp(*caller);

dcl-s sendMsg varchar(512);
dcl-s rcvMsg  varchar(512);

// 1. 发送消息
sendMsg = '{"orderId":"ORD_1001", "amount":299.00}';
exec sql call QSYS2.SEND_DATA_QUEUE(
    MESSAGE_DATA       => :sendMsg,
    DATA_QUEUE         => 'ORD_REQ',
    DATA_QUEUE_LIBRARY => 'MYLIB'
);

// 2. 接收消息（等待 5 秒；设为 -1 表示永久等待）
clear rcvMsg;
exec sql select MESSAGE_DATA
         into :rcvMsg
         from table(QSYS2.RECEIVE_DATA_QUEUE(
             DATA_QUEUE         => 'ORD_REQ',
             DATA_QUEUE_LIBRARY => 'MYLIB',
             WAIT_TIME          => 5
         ));

if sqlcode = 0 and rcvMsg <> '';
    // 处理 rcvMsg
endif;

*inlr = *on;
return;
```

### 3.2 KEYED 队列收发示例
```rpgle
**FREE
ctl-opt dftactgrp(*no) actgrp(*caller);

dcl-s msgKey  varchar(20);
dcl-s sendMsg varchar(512);
dcl-s rcvMsg  varchar(512);
dcl-s rcvKey  varchar(20);

// 1. 带 Key 发送消息
msgKey  = 'ORD_20261215_01';
sendMsg = '{"status":"SUCCESS", "msg":"Inventory deducted"}';

exec sql call QSYS2.SEND_DATA_QUEUE(
    MESSAGE_DATA       => :sendMsg,
    DATA_QUEUE         => 'ORD_RESP',
    DATA_QUEUE_LIBRARY => 'MYLIB',
    KEY_DATA           => :msgKey
);

// 2. 按指定 Key 精确接收消息（支持 EQ, GT, GE, LT, LE, NE）
clear rcvMsg;
clear rcvKey;
exec sql select MESSAGE_DATA, KEY_DATA
         into :rcvMsg, :rcvKey
         from table(QSYS2.RECEIVE_DATA_QUEUE(
             DATA_QUEUE         => 'ORD_RESP',
             DATA_QUEUE_LIBRARY => 'MYLIB',
             WAIT_TIME          => 10,
             KEY_ORDER          => 'EQ',
             KEY_DATA           => 'ORD_20261215_01'
         ));

if sqlcode = 0 and rcvMsg <> '';
    // 成功获取对应 Key 的消息
endif;

*inlr = *on;
return;
```

---

## 4. RPG 端高可用：并发消费、动态扩缩容与自动伸缩

### 4.1 生产级常驻消费者程序 (`ORDCONS.SQLRPGLE`)
集成了**无限期等待**、**`*EXIT` 优雅停机**、**JSON 解析**以及**`MONITOR` 毒丸消息异常隔离**：
```rpgle
**FREE
ctl-opt dftactgrp(*no) actgrp(*new) option(*srcstmt:*nodebugio);

dcl-s reqData    varchar(512);
dcl-s respData   varchar(512);
dcl-s orderId    varchar(20);
dcl-s jobName    char(10);
dcl-s errReason  varchar(500);
dcl-s hasError   ind;

exec sql values qsys2.job_name into :jobName;

dow *inlr = *off;
    clear reqData;
    clear orderId;
    clear errReason;
    hasError = *off;

    // 1. 竞争读取队列（多实例并发安全，每条消息仅被一个作业取走）
    exec sql select MESSAGE_DATA
             into :reqData
             from table(QSYS2.RECEIVE_DATA_QUEUE(
                 DATA_QUEUE         => 'ORD_REQ',
                 DATA_QUEUE_LIBRARY => 'MYLIB',
                 WAIT_TIME          => -1
             ));

    if sqlcode = 0 and reqData <> '';
        // 2. 收到 *EXIT 控制指令，当前实例安全退出（实现精准缩容 1 个实例）
        if %trim(reqData) = '*EXIT';
            snd-msg *info ('Consumer ' + %trim(jobName) + ' stopped gracefully.');
            leave;
        endif;

        // 3. 业务处理与毒丸隔离
        monitor;
            // 解析 JSON（非法 JSON 会在此触发异常进入 on-error）
            exec sql values json_value(:reqData, '$.orderId' error on error) into :orderId;

            if %trim(orderId) = '';
                errReason = 'Missing required field: orderId';
                hasError = *on;
            endif;

            if not hasError and %subst(%trim(orderId) : 1 : 4) <> 'ORD_';
                errReason = 'Invalid orderId prefix: ' + %trim(orderId);
                hasError = *on;
            endif;

            if not hasError;
                // TODO: 在此编写核心业务逻辑（如扣减库存、写入订单表）
                // 注意：若开启事务控制，单条处理完毕后立即 EXEC SQL COMMIT;

                // 回写处理结果到应答队列
                respData = '{"orderId":"' + %trim(orderId) + '","status":"SUCCESS","worker":"' + %trim(jobName) + '"}';
                exec sql call QSYS2.SEND_DATA_QUEUE(
                    MESSAGE_DATA       => :respData,
                    DATA_QUEUE         => 'ORD_RESP',
                    DATA_QUEUE_LIBRARY => 'MYLIB',
                    KEY_DATA           => :orderId
                );
            else;
                snd-msg *escape errReason;
            endif;

        on-error;
            // 隔离坏消息到死信队列 ORD_DLQ 与错误表 ORD_ERR_LOG，确保常驻作业不崩溃
            if errReason = '';
                errReason = 'Unhandled exception while processing message';
            endif;

            exec sql call QSYS2.SEND_DATA_QUEUE(
                MESSAGE_DATA       => :reqData,
                DATA_QUEUE         => 'ORD_DLQ',
                DATA_QUEUE_LIBRARY => 'MYLIB'
            );

            exec sql insert into MYLIB.ORD_ERR_LOG
                     (JOB_NAME, ORDER_ID, ERR_REASON, RAW_PAYLOAD)
                     values (:jobName, :orderId, :errReason, :reqData);

            snd-msg *info ('Poison message isolated to ORD_DLQ. Reason: ' + errReason);
        endmon;
    endif;
enddo;

*inlr = *on;
return;
```

### 4.2 动态扩缩容控制程序 (`DTAQCTL.CLLE`)
*   **扩容**：`CALL PGM(MYLIB/DTAQCTL) PARM('*START' 5)` -> 批量提交 5 个新作业。
*   **缩容**：`CALL PGM(MYLIB/DTAQCTL) PARM('*STOP' 3)` -> 发送 3 条 `*EXIT` 消息，空闲作业自动退出。
```cl
PGM PARM(&ACTION &COUNT)
    DCL VAR(&ACTION)  TYPE(*CHAR) LEN(10)
    DCL VAR(&COUNT)   TYPE(*DEC)  LEN(3 0)
    DCL VAR(&I)       TYPE(*DEC)  LEN(3 0) VALUE(0)
    DCL VAR(&JOBNM)   TYPE(*CHAR) LEN(10)
    DCL VAR(&EXITMSG) TYPE(*CHAR) LEN(10) VALUE('*EXIT')

    IF COND(&ACTION *EQ '*START') THEN(DO)
        DOWHILE COND(&I *LT &COUNT)
            CHGVAR VAR(&I) VALUE(&I + 1)
            CHGVAR VAR(&JOBNM) VALUE('ORDWRK' *CAT %CHAR(&I))
            SBMJOB CMD(CALL PGM(MYLIB/ORDCONS)) +
                   JOB(&JOBNM) +
                   JOBQ(MYLIB/FASTJOBQ) +
                   LOG(4 00 *NOLIST)
        ENDDO
        SNDPGMMSG MSG('已动态启动 ' *CAT %CHAR(&COUNT) *CAT ' 个并发消费实例。')
    ENDDO

    IF COND(&ACTION *EQ '*STOP') THEN(DO)
        DOWHILE COND(&I *LT &COUNT)
            CHGVAR VAR(&I) VALUE(&I + 1)
            CALL PGM(QSYS/QSNDDTAQ) PARM('ORD_REQ' 'MYLIB' X'00005F' &EXITMSG)
        ENDDO
        SNDPGMMSG MSG('已发送 ' *CAT %CHAR(&COUNT) *CAT ' 个优雅停机信号。')
    ENDDO
ENDPGM
```

### 4.3 自动弹性伸缩决策程序 (`DTAQSCALE.SQLRPGLE`)
```rpgle
**FREE
ctl-opt dftactgrp(*no) actgrp(*caller) option(*srcstmt:*nodebugio);

dcl-pr ControlWorkers extpgm('MYLIB/DTAQCTL');
    action char(10) const;
    count  packed(3:0) const;
end-pr;

dcl-s backlogCount  int(10) inz(0);
dcl-s activeWorkers int(10) inz(0);
dcl-s scaleStep     packed(3:0);

dcl-c MIN_WORKERS    const(2);
dcl-c MAX_WORKERS    const(15);
dcl-c HIGH_WATERMARK const(200);
dcl-c LOW_WATERMARK  const(20);

// 1. 查询队列积压数
exec sql select coalesce(CURRENT_MESSAGES, 0)
         into :backlogCount
         from QSYS2.DATA_QUEUE_INFO
         where DATA_QUEUE_LIBRARY = 'MYLIB'
           and DATA_QUEUE_NAME    = 'ORD_REQ';

// 2. 查询当前活跃消费作业数
exec sql select count(*)
         into :activeWorkers
         from table(QSYS2.ACTIVE_JOB_INFO(
             SUBSYSTEM_LIST_FILTER => 'ORDSBS',
             JOB_NAME_FILTER       => 'ORDWRK*'
         ))
         where JOB_STATUS in ('ACTIVE', 'RUN', 'DEQW');

// 3. 弹性扩缩容决策
select;
    when activeWorkers < MIN_WORKERS;
        scaleStep = MIN_WORKERS - activeWorkers;
        ControlWorkers('*START' : scaleStep);

    when backlogCount > HIGH_WATERMARK and activeWorkers < MAX_WORKERS;
        scaleStep = 2;
        if (activeWorkers + scaleStep) > MAX_WORKERS;
            scaleStep = MAX_WORKERS - activeWorkers;
        endif;
        ControlWorkers('*START' : scaleStep);

    when backlogCount < LOW_WATERMARK and activeWorkers > MIN_WORKERS;
        ControlWorkers('*STOP' : 1);
endsl;

*inlr = *on;
return;
```

### 4.4 配置分钟级定时调度 (`WRKJOBSCDE`)
创建自刷新包装程序 `SCALESCHED.CLLE`：
```cl
PGM
    DCL VAR(&CURTIME)  TYPE(*CHAR) LEN(6)
    DCL VAR(&HH)       TYPE(*DEC)  LEN(2 0)
    DCL VAR(&MM)       TYPE(*DEC)  LEN(2 0)
    DCL VAR(&NEXTTIME) TYPE(*CHAR) LEN(6)

    CALL PGM(MYLIB/DTAQSCALE)

    RTVSYSVAL SYSVAL(QTIME) RTNVAR(&CURTIME)
    CHGVAR VAR(&HH) VALUE(%SST(&CURTIME 1 2))
    CHGVAR VAR(&MM) VALUE(%SST(&CURTIME 3 2))
    CHGVAR VAR(&MM) VALUE(&MM + 1)

    IF COND(&MM *GE 60) THEN(DO)
        CHGVAR VAR(&MM) VALUE(0)
        CHGVAR VAR(&HH) VALUE(&HH + 1)
        IF COND(&HH *GE 24) THEN(CHGVAR VAR(&HH) VALUE(0))
    ENDDO

    CHGVAR VAR(&NEXTTIME) VALUE(%CHAR(&HH) *CAT %CHAR(&MM) *CAT '00')
    CHGJOBSCDE JOB(DTAQ_SCALE) SCDTIME(&NEXTTIME)
ENDPGM
```
注册调度任务（只需执行一次）：
```cl
ADDJOBSCDE JOB(DTAQ_SCALE) CMD(CALL PGM(MYLIB/SCALESCHED)) +
           FRQ(*DAILY) SCDDATE(*CURRENT) SCDTIME('000100') SAVE(*YES)
```

---

## 5. 异常处理：毒丸消息隔离与死信重放（DLQ）

### 5.1 运维排查与修复语句
```sql
-- 1. 查看待处理的毒丸消息
SELECT ERR_ID, ERR_TIME, ERR_REASON, RAW_PAYLOAD
FROM MYLIB.ORD_ERR_LOG
WHERE REPLAY_STATUS = 'PENDING';

-- 2. 修正报文内容并标记为 READY（准备重放）
UPDATE MYLIB.ORD_ERR_LOG
SET RAW_PAYLOAD   = '{"orderId":"ORD_9999","amount":150.00}',
    REPLAY_STATUS = 'READY'
WHERE ERR_ID = 1024;
```

### 5.2 幂等批量重放工具 (`DLQREPLAY.SQLRPGLE`)
```rpgle
**FREE
ctl-opt dftactgrp(*no) actgrp(*caller) option(*srcstmt:*nodebugio);

dcl-s errId       int(20);
dcl-s payload     varchar(512);
dcl-s replayCount int(10) inz(0);

exec sql declare replay_cur cursor for
         select ERR_ID, RAW_PAYLOAD
         from MYLIB.ORD_ERR_LOG
         where REPLAY_STATUS = 'READY'
         order by ERR_ID asc
         for update of REPLAY_STATUS;

exec sql open replay_cur;

dow sqlcode = 0;
    exec sql fetch next from replay_cur into :errId, :payload;
    if sqlcode <> 0;
        leave;
    endif;

    monitor;
        exec sql call QSYS2.SEND_DATA_QUEUE(
            MESSAGE_DATA       => :payload,
            DATA_QUEUE         => 'ORD_REQ',
            DATA_QUEUE_LIBRARY => 'MYLIB'
        );

        exec sql update MYLIB.ORD_ERR_LOG
                 set REPLAY_STATUS = 'REPLAYED'
                 where current of replay_cur;

        replayCount += 1;
    on-error;
        snd-msg *escape ('[DLQReplay] 重放 ERR_ID=' + %char(errId) + ' 异常，已中止。');
        leave;
    endmon;
enddo;

exec sql close replay_cur;
snd-msg *info ('[DLQReplay] 成功回灌 ' + %char(replayCount) + ' 条消息至 ORD_REQ。');

*inlr = *on;
return;
```

---

## 6. Java 端实现：Spring Boot + JT400 连接池与异步非阻塞模型

### 6.1 Maven 依赖 (`pom.xml`)
```xml
<dependency>
    <groupId>net.sf.jt400</groupId>
    <artifactId>jt400</artifactId>
    <version>20.0.7</version>
</dependency>
```

### 6.2 配置文件 (`application.yml`)
```yaml
ibmi:
  host: 192.168.1.100
  user: APPUSER
  password: ${IBMI_PASSWORD}
  ssl:
    enabled: true
    trust-store: /app/certs/ibmi-truststore.jks
    trust-store-password: changeit
  pool:
    max-connections: 30
    initial-connections: 10
    max-lifetime-ms: 14400000    # 4小时定期轮换连接
    max-inactivity-ms: 900000    # 15分钟空闲回收
    cleanup-interval-ms: 300000  # 5分钟维护周期
    test-on-checkout: true
```

### 6.3 连接池配置类（支持普通与 TLS 加密模式） (`IbmiPoolConfig.java`)
```java
import com.ibm.as400.access.*;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "ibmi")
public class IbmiPoolConfig {

    private String host;
    private String user;
    private String password;
    private SslProperties ssl = new SslProperties();
    private PoolProperties pool = new PoolProperties();

    @Data
    public static class SslProperties {
        private boolean enabled = false;
        private String trustStore;
        private String trustStorePassword;
    }

    @Data
    public static class PoolProperties {
        private int maxConnections = 30;
        private int initialConnections = 10;
        private long maxLifetimeMs = 14400000L;
        private long maxInactivityMs = 900000L;
        private long cleanupIntervalMs = 300000L;
        private boolean testOnCheckout = true;
    }

    @Bean(destroyMethod = "close")
    public AS400ConnectionPool as400ConnectionPool() throws Exception {
        AS400ConnectionPool connectionPool = new AS400ConnectionPool();
        connectionPool.setMaxConnections(pool.getMaxConnections());
        connectionPool.setMaxLifetime(pool.getMaxLifetimeMs());
        connectionPool.setMaxInactivity(pool.getMaxInactivityMs());
        connectionPool.setCleanupInterval(pool.getCleanupIntervalMs());
        connectionPool.setTestConnectionOnCheckout(pool.isTestOnCheckout());
        connectionPool.setRunMaintenance(true);
        connectionPool.setGuiAvailable(false);

        if (ssl.isEnabled()) {
            System.setProperty("javax.net.ssl.trustStore", ssl.getTrustStore());
            System.setProperty("javax.net.ssl.trustStorePassword", ssl.getTrustStorePassword());
            log.info("启用 TLS 加密预热 IBM i DataQueue 连接池...");
            for (int i = 0; i < pool.getInitialConnections(); i++) {
                SecureAS400 secureSys = new SecureAS400(host, user, password);
                secureSys.connectService(AS400.DATAQUEUE);
                connectionPool.returnConnectionToPool(secureSys);
            }
        } else {
            connectionPool.fill(host, user, password, AS400.DATAQUEUE, pool.getInitialConnections());
        }
        return connectionPool;
    }

    @Bean
    public HealthIndicator ibmiPoolHealthIndicator(AS400ConnectionPool connectionPool) {
        return () -> Health.up()
                .withDetail("host", host)
                .withDetail("activeConnections", connectionPool.getActiveConnectionCount(host, user))
                .withDetail("availableConnections", connectionPool.getAvailableConnectionCount(host, user))
                .build();
    }
}
```

### 6.4 异步非阻塞多路复用管理器 (`AsyncIbmiQueueManager.java`)
通过 `CompletableFuture` + 独立后台监听线程，彻底避免阻塞 Tomcat HTTP 工作线程与连接池耗尽：
```java
import com.ibm.as400.access.*;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncIbmiQueueManager {

    private final AS400ConnectionPool pool;
    private final IbmiPoolConfig config;

    private final ConcurrentHashMap<String, CompletableFuture<String>> pendingRequests = new ConcurrentHashMap<>();
    private final ExecutorService listenerExecutor = Executors.newFixedThreadPool(2);
    private volatile boolean running = true;

    private static final String REQ_QUEUE = "/QSYS.LIB/MYLIB.LIB/ORD_REQ.DTAQ";
    private static final String RESP_QUEUE = "/QSYS.LIB/MYLIB.LIB/ORD_RESP.DTAQ";

    @PostConstruct
    public void startResponseListeners() {
        for (int i = 0; i < 2; i++) {
            listenerExecutor.submit(this::listenLoop);
        }
    }

    /**
     * 非阻塞发送并异步等待响应
     */
    public CompletableFuture<String> sendAsync(String orderId, String jsonPayload, long timeoutSeconds) {
        CompletableFuture<String> future = new CompletableFuture<>();
        pendingRequests.put(orderId, future);

        future.orTimeout(timeoutSeconds, TimeUnit.SECONDS)
              .whenComplete((res, ex) -> pendingRequests.remove(orderId));

        AS400 system = null;
        try {
            system = pool.getConnection(config.getHost(), config.getUser(), config.getPassword(), AS400.DATAQUEUE);
            DataQueue reqDq = new DataQueue(system, REQ_QUEUE);
            reqDq.write(jsonPayload);
        } catch (Exception e) {
            pendingRequests.remove(orderId);
            future.completeExceptionally(e);
        } finally {
            if (system != null) {
                // 关键：归还连接到池中，严禁调用 disconnectAllServices()
                pool.returnConnectionToPool(system);
            }
        }
        return future;
    }

    private void listenLoop() {
        AS400 listenerSystem = null;
        try {
            listenerSystem = config.getSsl().isEnabled()
                    ? new SecureAS400(config.getHost(), config.getUser(), config.getPassword())
                    : new AS400(config.getHost(), config.getUser(), config.getPassword());

            KeyedDataQueue respDq = new KeyedDataQueue(listenerSystem, RESP_QUEUE);
            String blankKey = String.format("%-20s", "");

            while (running && !Thread.currentThread().isInterrupted()) {
                // 使用 GT 匹配所有非空 Key，来一条收一条
                KeyedDataQueueEntry entry = respDq.read(blankKey, 5, "GT");
                if (entry != null) {
                    String orderId = entry.getKeyString().trim();
                    String responseJson = entry.getString();

                    CompletableFuture<String> future = pendingRequests.remove(orderId);
                    if (future != null) {
                        future.complete(responseJson);
                    } else {
                        log.warn("收到未知或已超时的订单回执: {}", orderId);
                    }
                }
            }
        } catch (Exception e) {
            log.error("IBM i 应答队列监听线程异常", e);
        } finally {
            if (listenerSystem != null) {
                listenerSystem.disconnectAllServices();
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        running = false;
        listenerExecutor.shutdownNow();
    }
}
```

---

## 7. 安全加固：开启 TLS/SSL 加密通信

1. **导出 IBM i 证书**：登录 IBM i 数字证书管理器（DCM: `https://<ibmi-ip>:2006/dcm`）-> 选择 `*SYSTEM` 存储库 -> 找到分配给 `Host Servers`（或 `QIBM_OS400_QZBS_SVR_DTAQ`）的服务器证书 -> 导出为 Base64 `.cer` 文件（`ibmi_server.cer`）。
2. **导入 Java TrustStore**：
   ```bash
   keytool -importcert            -alias ibmi-prod            -file ibmi_server.cer            -keystore /app/certs/ibmi-truststore.jks            -storepass changeit            -noprompt
   ```
3. **防火墙放行端口**：确保网络放行 IBM i TLS 主机服务器端口：**`9473`**（Data Queue TLS）、**`9476`**（Signon TLS）、**`9475`**（Remote Command TLS）。

---

## 8. 生产运维监控与数据库锁冲突排查

### 8.1 非破坏性监控队列积压与最大延迟
```sql
SELECT DATA_QUEUE_NAME,
       COUNT(*) AS 积压条数,
       MIN(MESSAGE_ENQUEUE_TIMESTAMP) AS 最早入队时间,
       TIMESTAMPDIFF(4, CHAR(CURRENT_TIMESTAMP - MIN(MESSAGE_ENQUEUE_TIMESTAMP))) AS 最大延迟分钟数,
       MIN(KEY_DATA) KEEP (DENSE_RANK FIRST ORDER BY MESSAGE_ENQUEUE_TIMESTAMP) AS 队首KEY
FROM QSYS2.DATA_QUEUE_ENTRIES
WHERE DATA_QUEUE_LIBRARY = 'MYLIB'
  AND DATA_QUEUE_NAME = 'ORD_REQ'
GROUP BY DATA_QUEUE_NAME;
```

### 8.2 排查数据库行锁冲突（Record Lock）
```sql
SELECT OBJECT_SCHEMA, OBJECT_NAME, LOCK_STATE, LOCK_STATUS, JOB_NAME, RELATIVE_RECORD_NUMBER
FROM QSYS2.RECORD_LOCK_INFO
WHERE OBJECT_SCHEMA = 'MYLIB'
  AND LOCK_STATUS = 'WAIT';
```
**锁优化建议**：
* 缩短热点表锁等待超时：`CHGPF FILE(MYLIB/INVENTORY) WAITRCD(3)`
* 热点更新使用 SQL 原子增量更新（`UPDATE ... SET QTY = QTY - :qty`），避免 RPG 原生 `CHAIN` 长时间持锁。

---

## 9. 上线前检查清单（Checklist）

- [ ] **持久化开启**：核心队列均已绑定 `JRN(MYLIB/QSQJRN)`。
- [ ] **Key 长度严格一致**：Java 端补空格长度（如 `%-20s`）与 `CRTDTAQ KEYLEN(20)` 完全匹配。
- [ ] **编码（CCSID）确认**：Java 端统一使用 `write(String)` / `getString()` 让 JT400 自动完成 UTF-8 与 EBCDIC（1388/935）转换，切勿使用 `byte[]`。
- [ ] **调度权限确认**：运行 `DTAQSCALE` 的调度用户具备 `*JOBCTL` 权限以查询 `ACTIVE_JOB_INFO`。
- [ ] **日志防爆**：所有 `ORDWRK*` 常驻作业均配置 `LOG(4 00 *NOLIST)`。
- [ ] **连接归还规范**：Java 业务代码统一通过模板归还连接（`returnConnectionToPool`），仅在进程销毁时调用 `close()`。
