# 电商平台后端 · APIfox 接口测试方案

> 被测工程：`demo/`（Spring Boot 4.0.9 + MyBatis + MySQL + JWT）
> 接口：**13 个**　用例：**153 条**（P0 主链路 → P1 功能边界 → P2 安全/协议）
> 适用场景：本地联调自测、迭代回归、上线前验收

---

## 0. 五分钟上手

| 步骤 | 动作 | 在 APIfox 里的位置 |
|---|---|---|
| 1 | 导入契约 | 项目 → 导入数据 → OpenAPI/Swagger → 选 `docs/apifox/openapi.json` |
| 2 | 建环境 | 环境管理 → 新建「本地 dev」→ `baseUrl = http://localhost:8080` |
| 3 | 配鉴权 | 项目根目录 → 目录 Auth → Bearer Token → `{{token}}`（子接口自动继承） |
| 4 | 登录取 token | 跑「登录」接口 → 后置脚本把 `data` 写进环境变量 `token` |
| 5 | 跑主链路 | 自动化测试 → 新建场景「P0 主链路」→ 按 §6.4 编排 → 运行 |

导入后会自动生成 3 个目录：`01 认证` / `02 用户` / `03 待办`。
先做 §2.3 的 3 条环境自检，全绿再开始跑用例。

---

## 1. 被测对象

### 1.1 技术栈

| 层 | 选型 | 对测试的影响 |
|---|---|---|
| Web | Spring Boot 4.0.9 / JDK 21 | 默认端口 8080 |
| 持久层 | MyBatis（XML 映射） | SQL 行为要按 XML 逐条核对 |
| 数据库 | MySQL 8，库 `learn_backend` | 启动时执行 `schema.sql` 建表（IF NOT EXISTS，不清数据） |
| 鉴权 | JWT（HS256，24h）+ `users.token_version` | token 可被服务端主动作废 |
| 密码 | BCrypt | 库里无明文，造数据要走接口不能直接 INSERT |

### 1.2 接口清单

| # | 方法 | 路径 | 需要 token | 说明 |
|---|---|---|---|---|
| 1 | POST | `/api/auth/login` | 否 | 登录，`data` 返回 JWT |
| 2 | POST | `/api/auth/logout` | 是 | 退出，token_version+1 |
| 3 | POST | `/api/users` | 否 | 注册 |
| 4 | GET | `/api/users/me` | 是 | 当前用户 |
| 5 | GET | `/api/users/{id}` | 是 | 按 id 查，只能查自己 |
| 6 | PUT | `/api/users/me` | 是 | 改用户名 |
| 7 | PUT | `/api/users/me/password` | 是 | 改密码，旧 token 失效 |
| 8 | DELETE | `/api/users/me` | 是 | 注销，级联删待办 |
| 9 | POST | `/api/todos` | 是 | 创建待办 |
| 10 | GET | `/api/todos` | 是 | 列表：筛选 + 排序 + 分页 |
| 11 | GET | `/api/todos/{id}` | 是 | 详情 |
| 12 | PUT | `/api/todos/{id}` | 是 | 部分更新 |
| 13 | DELETE | `/api/todos/{id}` | 是 | 删除 |

### 1.3 五个决定用例写法的机制

1. **鉴权**：`TokenInterceptor` 拦 `/api/**`，仅放行 `POST /api/users`、`POST /api/auth/login`
   （放行按**路径**匹配，所以 `GET /api/users` 不需要 token，但它没有 GET 映射 → 405）。
2. **主动失效**：token 里带 `ver`，与库里 `token_version` 不一致即 401。退出、改密、注销都会 +1，
   **旧 token 立刻作废** —— 这决定了用例执行顺序（见 §5.2）。
3. **响应约定**：统一 `{code, message, data}`；**HTTP 状态码与 `body.code` 语义一致**，
   400/401/403/404/405/409/415/500 都返回对应的真实状态码（见 §3.2）。
4. **字段隐藏**：`password`、`tokenVersion` 永不返回；`userId`、`clearDue` 也永不返回。
   这些是**反向断言**的抓手。
5. **服务端权威**：创建待办时 `status` 被强制置 `false`，`userId` 只取 token，
   请求体里传这两个字段无效 —— 必须专门验证（TODO-13 / TODO-14）。

---

## 2. 测试环境

### 2.1 依赖清单

| 组件 | 版本要求 | 校验命令 |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| MySQL | 8.x，端口 3306 | `Test-NetConnection 127.0.0.1 -Port 3306` |
| 数据库 | `learn_backend`（连接串见 `application.yml`） | 启动日志无 `Communications link failure` |

### 2.2 启动方式（任选一种）

```powershell
# A. IDE 直接运行 DemoApplication（推荐，改代码即时生效）
# B. 命令行
cd D:\EcommercePlatform\demo
mvn spring-boot:run
# C. 打包运行
mvn -DskipTests package
java -jar target\demo-0.0.1-SNAPSHOT.jar
```

启动成功的标志：日志出现 `Tomcat started on port 8080` + `Started DemoApplication`。
首次启动会自动执行 `schema.sql` 建 `users` / `todos` 两张表。

> 💡 端口被占用时，不用停别人的服务，起一份副本即可：
> `mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=18080`，
> 然后把 APIfox 环境的 `baseUrl` 改成 `http://localhost:18080`。

> ⚠️ 本机实测踩到的两个坑（写在这里省你半小时）：
> 1. `mvn package` 可能因本地仓库里 `maven-surefire-plugin:3.5.6` 损坏而失败（缺 `SurefireReportParameters`）；
>    联网执行一次 `mvn -U package`，或直接跳过打包用 `spring-boot:run`。
> 2. 如果 Maven 报 `~/.m2/...\AccessDeniedException`，说明当前进程对 `~/.m2` 无写权限，
>    用 `-Dmaven.repo.local=<有写权限的目录>` 换个本地仓库即可。

### 2.3 环境自检（3 条必须全绿）

| # | 请求 | 期望 |
|---|---|---|
| 1 | `POST /api/users` `{"name":"selftest_<时间戳>","password":"123456"}` | `code=200` |
| 2 | `POST /api/auth/login` 同上账号 | `code=200`，`data` 是 `xxx.yyy.zzz` 三段式 JWT |
| 3 | `GET /api/users/me` 带该 token | `code=200` 且 `data.name` 等于注册名 |

