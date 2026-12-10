# Todo 接口文档（RESTful）

> 基础路径：`/api/todos`　　鉴权：全部需要 `Authorization: Bearer <token>`
> 用户与认证接口见 [restful-migration.md](restful-migration.md)

## 1. 通用约定

### 1.1 响应结构

```json
{ "code": 200, "message": "成功", "data": {} }
```

### 1.2 HTTP 状态码

HTTP 状态码与 `body.code` 一一对应，前端应同时按两者处理：

| 情况 | HTTP 状态 | body.code |
|---|---|---|
| 正常 | 200 | 200 |
| 参数非法（空、超长、id 非数字、坏 JSON、没有要更新的字段） | 400 | 400 |
| 未登录 / token 失效 | 401 | 401 |
| 越权（查看别人的待办） | 403 | 403 |
| 不存在（待办/用户/接口路径） | 404 | 404 |
| 请求方式错误 | 405 | 405 |
| 重复/冲突（用户名已存在等） | 409 | 409 |
| Content-Type 不支持 | 415 | 415 |
| 系统异常 | 500 | 500 |

### 1.3 业务状态码

| code | 含义 |
|---|---|
| 200 | 成功 |
| 400 | 参数非法（空、超长、id 非数字、请求体不是合法 JSON、没有要更新的字段） |
| 401 | 未登录 / 登录失效 |
| 403 | 无权限（查看别人的待办详情） |
| 404 | 待办不存在，或不属于当前用户（更新/删除）；接口路径不存在 |
| 405 | 请求方式错误 |
| 409 | 冲突（用户名已存在等） |
| 415 | Content-Type 不支持 |
| 500 | 系统异常 |

### 1.4 数据结构

```json
{
  "id": 1,
  "title": "买菜",
  "content": "西红柿、鸡蛋",
  "status": false,
  "dueAt": "2026-12-10T18:00:00",
  "createdAt": "2026-12-07T13:15:00",
  "updatedAt": "2026-12-07T13:15:00"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| dueAt | datetime \| null | 截止时间，`null` 表示没有截止时间 |

`userId` 是内部字段，不返回给前端。

## 2. 接口列表

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/todos` | 创建待办 |
| GET | `/api/todos` | 分页查询列表 |
| GET | `/api/todos/{id}` | 查询单条详情 |
| PUT | `/api/todos/{id}` | 修改标题/内容/状态 |
| DELETE | `/api/todos/{id}` | 删除待办 |

## 3. 接口详情

### 3.1 创建

```http
POST /api/todos
Authorization: Bearer <token>
Content-Type: application/json

{ "title": "买菜", "content": "西红柿、鸡蛋", "dueAt": "2026-12-10T18:00:00" }
```

- `dueAt` 可选，不传或传 `null` 表示没有截止时间；
- 格式必须是 ISO `yyyy-MM-ddTHH:mm:ss`，否则 400；

```json
{ "code": 200, "message": "成功", "data": { "id": 1, "title": "买菜", "content": "西红柿、鸡蛋", "status": false, "createdAt": "...", "updatedAt": "..." } }
```

| 失败 | body |
|---|---|
| 标题为空 | `{"code":400,"message":"标题不能为空"}` |
| 标题超长 | `{"code":400,"message":"标题不能超过100个字符"}` |
| 内容为空 | `{"code":400,"message":"内容不能为空"}` |
| 内容超长 | `{"code":400,"message":"内容不能超过1000个字符"}` |

### 3.2 列表（分页）

```http
GET /api/todos?status=false&keyword=买&createdFrom=2026-12-01T00:00:00&createdTo=2026-12-31T23:59:59&sort=created&order=desc&page=1&size=20
Authorization: Bearer <token>
```

