-- 运行时设置：控制库中的键值覆盖 application.yml 默认值。
-- SettingService 缓存全部行 30 秒；管理端写入后立即失效。
-- 删除某行即回到 application.yml（或 Properties 类）的默认值。

CREATE TABLE APP_SETTING (
  SETTING_KEY   VARCHAR(100) NOT NULL,
  SETTING_VALUE VARCHAR(500),
  VALUE_TYPE    VARCHAR(20),
  DESCRIPTION   VARCHAR(255),
  UPDATED_BY    VARCHAR(10),
  UPDATED_AT    TIMESTAMP,
  PRIMARY KEY (SETTING_KEY)
);

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('rate-limit.requests-per-minute', '600', 'int', '每客户端每分钟请求上限；0 表示禁用');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('access.reject-cooldown-days', '7', 'int', '申请被拒绝后的冷却天数；0 表示禁用');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('monitoring.simple-alerts.window-minutes', '5', 'int', '错误率告警统计窗口（分钟）');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('monitoring.simple-alerts.error-rate-threshold', '0.05', 'double', '触发告警的 5xx 错误率阈值（0..1）');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('monitoring.simple-alerts.min-requests', '10', 'int', '低于该请求数时不评估错误率');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('monitoring.simple-alerts.dedup-minutes', '10', 'int', '同类告警去重时间（分钟）');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('query.slow-threshold-ms', '1000', 'long', '查询耗时超过该值（毫秒）记录 SLOW QUERY；0 表示禁用');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('jt400.slow-threshold-ms', '1000', 'long', 'jt400 调用耗时超过该值（毫秒）记录 SLOW JT400；0 表示禁用');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('audit.retention-days', '0', 'int', '审计保留天数；0 表示不清理');

INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION)
  VALUES ('admin.allow-privileged-target-reset', 'false', 'boolean', '是否允许重置拥有 *SECADM 的目标账号');