第 3 条 `name` 若为 `null`，说明 `UserMapper.xml` 的 `resultMap`（`username → name`）没生效，
后续所有用例都会假失败，先修映射再测。

### 2.4 APIfox 环境变量

| 变量 | 初始值 | 用途 |
|---|---|---|
| `baseUrl` | `http://localhost:8080` | 前置 URL，所有接口用 `{{baseUrl}}/api/...` |
| `userA` | `demo_a` | 主账号 |
| `userB` | `demo_b` | 越权对比账号 |
| `userC` | `demo_c` | 注销专用（用完即弃） |
| `pwd` | `Demo#123456` | 初始密码 |
| `pwd2` | `654321` | 改密后的密码 |
| `token` | 空 | A 的 token（登录后置脚本写入） |
| `tokenB` | 空 | B 的 token |
| `todoId` | 空 | A 新建的待办 id |
| `otherTodoId` | 空 | B 的待办 id（越权用） |
| `ts` | 空 | 一次性后缀（`{{$timestamp}}`） |

两个环境变量建议**不要**用全局变量，否则多人协作时 token 互相覆盖。

---

## 3. 断言规范（本方案最关键的一节）

### 3.1 三层断言，缺一不可

```
① HTTP 状态码   → 只区分「401 / 其它」
② body.code     → 真正的业务结果
③ 业务字段      → data 里的关键值 / 不该出现的字段
```

### 3.2 必须双断言：HTTP 状态与 body.code 都要对

| 场景 | HTTP | body.code |
|---|---|---|
| 成功 | 200 | 200 |
| 参数非法 | **400** | 400 |
| 未登录 / token 失效 | **401** | 401 |
| 越权 | **403** | 403 |
| 不存在 | **404** | 404 |
| 方法不对 | **405** | 405 |
| 用户名重复 | **409** | 409 |
| Content-Type 不支持 | **415** | 415 |
| 系统异常 | **500** | 500 |

**HTTP 状态码和 `code` 必须同值。** 两个断言各管一段链路：HTTP 错了说明请求没走到预期的异常处理
（例如被过滤器/容器提前拒绝）；`code` 错了说明业务判断偏了。

> 历史背景：v1.0 的异常处理器把所有业务错误压成 HTTP 200，只靠 `code` 表达，所以旧断言只断 `code`。
> v1.1 起改为真实状态码，断言必须两个都写。

### 3.3 断言脚本模板（直接复制）

```js
// ① 成功类
const r = pm.response.json();
pm.test('HTTP 200', () => pm.response.to.have.status(200));
pm.test('code=200', () => pm.expect(r.code).to.eql(200));
pm.test('data 非空', () => pm.expect(r.data).to.not.be.null);
```

```js
// ② 业务错误类（HTTP 与 code 同值）
const r = pm.response.json();
pm.test('HTTP ' + EXPECT_CODE, () => pm.response.to.have.status(EXPECT_CODE));
pm.test('code=' + EXPECT_CODE, () => pm.expect(r.code).to.eql(EXPECT_CODE));
// 提示语只断"包含关键片段"，避免文案微调就误报
pm.test('message 命中', () => pm.expect(r.message).to.include('标题不能为空'));
```

```js
// ③ 兜底异常类（未预期异常统一 500）
const r = pm.response.json();
pm.test('HTTP 500', () => pm.response.to.have.status(500));
pm.test('code=500', () => pm.expect(r.code).to.eql(500));
pm.test('不泄露堆栈', () => pm.expect(r.message).to.eql('系统繁忙，请稍后再试'));
```

```js
// ④ 反向断言：内部字段绝不能出现
const d = pm.response.json().data;
['password', 'tokenVersion', 'userId', 'clearDue'].forEach(k => {
  pm.test(`响应不应包含 ${k}`, () => pm.expect(d).to.not.have.property(k));
});
```

```js
// ⑤ 分页结构断言
const d = pm.response.json().data;
pm.test('分页字段齐全', () => {
  pm.expect(d).to.have.all.keys('total', 'page', 'size', 'list');
  pm.expect(d.list).to.be.an('array');
  pm.expect(d.list.length).to.be.at.most(d.size);
});
```

### 3.4 四个常见误判

| 误判 | 后果 | 正确做法 |
|---|---|---|
| 只断 HTTP 状态 | 异常用例假绿 | 双断言 |
| `message` 全等匹配 | 文案改一个字就红 | `include` 关键片段 |
| 用例间共享 `todoId` 但顺序不固定 | 随机 404 | 用「测试场景」串行，或每条用例自建数据 |
| 用同一个账号跑完"退出/改密"再跑其它 | 后面全 401 | 失效类用例放最后 / 用一次性账号 |

---

## 4. 用例矩阵（153 条）

图例：`P` 优先级（P0 冒烟必过 / P1 迭代必过 / P2 建议覆盖）

### 4.1 认证（17 条）

#### POST /api/auth/login

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| AUTH-01 | 正常登录 | 正确 name + password | 200 | 200 | 成功，`data` 为 JWT | P0 |
| AUTH-02 | 密码错误 | 正确 name + 错密码 | 401 | 401 | 用户名或密码错误 | P0 |
| AUTH-03 | 用户不存在 | 不存在的 name | 401 | 401 | 用户不存在 | P1 |
| AUTH-04 | name 缺失 | 只传 password | 200 | 400 | 用户名不能为空 | P1 |
| AUTH-05 | name 空串 | `name:""` | 200 | 400 | 用户名不能为空 | P1 |
| AUTH-06 | name 全空格 | `name:"   "` | 200 | 400 | 用户名不能为空 | P2 |
| AUTH-07 | name 超长 | 51 个 `a` | 200 | 400 | 用户名不能超过50个字符 | P2 |
| AUTH-08 | name 前后空格 | `" demo_a "` | 200 | 200 | 成功（trim 后匹配） | P1 |
| AUTH-09 | password 缺失 | 只传 name | 200 | 400 | 密码不能为空 | P1 |
| AUTH-10 | 非法 JSON | body 为 `{"name":` | 200 | 400 | 请求体格式错误 | P1 |
| AUTH-11 | 空 body | 无请求体 | 200 | 400 | 请求体格式错误 | P2 |
| AUTH-12 | 大小写变体 | `name` 传大写形式 | 200 | 200 | 实测：大小写不敏感，能正常登录（见 R10） | P2 |
| AUTH-13 | 多余字段 | 额外传 `role:"admin"` | 200 | 200 | 成功（字段被忽略） | P2 |

