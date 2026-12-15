-- 写权限元数据：需要加入写用户组（app.auth.write-groups）才能授予的 ACTION 菜单。
ALTER TABLE MENU ADD COLUMN REQUIRES_WRITE_GROUP CHAR(1) DEFAULT 'N';

UPDATE MENU SET REQUIRES_WRITE_GROUP = 'Y' WHERE MENU_KEY IN (
  'orders.edit', 'orders.delete', 'orders.import', 'orders.export',
  'calendar.sync', 'calendar.event'
);