| 参数 | 必填 | 默认 | 说明 |
|---|---|---|---|
| status | 否 | 不筛 | `true` / `false` |
| keyword | 否 | 不筛 | 同时模糊匹配标题和内容 |
| createdFrom | 否 | 不筛 | 创建时间下限，ISO 格式 `yyyy-MM-ddTHH:mm:ss` |
| createdTo | 否 | 不筛 | 创建时间上限，ISO 格式 |
| dueFrom | 否 | 不筛 | 截止时间下限，ISO 格式 |
| dueTo | 否 | 不筛 | 截止时间上限，ISO 格式 |
| overdue | 否 | 不筛 | `true` 只看已逾期（未完成且截止时间已过） |
| sort | 否 | created | `created` / `updated` / `id` / `title` / `due`（非法值回退 created） |
| order | 否 | desc | `asc` / `desc`（非法值回退 desc） |
| page | 否 | 1 | 页码，小于 1 按 1 处理 |
| size | 否 | 20 | 每页条数，最大 100 |

补充说明：

- 排序带稳定兜底：主排序列相同时按 `id DESC`，翻页不会重复或漏数据；
- `createdFrom` / `createdTo` 格式错误 → `code=400`「时间格式错误，应为 yyyy-MM-ddTHH:mm:ss」；
- `createdFrom` 晚于 `createdTo` → `code=400`「起始时间不能晚于结束时间」。

```json
{ "code": 200, "data": { "total": 12, "page": 1, "size": 20, "list": [ ... ] } }
```

### 3.3 详情

```http
GET /api/todos/1
Authorization: Bearer <token>
```

| 情况 | 返回 |
|---|---|
| 正常 | `code=200` + 待办对象 |
| id 非数字 | `code=400`「参数格式错误: id」 |
| 不存在 | `code=404`「待办事项不存在」 |
| 别人的待办 | `code=403`「无权限查看该待办事项」 |

### 3.4 修改

```http
PUT /api/todos/1
Authorization: Bearer <token>
Content-Type: application/json

{ "title": "买菜（改）", "status": true, "dueAt": "2026-12-15T09:00:00" }
```

清除截止时间：

```json
{ "clearDue": true }
```

- **id 在路径里**，不再放进请求体；
- `title` / `content` / `status` / `dueAt` 都可选，但至少要传一个；
- `clearDue: true` 表示清空截止时间；`clearDue` 与 `dueAt` 不能同时传（400）；
- `clearDue` 只用于请求，不会出现在响应里；
- 只更新传了的字段；
- 成功返回更新后的完整对象。

| 情况 | 返回 |
|---|---|
| 没有任何字段 | `code=400`「没有需要更新的字段」 |
| 字段为空或超长 | `code=400` 对应提示 |
| id 不存在或不属于自己 | `code=404`「待办事项不存在」 |

### 3.5 删除

```http
DELETE /api/todos/1
Authorization: Bearer <token>
```

| 情况 | 返回 |
|---|---|
| 成功 | `{"code":200,"message":"成功","data":null}` |
| id 不存在或不属于自己 | `code=404`「待办事项不存在」 |

## 4. 调用示例

```powershell
# 登录拿 token
$login = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login `
         -ContentType 'application/json; charset=utf-8' `
         -Body '{"name":"tom","password":"123456"}'
$h = @{ Authorization = "Bearer $($login.data)" }

# 创建
$c = Invoke-RestMethod -Method Post http://localhost:8080/api/todos -Headers $h `
     -ContentType 'application/json; charset=utf-8' -Body '{"title":"买菜","content":"西红柿"}'

# 列表
Invoke-RestMethod "http://localhost:8080/api/todos?page=1&size=10" -Headers $h

# 详情
Invoke-RestMethod "http://localhost:8080/api/todos/$($c.data.id)" -Headers $h

# 标记完成
Invoke-RestMethod -Method Put "http://localhost:8080/api/todos/$($c.data.id)" -Headers $h `
     -ContentType 'application/json; charset=utf-8' -Body '{"status":true}'

# 删除
Invoke-RestMethod -Method Delete "http://localhost:8080/api/todos/$($c.data.id)" -Headers $h
```