#### POST /api/auth/logout

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| AUTH-20 | 正常退出 | 带有效 token | 200 | 200 | 成功，`data=null` | P0 |
| AUTH-21 | 退出后旧 token 失效 | 用刚退出的 token 调 `/api/users/me` | 401 | 401 | 登录已失效，请重新登录 | P0 |
| AUTH-22 | 无 token 退出 | 不带 Authorization | 401 | 401 | 未登录，请先登录 | P1 |
| AUTH-23 | 重复退出 | 用已失效 token 再退出 | 401 | 401 | 登录已失效，请重新登录 | P2 |

### 4.2 用户（45 条）

#### POST /api/users（注册）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-01 | 正常注册 | 新用户名 + 6 位密码 | 200 | 200 | 成功，`data=null` | P0 |
| USER-02 | 用户名重复 | 用已存在的 name | 200 | 409 | 用户名已存在 | P0 |
| USER-03 | name 为空 | `name:""` | 200 | 400 | 用户名不能为空 | P1 |
| USER-04 | name 51 字 | 51 个字符 | 200 | 400 | 用户名不能超过50个字符 | P2 |
| USER-05 | 密码 5 位（下边界外） | `12345` | 200 | 400 | 密码长度不能小于6位 | P1 |
| USER-06 | 密码 6 位（下边界） | `123456` | 200 | 200 | 成功 | P1 |
| USER-07 | 密码 64 位（上边界） | 64 个字符 | 200 | 200 | 成功 | P2 |
| USER-08 | 密码 65 位（上边界外） | 65 个字符 | 200 | 400 | 密码长度不能超过64位 | P2 |
| USER-09 | name 带首尾空格 | `" apifox_x "` | 200 | 200 | 成功后按 trim 名登录 | P2 |
| USER-10 | 无 Content-Type | 不设 `Content-Type` 直接发 JSON | **200** | **500** | 实测：报「系统繁忙，请稍后再试」，应为 415（R4） | P2 |
| USER-11 | 并发同名注册 | 10 个并发同 name | 200 | 1×200 + 9×409 | 数据库唯一索引兜底 | P2 |

#### GET /api/users/me

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-20 | 正常查询 | 有效 token | 200 | 200 | `data.name` = 注册名 | P0 |
| USER-21 | 内部字段不返回 | 同上 | 200 | 200 | 无 `password`/`tokenVersion` | P1 |
| USER-22 | 无 Authorization | 不带头 | 401 | 401 | 未登录，请先登录 | P0 |
| USER-23 | 非 Bearer 前缀 | `Authorization: Token xxx` | 401 | 401 | 未登录，请先登录 | P1 |
| USER-24 | 小写 bearer | `authorization: bearer xxx` | 401 | 401 | 未登录，请先登录（前缀大小写敏感） | P2 |
| USER-25 | 随机字符串 token | `Bearer abc.def.ghi` | 401 | 401 | 登录已失效，请重新登录 | P1 |
| USER-26 | Bearer 后为空 | `Authorization: Bearer ` | 401 | 401 | 登录已失效，请重新登录 | P2 |
| USER-27 | 伪造签名 | 用其它密钥签的 JWT | 401 | 401 | 登录已失效，请重新登录 | P2 |

#### GET /api/users/{id}

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-30 | 查自己 | `id` = 自己的 id | 200 | 200 | 成功 | P0 |
| USER-31 | 查别人 | `id` = B 的 id | 200 | 403 | 只能查看自己的信息 | P0 |
| USER-32 | id 不存在 | `id=999999` | 200 | 403 | 只能查看自己的信息（先判权后查库，见 R6） | P1 |
| USER-33 | id=0 | `id=0` | 200 | 403 | 只能查看自己的信息 | P2 |
| USER-34 | id 非数字 | `id=abc` | 200 | 400 | 参数格式错误: id | P1 |
| USER-35 | id 负数 | `id=-1` | 200 | 403 | 只能查看自己的信息 | P2 |

#### PUT /api/users/me（改用户名）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-40 | 正常改名 | `{"name":"demo_a2"}` | 200 | 200 | `data.name` 为新名 | P0 |
| USER-41 | 改成别人的名字 | `{"name":"demo_b"}` | 200 | 409 | 用户名已存在 | P1 |
| USER-42 | 改成自己当前名 | `{"name":"<当前名>"}` | 200 | 200 | 幂等成功，不算重名 | P2 |
| USER-43 | name 为空 | `{"name":""}` | 200 | 400 | 用户名不能为空 | P1 |
| USER-44 | name 51 字 | 51 个字符 | 200 | 400 | 用户名不能超过50个字符 | P2 |
| USER-45 | 改名后旧 token 仍可用 | 改名后立刻调 `/me` | 200 | 200 | 改名不 bump 版本号 | P2 |

#### PUT /api/users/me/password（改密码）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-50 | 正常改密 | 正确旧密码 + 合规新密码 | 200 | 200 | 成功 | P0 |
| USER-51 | 改密后旧 token 失效 | 用改密前的 token 调 `/me` | 401 | 401 | 登录已失效，请重新登录 | P0 |
| USER-52 | 新密码可登录 | 用 `pwd2` 登录 | 200 | 200 | 成功 | P0 |
| USER-53 | 旧密码错误 | `oldPassword` 填错 | 200 | 400 | 旧密码错误 | P1 |
| USER-54 | 新密码 5 位 | `newPassword:"12345"` | 200 | 400 | 新密码长度需在6-64位之间 | P1 |
| USER-55 | 新密码 65 位 | 65 个字符 | 200 | 400 | 新密码长度需在6-64位之间 | P2 |
| USER-56 | 旧密码缺失 | 只传 newPassword | 200 | 400 | 旧密码不能为空 | P1 |
| USER-57 | 新密码缺失 | 只传 oldPassword | 200 | 400 | 新密码不能为空 | P1 |
| USER-58 | 新旧密码相同 | 两次都传 `123456` | 200 | 200 | 允许（无此限制） | P2 |

