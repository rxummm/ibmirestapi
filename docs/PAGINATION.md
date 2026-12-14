# 分页设计分析

> 日期：2026-12-14
> 范围：ibmirestapi API、ibmiops、ibmiportal、web

## 1. API 分页

| 端点 | 请求参数 | SQL | 响应 | 结论 |
|---|---|---|---|---|
| 通用查询 `GET /servers/{id}/{lib}/{table}` | `page`（0 起）、`size`（1–100，默认 20） | `SELECT COUNT(*)` + `OFFSET n ROWS FETCH NEXT m ROWS ONLY` | `{columns, rows, page, size, totalElements}` | 真分页（数据库层） |
| 订单 `GET /servers/{id}/orders` | `page`（0 起）、`size`（1–100，默认 10）+ 筛选项 | count + `OFFSET/FETCH`，`ORDER BY ORDER_ID` | `{content,page,size,totalElements}`（0 起） | 真分页 |
| 客户 `GET /servers/{id}/customers` | 同上 | count + `OFFSET/FETCH`，`ORDER BY CUSTOMER_ID` | 同上 | 真分页 |
| 订单游标 `GET /servers/{id}/orders/cursor` | `afterOrderId`、`size` + 筛选项 | `WHERE ORDER_ID > ? ORDER BY ORDER_ID`，取 size+1 判断 hasMore | `{content,size,hasMore,nextCursor}` | keyset 真分页 |
| 审计 `GET /admin/audit` | `page`（0 起）、`size`（1–100，默认 20）+ 过滤 | count + `OFFSET/FETCH`，`ORDER BY EVENT_TIME DESC` | `{content,page,size,totalElements}` | 真分页 |
| 服务器 / client / 库 / 表 / 菜单 | 无 | 全量 | 数组 | 不分页 |

### API 层结论

- **全部是数据库层真分页**，没有把整表读进内存再切片。
- 已知问题：
  1. 通用查询没有 `ORDER BY`，翻页时行顺序不稳定，可能重复或漏行。建议默认按主键排序，或要求调用方传排序列（白名单）。
  2. ~~模块接口请求页码 0 起，但响应里 MyBatis-Plus 的 `current` 是 1 起~~：已统一为 `{content,page,size,totalElements}`，全部 0 起。
  3. 每页都执行一次 `COUNT(*)`，大表下有成本；`OFFSET` 深分页也慢。
  4. 列表接口全量返回，数据多时需要分页。

## 2. 前端分页

| 项目 | 组件 | 数据来源 | 类型 |
|---|---|---|---|
| ibmiops | `QueryView` | API `?page&size` | 真分页 |
| ibmiops | `ModuleTestView` | API `?page&size` | 真分页 |
| portal | `TableDataPanel`（数据浏览） | API `?page&size` | 真分页 |
| portal | `RecordTable`（订单/客户） | API `?page&size` | 真分页 |
| web | `AuditView` | API `?page&size` | 真分页 |
| 其他 | 服务器/库/表/客户端列表 | 全量数组 | 不分页 |

### 前端结论

- **没有假分页**：没有发现“拿全量数据在前端 `slice` 分页”的实现。
- 有分页的页面全部把 `page/size` 传给后端，由数据库分页。
- 未分页的列表（库、表、服务器）在真实 IBM i 上可能很长，后续可加后端分页或虚拟滚动。

## 3. 待办

- [x] keyset（游标）分页：`GET /orders/cursor?size=&afterOrderId=`，返回 `{records,size,hasMore,nextCursor}`，避免深分页 `OFFSET`
- [ ] 通用查询默认排序（主键或白名单排序列）
- [x] 统一分页响应结构（`{content,page,size,totalElements}`，0 起）
- [ ] 列表接口按需分页
- [ ] 前端分页组件统一（减少各页重复状态）
