-- 增量列：由旧版 C1__control.sql 末尾的 ALTER 拆分而来。
-- 语句在旧库上可能已经执行过；ControlSchemaService 会忽略“列已存在”
-- （Db2 for i 42711 / H2 42S21），因此本脚本可安全重复执行。

ALTER TABLE ACCESS_REQUEST ADD COLUMN REQUEST_TYPE VARCHAR(16) DEFAULT 'GRANT';
ALTER TABLE MENU ADD COLUMN MENU_TYPE VARCHAR(16) DEFAULT 'MENU';