#### DELETE /api/users/me（注销）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| USER-60 | 正常注销 | 用 `demo_c` 的 token | 200 | 200 | 成功，`data=null` | P0 |
| USER-61 | 注销后 token 失效 | 用原 token 调 `/me` | 401 | 401 | 登录已失效，请重新登录 | P0 |
| USER-62 | 注销后无法登录 | 用 c 的账号密码登录 | 401 | 401 | 用户不存在 | P1 |
| USER-63 | 级联删除待办 | c 先建 2 条待办再注销 | 200 | 200 | 注销成功后待办一并消失 | P1 |
| USER-64 | 重复注销 | 用已失效 token 再删 | 401 | 401 | 登录已失效，请重新登录 | P2 |

### 4.3 待办（79 条）

#### POST /api/todos（创建）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| TODO-01 | 最小字段创建 | `{title, content}` | 200 | 200 | `status=false`、`dueAt=null`、`id>0` | P0 |
| TODO-02 | 带截止时间 | `dueAt:"2026-12-10T18:00:00"` | 200 | 200 | `dueAt` 原样回显 | P0 |
| TODO-03 | title 缺失 | 只传 content | 200 | 400 | 标题不能为空 | P1 |
| TODO-04 | title 全空格 | `title:"   "` | 200 | 400 | 标题不能为空 | P1 |
| TODO-05 | title 100 字（边界） | 100 个字符 | 200 | 200 | 成功 | P1 |
| TODO-06 | title 101 字 | 101 个字符 | 200 | 400 | 标题不能超过100个字符 | P2 |
| TODO-07 | content 缺失 | 只传 title | 200 | 400 | 内容不能为空 | P1 |
| TODO-08 | content 1000 字（边界） | 1000 个字符 | 200 | 200 | 成功 | P2 |
| TODO-09 | content 1001 字 | 1001 个字符 | 200 | 400 | 内容不能超过1000个字符 | P2 |
| TODO-10 | 首尾空格被 trim | `title:" 买菜 "` | 200 | 200 | 返回的 title 无首尾空格 | P2 |
| TODO-11 | dueAt 用空格分隔 | `"2026-12-10 18:00:00"` | 200 | 400 | 请求体格式错误 | P1 |
| TODO-12 | dueAt 非法值 | `"2026-13-45T99:99:99"` | 200 | 400 | 请求体格式错误 | P2 |
| TODO-13 | 客户端传 status | `{"title","content","status":true}` | 200 | 200 | **返回 `status=false`**（服务端强制） | P1 |
| TODO-14 | 请求体注入 userId | 传别人的 `userId` | 200 | 200 | 数据归属当前 token 用户 | P1 |
| TODO-15 | 空 JSON | `{}` | 200 | 400 | 标题不能为空 | P1 |
| TODO-16 | 50 个 emoji 标题 | 长度按 UTF-16 计 = 100 | 200 | 200 | 成功（1 emoji 算 2 字符） | P2 |
| TODO-17 | 51 个 emoji 标题 | UTF-16 长度 102 | 200 | 400 | 标题不能超过100个字符 | P2 |
| TODO-18 | 无 token | 不带 Authorization | 401 | 401 | 未登录，请先登录 | P0 |
| TODO-19 | 标题含 HTML | `<script>alert(1)</script>` | 200 | 200 | 原样存储（XSS 由前端负责，见 R8） | P2 |

#### GET /api/todos（列表）

| ID | 场景 | 请求要点 | HTTP | code | 说明/期望 | P |
|---|---|---|---|---|---|---|
| TODO-30 | 默认查询 | 无参数 | 200 | 200 | `page=1,size=20` | P0 |
| TODO-31 | 未完成筛选 | `status=false` | 200 | 200 | 列表全为 `status=false` | P0 |
| TODO-32 | 已完成筛选 | `status=true` | 200 | 200 | 列表全为 `status=true` | P0 |
| TODO-33 | 关键字命中标题 | `keyword=买菜` | 200 | 200 | `total≥1` 且标题含关键字 | P0 |
| TODO-34 | 关键字命中内容 | keyword 只在 content 里出现 | 200 | 200 | 能查到 | P1 |
| TODO-35 | 关键字无命中 | `keyword=zzz不存在` | 200 | 200 | `total=0, list=[]` | P1 |
| TODO-36 | 关键字含 `%` | `keyword=%` | 200 | 200 | **实测：返回全量**（LIKE 未转义，R3） | P2 |
| TODO-37 | 关键字含 `_` | `keyword=_` | 200 | 200 | 命中任意单字符 | P2 |
| TODO-38 | 关键字含单引号 | `keyword='` | 200 | 200 | 无注入，`total=0` | P2 |
| TODO-39 | 创建时间区间 | `createdFrom/createdTo` 覆盖今天 | 200 | 200 | 命中 | P1 |
| TODO-40 | 区间反了 | `createdFrom > createdTo` | 200 | 400 | 起始时间不能晚于结束时间 | P1 |
| TODO-41 | 截止时间区间反了 | `dueFrom > dueTo` | 200 | 400 | 起始时间不能晚于结束时间 | P2 |
| TODO-42 | 创建时间格式错 | `createdFrom=2026/12/01` | 200 | 400 | 时间格式错误，应为 yyyy-MM-ddTHH:mm:ss | P1 |
| TODO-43 | 截止时间格式错 | `dueTo=20261201` | 200 | 400 | 时间格式错误，应为 yyyy-MM-ddTHH:mm:ss | P2 |
| TODO-44 | 只看逾期 | `overdue=true` | 200 | 200 | 只返回未完成且 `dueAt < now` | P0 |
| TODO-45 | overdue=false | `overdue=false` | 200 | 200 | 不加逾期条件 | P2 |
| TODO-46 | 按标题升序 | `sort=title&order=asc` | 200 | 200 | 标题字典序升序 | P1 |
| TODO-47 | 按更新时间升序 | `sort=updated&order=asc` | 200 | 200 | `updatedAt` 升序 | P1 |
| TODO-48 | 按截止时间排序 | `sort=due&order=asc` | 200 | 200 | 无 `dueAt` 的排最后 | P2 |
| TODO-49 | 非法 sort | `sort=hack` | 200 | 200 | 回退按 created 排序 | P2 |
| TODO-50 | 非法 order | `order=sideways` | 200 | 200 | 回退 desc | P2 |
| TODO-51 | page=0 | `page=0` | 200 | 200 | 响应 `page=1` | P1 |
| TODO-52 | page 负数 | `page=-5` | 200 | 200 | 响应 `page=1` | P2 |
| TODO-53 | size=0 | `size=0` | 200 | 200 | 响应 `size=20` | P2 |
| TODO-54 | size 超上限 | `size=1000` | 200 | 200 | 响应 `size=100`，`list.length≤100` | P1 |
| TODO-55 | size=101 | `size=101` | 200 | 200 | 响应 `size=100` | P2 |
| TODO-56 | page 超界 | `page=999` | 200 | 200 | `total` 正常、`list=[]` | P2 |
| TODO-57 | 类型不匹配 | `status=abc` | 200 | 400 | 参数格式错误: status | P1 |
| TODO-58 | 用户隔离 | A 查询，B 有数据 | 200 | 200 | 结果里没有任何 B 的待办 | P0 |
| TODO-59 | 翻页不重不漏 | 25 条数据，`size=10` 翻 3 页 | 200 | 200 | 3 页 id 并集 25 个、无重复 | P1 |
| TODO-60 | total 与 list 一致 | 任意查询 | 200 | 200 | `list.length ≤ size`，`total ≥ list.length` | P1 |
| TODO-61 | 无 token | 不带 Authorization | 401 | 401 | 未登录，请先登录 | P0 |

#### GET /api/todos/{id}（详情）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| TODO-70 | 查自己的 | A 的待办 id | 200 | 200 | 成功 | P0 |
| TODO-71 | 查别人的 | B 的待办 id | 200 | 403 | 无权限查看该待办事项 | P0 |
| TODO-72 | 不存在 | `id=999999` | 200 | 404 | 待办事项不存在 | P1 |
| TODO-73 | 已删除 | 删掉后再查 | 200 | 404 | 待办事项不存在 | P2 |
| TODO-74 | id 非数字 | `id=abc` | 200 | 400 | 参数格式错误: id | P1 |
| TODO-75 | id 溢出 int | `id=2147483648` | 200 | 400 | 参数格式错误: id | P2 |

#### PUT /api/todos/{id}（更新）

| ID | 场景 | 请求要点 | HTTP | code | 说明/期望 | P |
|---|---|---|---|---|---|---|
| TODO-80 | 只改标题 | `{"title":"新标题"}` | 200 | 200 | 其余字段不变（部分更新） | P0 |
| TODO-81 | 标记完成 | `{"status":true}` | 200 | 200 | `status=true` | P0 |
| TODO-82 | 改回未完成 | `{"status":false}` | 200 | 200 | `status=false` | P2 |
| TODO-83 | 设置截止时间 | `{"dueAt":"2026-12-20T09:00:00"}` | 200 | 200 | `dueAt` 生效 | P1 |
| TODO-84 | 清空截止时间 | `{"clearDue":true}` | 200 | 200 | `dueAt=null` | P1 |
| TODO-85 | 清空与设置同时传 | `{"clearDue":true,"dueAt":"..."}` | 200 | 400 | 不能同时设置截止时间和清空标志 | P1 |
| TODO-86 | 空对象 | `{}` | 200 | 400 | 没有需要更新的字段 | P1 |
| TODO-87 | 标题传空串 | `{"title":""}` | 200 | 400 | 标题不能为空 | P1 |
| TODO-88 | 标题 101 字 | 101 个字符 | 200 | 400 | 标题不能超过100个字符 | P2 |
| TODO-89 | 内容传空串 | `{"content":""}` | 200 | 400 | 内容不能为空 | P2 |
| TODO-90 | 改别人的 | 用 B 的 token 改 A 的待办 | 200 | 404 | 待办事项不存在（与 GET 的 403 不一致，见 R5） | P1 |
| TODO-91 | 不存在 | `id=999999` | 200 | 404 | 待办事项不存在 | P1 |
| TODO-92 | 未传字段不被清空 | 只传 title，检查 content/status | 200 | 200 | 其余字段保持原值 | P1 |
| TODO-93 | updatedAt 会变 | 更新前后对比 | 200 | 200 | `updatedAt` 变大，`createdAt` 不变 | P2 |
| TODO-94 | 响应不含内部字段 | 任意更新 | 200 | 200 | 无 `clearDue`/`userId` | P2 |
| TODO-95 | 无 token | 不带 Authorization | 401 | 401 | 未登录，请先登录 | P0 |

#### DELETE /api/todos/{id}（删除）

| ID | 场景 | 请求要点 | HTTP | code | message | P |
|---|---|---|---|---|---|---|
| TODO-100 | 正常删除 | A 的待办 | 200 | 200 | 成功，`data=null` | P0 |
| TODO-101 | 删后再查 | 立刻 GET 同 id | 200 | 404 | 待办事项不存在 | P0 |
| TODO-102 | 重复删除 | 同一个 id 再删一次 | 200 | 404 | 待办事项不存在 | P1 |
| TODO-103 | 删别人的 | B 的 token 删 A 的待办 | 200 | 404 | 待办事项不存在 | P0 |
| TODO-104 | id 非数字 | `id=abc` | 200 | 400 | 参数格式错误: id | P1 |
| TODO-105 | 无 token | 不带 Authorization | 401 | 401 | 未登录，请先登录 | P0 |

### 4.4 通用 / 协议层（12 条）

| ID | 场景 | 请求要点 | HTTP | code | 说明 | P |
|---|---|---|---|---|---|---|
| COMMON-01 | 未知路径（带 token） | `GET /api/not-exist` | 200 | 404 | 接口不存在: /api/not-exist | P0 |
| COMMON-02 | 未知路径（无 token） | 同上不带头 | **200** | **404** | **实测：直接 404，不经鉴权**（拦截器只覆盖已映射路由，见 R13） | P1 |
| COMMON-03 | 旧路径已下线 | `POST /api/todo/add` | 200 | 404 | 接口不存在: /api/todo/add | P1 |
| COMMON-04 | 方法不支持 | `GET /api/auth/login` | 200 | 405 | 请求方式错误 | P1 |
| COMMON-05 | 方法不支持 | `PATCH /api/todos` | 200 | 405 | 请求方式错误 | P2 |
| COMMON-06 | CORS 预检 | `OPTIONS /api/todos` + `Origin` | 200 | — | 返回 `Access-Control-Allow-*` | P1 |
| COMMON-07 | 跨域响应头 | 任意请求带 `Origin` | 200 | — | `Access-Control-Allow-Origin: *` | P2 |
| COMMON-08 | 401 用真状态码 | 断 `HTTP=401 且 code=401` | 401 | 401 | 与其它业务错误的唯一差异点 | P0 |
| COMMON-09 | 响应编码 | 任意成功请求 | 200 | — | `Content-Type: application/json`，中文不乱码 | P2 |
| COMMON-10 | 并发创建 | 20 个并发 `POST /api/todos` | 200 | 200 | 全部成功且 id 不重复 | P2 |
| COMMON-11 | 超大请求体 | title/content 各 1MB | — | 400 或 500 | 无大小限制（见 R7），记录实际行为 | P2 |
| COMMON-12 | 列表性能基线 | 100 条数据 `size=100` | 200 | 200 | 本地响应 < 500ms | P2 |

---

## 5. 测试数据与执行顺序

### 5.1 三个账号，各司其职

| 账号 | 用途 | 会被"失效"吗 |
|---|---|---|
| `demo_a` | 主账号：CRUD、筛选、分页 | 会（改密/退出用例后失效，需重新登录） |
| `demo_b` | 越权对比、他人数据归属 | 稳定，不要对它做改密/退出 |
| `demo_c_<ts>` | 注销专用，用完即删 | 一次性 |

注册用例是**幂等**的：已存在返回 `409`，在场景里把 `409` 也视为"准备成功"即可重复运行。

### 5.2 执行顺序（关键）

```
① 准备数据（注册 a/b、各建几条待办）
② 登录 a / b  →  拿 token、tokenB
③ 用户读接口（me / byId）
④ 待办全链路（创建 → 详情 → 更新 → 列表筛选 → 删除）
⑤ 越权用例（用 tokenB 访问 a 的数据）
⑥ 协议层用例（404/405/OPTIONS/并发）
⑦ 失效类用例（改密 / 退出 / 注销）  ←  必须最后
```

**为什么必须最后**：`token_version` 是全局开关，`退出`、`改密`、`注销` 任意一个都会让该账号**所有** token 立即失效。
如果把它们放在中间，后面所有用例都会 401 —— 这是本套接口最容易"连坐"的地方。

### 5.3 数据构造

用下面的脚本一次性造 25 条待办（翻页用例 TODO-59 需要），其中 2 条带过去的 `dueAt`（逾期用例 TODO-44 需要）：

```powershell
$base = 'http://localhost:8080'
$login = Invoke-RestMethod -Method Post "$base/api/auth/login" -ContentType 'application/json; charset=utf-8' `
         -Body '{"name":"demo_a","password":"Demo#123456"}'
$h = @{ Authorization = "Bearer $($login.data)" }
0..24 | ForEach-Object {
  $due = if ($_ -lt 2) { (Get-Date).AddDays(-3).ToString('yyyy-MM-ddTHH:mm:ss') } else { $null }
  $body = @{ title = "批量待办 $_"; content = "内容 $_"; dueAt = $due } | ConvertTo-Json -Compress
  Invoke-RestMethod -Method Post "$base/api/todos" -Headers $h -ContentType 'application/json; charset=utf-8' -Body $body | Out-Null
}
"done"
```

越权数据：用 `demo_b` 建 1 条待办，把返回的 `id` 存进环境变量 `otherTodoId`。

### 5.4 清理

| 清理对象 | 方式 |
|---|---|
| `demo_a` 的待办 | 场景末尾循环 `DELETE /api/todos/{id}` |
| `demo_c` 账号 | `DELETE /api/users/me` 一步搞定（级联删待办） |
| 批量造的 25 条 | 直接 `DELETE FROM todos WHERE title LIKE '批量待办%';` |

---

## 6. APIfox 工程结构

### 6.1 目录树

```
电商平台后端接口
├── 01 认证
│   ├── POST 登录            ├─ 用例：正常/密码错/参数错
│   └── POST 退出            └─ 用例：正常/未登录/失效token
├── 02 用户
│   ├── POST 注册            ├─ 用例：正常/重名/长度边界
│   ├── GET  当前用户        ├─ 用例：正常/无token/坏token
│   ├── GET  按id查用户      ├─ 用例：自己/别人/不存在/非数字
│   ├── PUT  改用户名        └─ 用例：正常/重名/边界
│   ├── PUT  改密码          └─ 用例：正常/旧密码错/长度
│   └── DELETE 注销
├── 03 待办
│   ├── POST 创建待办
│   ├── GET  待办列表
│   ├── GET  待办详情
│   ├── PUT  更新待办
│   └── DELETE 删除待办
└── 99 协议层
    ├── 404 未知路径
    ├── 405 方法不支持
    └── OPTIONS 预检
```

### 6.2 鉴权怎么配（不要用脚本塞 header）

1. 项目根目录 → **Auth** → 类型选 `Bearer Token` → 值填 `{{token}}`
2. 子目录/接口自动继承
3. 把 `POST /api/auth/login`、`POST /api/users` 两个接口的 Auth 改为**「无鉴权」**（它们不走 token）
4. 需要验证"无 token / 坏 token"的用例，单独把该用例 Auth 也设为「无鉴权」，再手写 `Authorization` 头

比脚本可靠：脚本 `pm.request.headers.add` 容易和继承来的头重复。

### 6.3 两个必备脚本

**登录接口 · 后置脚本**（提取 token 并断言）

```js
const r = pm.response.json();
pm.test('HTTP 200', () => pm.response.to.have.status(200));
pm.test('code=200', () => pm.expect(r.code).to.eql(200));
pm.test('返回 JWT', () => pm.expect(r.data).to.match(/^[\w-]+\.[\w-]+\.[\w-]+$/));

// 根据账号名分流写变量，A/B 各存一份互不覆盖
const name = JSON.parse(pm.request.body.raw || '{}').name;
pm.environment.set(name === pm.environment.get('userB') ? 'tokenB' : 'token', r.data);
```

**创建待办 · 后置脚本**（把 id 传给后续用例）

```js
const r = pm.response.json();
pm.test('创建成功', () => pm.expect(r.code).to.eql(200));
pm.environment.set('todoId', r.data.id);
pm.test('新待办默认未完成', () => pm.expect(r.data.status).to.eql(false));
```

### 6.4 测试场景「P0 主链路」（13 步，一键回归）

| 步 | 接口 | 关键断言 | 变量流转 |
|---|---|---|---|
| 1 | POST /api/users（a） | `code ∈ {200,409}` | — |
| 2 | POST /api/users（b） | `code ∈ {200,409}` | — |
| 3 | POST /api/auth/login（a） | `code=200` | → `token` |
| 4 | POST /api/auth/login（b） | `code=200` | → `tokenB` |
| 5 | GET /api/users/me | `data.name` 正确、无 `password` | — |
| 6 | POST /api/todos | `code=200`、`status=false` | → `todoId` |
| 7 | GET /api/todos/{todoId} | `code=200` | — |
| 8 | PUT /api/todos/{todoId} | `status=true` | — |
| 9 | GET /api/todos?status=true | `total≥1` | — |
| 10 | GET /api/todos/{todoId}（tokenB） | `code=403` | — |
| 11 | PUT /api/todos/{todoId}（tokenB） | `code=404` | — |
| 12 | DELETE /api/todos/{todoId} | `code=200` | — |
| 13 | GET /api/todos/{todoId} | `code=404` | — |

场景设置：**串行执行**、失败继续（便于一次看全）、每步超时 10s。

### 6.5 数据集（边界值参数化）

`POST /api/todos` 的 title 边界可以做成数据集跑一轮，避免手写 5 条用例：

| title 长度 | 期望 code |
|---|---|
| 1 | 200 |
| 99 | 200 |
| 100 | 200 |
| 101 | 400 |
| 0（空串） | 400 |

在 APIfox 里用「数据集」CSV：列名 `title`、`expectCode`，场景选「数据集迭代」，断言里用 `pm.expect(r.code).to.eql(Number(pm.iterationData.get('expectCode')))`。

---

## 7. 通过标准

### 7.1 准入（不满足不开始）

- [ ] 服务启动成功，`Tomcat started on port 8080`
- [ ] `users` / `todos` 两表存在
- [ ] §2.3 三条环境自检全绿
- [ ] APIfox 环境变量 `baseUrl` 指向被测实例

### 7.2 准出

| 指标 | 标准 |
|---|---|
| P0 用例通过率 | **100%**（13 条主链路 + 各接口鉴权用例） |
| P1 用例通过率 | ≥ 95% |
| P2 用例 | 全部执行并记录，不阻塞发版 |
| 接口覆盖率 | 13/13 接口至少 1 条正常 + 2 条异常 |
| 分支覆盖 | 源码里每个 `throw new BusinessException` 至少对应 1 条用例 |
| 缺陷 | 无「阻断」「严重」级别未闭环 |

### 7.3 缺陷分级

| 级别 | 定义 | 例子 |
|---|---|---|
| 阻断 | 数据越权、鉴权绕过、服务崩溃 | B 能读到 A 的待办 |
| 严重 | 主流程不可用、数据错误 | 创建返回 500、更新后字段被清空 |
| 一般 | 提示语错误、边界返回不一致 | 越权时 403/404 混用（R5） |
| 建议 | 体验/规范问题 | 错误响应缺 traceId，排障只能翻日志 |

---

## 8. 风险与建议（读源码预判 + 实测确认）

| # | 问题 | 位置 | 影响 | 建议 | 关联用例 |
|---|---|---|---|---|---|
| R1 | ~~除 401 外全部 HTTP 200~~ | `GlobalExceptionHandler` | 网关/监控无法按状态码告警，前端要自己解 `code` | **已修复（v1.1）**：改为真实 4xx/5xx | COMMON-08 |
| R2 | 登录区分"用户不存在"与"密码错误" | `UserServiceImpl.login` | 可枚举用户名 | 统一为"用户名或密码错误" | AUTH-03 |
| R3 | `keyword` 未转义 LIKE 通配符 | `TodoMapper.xml` `Condition_Where` | `keyword=%` 返回全量，筛选失效（非注入，SQL 已参数化） | 转义 `\ % _` 并加 `ESCAPE '\\'` | TODO-36/37 |
| R4 | ~~无/错 Content-Type 的 POST 落到 500 兜底~~ | `GlobalExceptionHandler` | 应返回 415，现在报"系统繁忙"误导排查 | **已修复（v1.1）**：补 `HttpMediaTypeNotSupportedException` 处理，返回 415 | USER-10 |
| R5 | 越权语义不一致：详情 403、改/删 404 | `TodoServiceImpl` | 前端要写两套判断 | 统一 403+404 策略（建议全部 404，不泄露存在性） | TODO-71/90/103 |
| R6 | `GET /api/users/{id}` 先比 id 再查库 | `UserController.getById` | 不存在的 id 返回 403，`用户不存在`分支不可达 | 先查库判存在，再判权限 | USER-32 |
| R7 | 无请求体大小限制、无登录失败锁定 | 全局 | 大 body 占内存、可暴力破解 | 限制 `max-http-request-size`，加失败计数与限流 | COMMON-11 |
| R8 | 标题/内容原样返回，无转义 | `Todo` | 前端若用 `v-html` 会有存储型 XSS | 前端输出转义；或后端过滤 `<script>` | TODO-19 |
| R9 | JWT 密钥有默认值、无 issuer/aud、无刷新机制 | `application.yml` `JWTUtils` | 生产若忘记覆盖 `JWT_SECRET` 则密钥公开；24h 到期即掉线 | 强制环境变量注入；补 iss/aud 与 refresh token | AUTH-21 |
| R10 | 用户名大小写：MySQL 默认 `*_ci` 排序规则 | `schema.sql` | `Tom`/`tom` 视为同一用户，注册可能 409、登录不区分大小写（**已实测确认**） | 明确业务预期；如需区分改 `utf8mb4_bin` | AUTH-12/USER-02 |
| R13 | 未知路径不经过鉴权拦截 | `InterceptorConfig` + DispatcherServlet | 未登录也能探测接口是否存在（**实测**：`GET /api/not-exist` 返回 404 而非 401） | 把鉴权前移到过滤器/网关层，或在 `/api/**` 上兜底 | COMMON-02 |

> R11（环境类）：`application.yml` 里 `mapper-locations: classpath:Mapper/*.xml` 是**大写 M**，
> 实际目录是 `mapper`。Windows 本地不区分大小写能用，但打成 jar 在 Linux 容器里会加载不到 mapper，
> 启动时报 `Invalid bound statement (not found)`。**上容器前请改成小写。**

> R12（环境类）：数据库账号密码明文写在 `application.yml`，建议改为环境变量注入。

---

## 9. 接入 CI（可选）

APIfox CLI 可以在命令行跑「测试场景/测试套件」，拿到与界面一致的报告：

```bash
npm i -g apifox-cli

# 方式一：直接跑云端测试套件（推荐，改完场景即时生效）
apifox run --access-token $APIFOX_ACCESS_TOKEN \
           --test-suite <测试套件ID> \
           -e <环境ID> \
           -r html,cli

# 方式二：跑从 Apifox 导出的场景文件（离线）
apifox run ./p0-scenario.json -r cli,html
```

报告默认落在当前目录的 `apifox-reports/`。建议：每次合并到主分支触发 P0 场景，
每日定时跑 P1 全量；CI 里通过环境变量覆盖 `baseUrl`，指向独立的测试库实例。

---

## 10. 实测校验记录（2026-12-08）

这份方案不是纯纸面推导 —— 上表里可自动化的核心用例已经写成脚本，对着**本工程源码编译出的实例**跑过一遍。

| 项 | 内容 |
|---|---|
| 被测实例 | 源码副本，`mvn spring-boot:run --server.port=18080` 启动（避开本机已占用的 8080） |
| 环境 | JDK 21.0.12 + MySQL 8（库 `learn_backend`）+ Spring Boot 4.0.9 / Tomcat 11 |
| 方式 | 等价于 APIfox「测试场景」的串行脚本，逐条断言 HTTP 状态 + `body.code` + 提示语 |
| 结果 | **109 项检查：108 通过 / 1 未通过**（未通过那条是方案预期写错，已按实测修正） |

### 10.1 实测带来的 4 处方案修正

| 用例 | 方案原预期 | 实测结果 | 处理 |
|---|---|---|---|
| COMMON-02 未知路径 + 无 token | HTTP 401 未登录 | **HTTP 200 + code 404 接口不存在** | 已改为 404，并新增风险 R13 |
| USER-10 无 Content-Type | 待确认（应为 415） | **200 + code 500「系统繁忙，请稍后再试」** | 确认为缺陷（R4），v1.1 已修复为 415 |
| TODO-36 `keyword=%` | 待确认 | **`total` 与全量一致** | 确认为缺陷（R3） |
| AUTH-12 用户名大小写 | 待确认 | **大写用户名可正常登录** | 确认 R10：MySQL 排序规则大小写不敏感 |

### 10.2 已实测通过的关键行为（可直接当断言基线）

| 行为 | 实测值 |
|---|---|
| 成功响应 | HTTP 200 `{code:200,message:"成功",data:...}` |
| 业务错误 | HTTP 400/403/404/405/409/415 + 同值 `code`（v1.1 起，旧版为 HTTP 200） |
| 未登录 | HTTP 401 +「未登录，请先登录」 |
| 坏 token / 已失效 | HTTP 401 +「登录已失效，请重新登录」 |
| 登录失败 | HTTP 401 +「用户不存在」/「用户名或密码错误」 |
| 待办默认状态 | `status=false`；客户端传 `status:true` 也无效 |
| 请求体注入 `userId` | 被忽略，数据归属 token 用户 |
| 长度边界 | title 100 通过 / 101 拒绝；content 1000 / 1001；密码 6~64 |
| emoji 长度 | 50 个 emoji（UTF-16 计 100）通过；51 个（102）拒绝 |
| 时间格式 | 必须 `yyyy-MM-ddTHH:mm:ss`；用空格分隔 →「请求体格式错误」 |
| 分页修正 | `page=0&size=1000` → 回显 `page=1,size=100` |
| 越权差异 | 详情 403「无权限查看该待办事项」；更新/删除 404「待办事项不存在」 |
| 改密 / 退出 / 注销 | 旧 token 立刻 401；注销后无法再登录 |
| 未知路径 | HTTP 404「接口不存在: /api/xxx」—— **不带 token 也是 404**（R13） |
| 方法不支持 | HTTP 405 + code 405「请求方式错误」 |
| CORS | 预检 200，`Access-Control-Allow-Origin: *` |
| 列表性能 | 5 条数据默认查询 62ms（本地基线） |

### 10.3 数据清理

测试账号（`apf_a_*` / `apf_b_*` / `apf_c_*`）全部通过 `DELETE /api/users/me` 注销，
其待办被级联删除；临时构建目录已删除，未触碰本机 8080 上原有的实例。

### 10.4 复用这套脚本

脚本已放进仓库，只依赖 Windows PowerShell 5.1 + `HttpClient`，无需安装任何依赖：

```powershell
# 先启动服务，再跑（账号自建自删，可重复执行）
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\api-smoke.ps1 -Base http://127.0.0.1:8080
```

输出是逐条 `ID / PASS-FAIL / HTTP / code / 提示语`，末尾给汇总和 FAIL 明细。
它和 APIfox 方案是**同一份用例的两种执行形态**：平时用 APIfox 手工探索，回归/CI 用脚本一把梭。

### 10.5 v1.1 改造后复测（2026-12-09）

异常处理器改为真实状态码后，同一份 `scripts/api-smoke.ps1`（断言同步改成双断言）重跑：

| 项 | 内容 |
|---|---|
| 被测实例 | 源码副本 + `SERVER_PORT=18080` |
| 结果 | **TOTAL 109：PASS 109 / FAIL 0** |
| 覆盖要点 | 400/401/403/404/405/409/415 的 HTTP 与 `body.code` 全部一致；405 响应带 `Allow` 头；未知路径 404；CORS 预检正常 |

## 11. 落地检查清单

- [ ] `openapi.json` 已导入，13 个接口、3 个目录都在
- [ ] 环境「本地 dev」建好，10 个变量齐全
- [ ] 根目录 Auth = Bearer `{{token}}`；登录、注册设为「无鉴权」
- [ ] 登录后置脚本跑一次，`token` 有值且是三段式
- [ ] 每条异常用例都**同时断言 HTTP 状态与 `body.code`**（两者应同值）
- [ ] 「P0 主链路」场景 13 步全绿
- [ ] 失效类用例排在最后
- [ ] 跑完清理了测试数据

---

*本方案基于 `demo/` 源码逐行推导（Controller → Service → Mapper → 全局异常处理）编写；
用例 ID 可直接用于缺陷单与执行记录。*