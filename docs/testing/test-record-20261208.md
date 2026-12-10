# 测试执行记录（2026-12-08）

> 对应方案：[unit-test-plan.md](unit-test-plan.md)
> 被测服务：`demo/`（Spring Boot 4.0.9，端口 8080）
> 补跑：**2026-12-10** 修复 21 条“HTTP 200 + body.code”旧断言后重跑 `mvn test`，并复跑真实 API 冒烟。
> 结论：**默认 `mvn test` 139 条（执行 130、条件跳过 9），失败 0；另真实 DB 故障 8/8 已通过；API 冒烟 109/109，浏览器 17/17，重启验证 9/9；无明文凭据泄露。**

---

## 1. 环境

| 项 | 值 |
|---|---|
| OS | Windows 11 |
| JDK | 21.0.12.1（Oracle） |
| Maven | 3.10.0（wrapper） |
| MySQL | 26.7.0，`127.0.0.1:3306` |
| 开发库 | `learn_backend` |
| 故障测试库 | `learn_backend_test`（独立库，触发器强制失败） |
| 浏览器 | Microsoft Edge 158.0.4370.61（headless） |
| Spring Boot | 4.0.9 |
| 测试框架 | JUnit 5、Mockito、AssertJ、MockMvc、Logback |

> 数据库密码与 JWT 密钥只通过环境变量注入：`$env:DB_PASSWORD`、`$env:JWT_SECRET`；仓库配置中只有 `${...}` 占位符。

---

## 2. 自动化单测（默认 `mvn test`）

执行命令：

```powershell
cd D:\EcommercePlatform\demo
.\mvnw.cmd test
```

结果：

```text
[INFO] Tests run: 139, Failures: 0, Errors: 0, Skipped: 9
[INFO] BUILD SUCCESS
```

其中 130 条实际执行、9 条按条件跳过（8 条真实 DB 故障 + 1 条上下文）。

| 测试类 | 执行 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| `GlobalExceptionHandlerTest` | 9 | 0 | 0 | 0 |
| `TodoControllerTest` | 21 | 0 | 0 | 0 |
| `UserAuthControllerTest` | 26 | 0 | 0 | 0 |
| `TokenInterceptorTest` | 10 | 0 | 0 | 0 |
| `SecurityContractTest` | 6 | 0 | 0 | 0 |
| `TodoServiceImplTest` | 24 | 0 | 0 | 0 |
| `UserServiceImplTest` | 27 | 0 | 0 | 0 |
| `JWTUtilsTest` | 7 | 0 | 0 | 0 |
| `DemoApplicationTests` | 1 | 0 | 0 | 1 |
| `DbFailureIntegrationTest` | 8 | 0 | 0 | 8（默认不跑） |
| **合计** | **139** | **0** | **0** | **9** |

报告位置：`demo/target/surefire-reports/`。

完整控制台日志（含每个测试类结果、异常堆栈与最终汇总，已脱敏）：[mvn-test-20261210.log](evidence/mvn-test-20261210.log:469)。

> 日志保留堆栈是为了排查失败原因；安全负向用例中故意构造的 `password=secret` 已替换为 `password=***`，保存的日志本身不含可用凭据。

### 2.1 本轮修复：21 条断言改为真实 HTTP 状态码

`GlobalExceptionHandler` 已把业务 `code` 映射为真实 HTTP 状态；测试原先仍按“HTTP 200 + body.code”断言，因此出现 21 条红灯。本轮只改测试断言，**没有把接口状态码改回 200**。

| 测试类 | 用例 | 旧断言 | 新断言 |
|---|---|---|---|
| `TodoControllerTest` | `createMalformedJson`、`createBlankTitle`、`listInvalidStatusType`、`detailNonNumericId`、`updateNoFields` | `status().isOk()` | `status().isBadRequest()` + `code=400` |
| `TodoControllerTest` | `detailOtherUserForbidden` | `status().isOk()` | `status().isForbidden()` + `code=403` |
| `TodoControllerTest` | `detailNotFound`、`deleteNotFound` | `status().isOk()` | `status().isNotFound()` + `code=404` |
| `TodoControllerTest` | `methodNotAllowed` | `status().isOk()` | `status().isMethodNotAllowed()` + `code=405` |
| `TodoControllerTest` | `databaseFailureReturnsGeneric500` | `status().isOk()` | `status().isInternalServerError()` + `code=500` |
| `UserAuthControllerTest` | `registerDuplicate`、`updateProfileDuplicate` | `status().isOk()` | `status().isConflict()` + `code=409` |
| `UserAuthControllerTest` | `getUserByIdOther` | `status().isOk()` | `status().isForbidden()` + `code=403` |
| `UserAuthControllerTest` | `registerMalformedJson`、`loginEmptyBody`、`getUserByIdNonNumeric`、`updatePasswordWrongOld` | `status().isOk()` | `status().isBadRequest()` + `code=400` |
| `UserAuthControllerTest` | `assertBadRequest(...)` 公共方法（覆盖注册/登录/改名/改密非法参数 4 个测试方法） | `status().isOk()` | `status().isBadRequest()` + `code=400` |

合计 **21 条测试方法**（Todo 10 条 + 认证/用户 11 条）。业务失败语义仍由 `body.code`/`message` 断言，HTTP 状态与之一一对应；成功用例仍是 `200`。

---

## 3. 真实数据库故障 + 事务回滚（可选）

执行命令：

```powershell
$env:RUN_DB_TESTS='true'
$env:DB_PASSWORD='<本地密码>'
cd D:\EcommercePlatform\demo
.\mvnw.cmd -Dtest=DbFailureIntegrationTest test
```

结果：

```text
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| 用例 | 强制失败方式 | 断言结果 |
|---|---|---|
| 注册 INSERT 失败 | `users BEFORE INSERT` 触发器 SIGNAL | 抛 `DataAccessException`；`users` 0 行 |
| 新增待办 INSERT 失败 | `todos BEFORE INSERT` | 抛异常；`todos` 0 行 |
| 注销：删待办成功、删用户失败 | `users BEFORE DELETE` | 抛异常；`users` 1 行、`todos` **1 行（回滚成功）** |
| 改密 UPDATE 失败 | `users BEFORE UPDATE` | 抛异常；旧密码仍 `matches=true`，新密码 `false`，版本号不变 |
| 改名 UPDATE 失败 | `users BEFORE UPDATE` | 抛异常；用户名保持原值 |
| 退出更新版本号失败 | `users BEFORE UPDATE` | 抛异常；`token_version` 不变 |
| 更新待办失败 | `todos BEFORE UPDATE` | 抛异常；标题保持 `origin` |
| 删除待办失败 | `todos BEFORE DELETE` | 抛异常；待办仍存在 |

> 这是“数据库操作失败时接口返回失败、不能伪造成功、不能留下不符合业务规则的数据”的直接证据：触发器让 SQL 真实失败，断言表数据保持原状。

---

## 4. 真实 API 冒烟

执行命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\api-smoke.ps1 -Base http://127.0.0.1:8080
```

结果：

```text
TOTAL 109: PASS 109 / FAIL 0
```

> 2026-12-10 在真实 HTTP 状态码迁移后复跑：`USER-02` 为 409、`USER-31` 为 403、`TODO-71` 为 403、`TODO-72` 为 404、`TODO-104` 为 400、`COMMON-04` 为 405，HTTP 与 `body.code` 全部同值。完整日志：[api-smoke-20261210.log](evidence/api-smoke-20261210.log)。

覆盖：
- 注册/重复注册/非法用户名与密码；
- 登录成功/错误密码/用户不存在/坏 JSON；
- 无 token、非 Bearer、坏 token、退出后旧 token；
- 个人信息字段隐藏；
- 查他人用户 403、查他人待办 403、改/删他人待办 404；
- Todo 增删改查、分页/筛选/排序、时间格式、非法 id；
- 改密后旧 token 失效、注销后不能登录；
- CORS、未知路径、错误方法。

> 首次执行时 `COMMON-02`（未知路径无 token）旧脚本期望 401，实际 404；该行为已在 APIfox 方案 R13 记录为“拦截器只覆盖已映射路由”。本次按实际契约修正脚本为 404，复跑 109/109。**没有把失败改成“跳过”来凑绿**。

---

## 5. 浏览器操作记录

页面：[browser-smoke.html](browser/browser-smoke.html)（真实 `fetch` + DOM 断言，不是手工点按钮）。

执行：

```powershell
python -m http.server 8000 --directory docs\testing\browser
& 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe' `
  --headless=new --disable-gpu --no-first-run `
  --user-data-dir=D:\EcommercePlatform\.edge-profile `
  --virtual-time-budget=20000 --dump-dom `
  http://127.0.0.1:8000/browser-smoke.html
```

结果标题：`BROWSER-SMOKE PASS TOTAL 17: PASS 17 / FAIL 0`。

截图证据：[browser-smoke.png](evidence/browser-smoke.png)。

| # | 断言 | 结果 | 实际 |
|---:|---|---|---|
| 1 | 注册新用户成功 | PASS | HTTP 200 / code 200 |
| 2 | 重复注册返回 409 且提示“用户名已存在” | PASS | HTTP 409 / code 409 / 用户名已存在 |
| 3 | 错误密码返回 HTTP 401 + code 401 | PASS | HTTP 401 / code 401 / 用户名或密码错误 |
| 4 | 登录成功返回三段式 JWT | PASS | HTTP 200 / token=eyJhbGciOiJIUzI1Ni…（截断） |
| 5 | 创建待办成功且标题去空格、status=false | PASS | code 200 / id 16 / title 浏览器待办 |
| 6 | 非法标题返回 code 400“标题不能为空” | PASS | HTTP 400 / code 400 / 标题不能为空 |
| 7 | 列表能查到刚创建的数据且不返回 userId | PASS | total 1 / list 1 |
| 8 | 详情返回同一条待办 | PASS | code 200 / id 16 |
| 9 | 更新状态为已完成 | PASS | code 200 / status true |
| 10 | 无 token 访问受保护接口返回 HTTP 401 | PASS | HTTP 401 / code 401 / 未登录，请先登录 |
| 11 | 退出成功 | PASS | code 200 |
| 12 | 退出后旧 token 再访问返回 HTTP 401 | PASS | HTTP 401 / code 401 / 登录已失效，请重新登录 |
| 13 | 退出后重新登录成功 | PASS | HTTP 200 |
| 14 | 重新登录后数据仍在（数据保留） | PASS | code 200 / id 16 |
| 15 | 删除待办成功 | PASS | code 200 |
| 16 | 删除后再查返回 404 | PASS | HTTP 404 / code 404 / 待办事项不存在 |
| 17 | 注销测试账号成功（清理数据） | PASS | code 200 |

> 说明：浏览器用例自身完成“注册→登录→创建→退出→重登→删除→注销”的闭环，并在最后清理测试账号；不会在开发库留脏数据。

---

## 6. Apifox 接口调试记录

### 6.1 本机实际情况（不伪造）

本机**未安装 Apifox 桌面端**，因此没有生成 Apifox 截图。为避免把“未执行”写成“已执行”，本节记录：
1. 已准备好可导入的 OpenAPI 契约：[openapi.json](../apifox/openapi.json)；
2. 已用真实 HTTP 客户端执行同一组接口断言（§4/§5），响应与断言一致；
3. 下面给出在 Apifox 中 5 分钟复跑的步骤与预期，**Apifox 端可据此补一次记录**。

### 6.2 Apifox 复跑步骤

| 步骤 | 操作 | 预期 |
|---|---|---|
| 1 | 导入 `docs/apifox/openapi.json` | 生成 `01 认证 / 02 用户 / 03 待办` 三个目录 |
| 2 | 环境 `baseUrl=http://127.0.0.1:8080` | 环境自检 3 条全绿 |
| 3 | 目录 Auth 配 Bearer `{{token}}` | 受保护接口自动带 token |
| 4 | 登录接口后置脚本：`pm.environment.set("token", response.data)` | 后续接口拿到 token |
| 5 | 跑 P0：注册→登录→建→查→改→删 | 每步 HTTP 200 + `body.code=200` |
| 6 | 跑异常：重复注册/错密码/无 token/他人待办/不存在 id | 409 / 401 / 401 / 403 / 404 |
| 7 | 每条用例写断言（HTTP + code + message） | 不能只看响应颜色 |

### 6.3 本次等价 HTTP 调试的关键结果

| 请求 | 预期（HTTP / code） | 实际（HTTP / code） |
|---|---|---|
| `POST /api/users` 新用户 | 200 / 200 | 200 / 200 |
| `POST /api/users` 同名 | 409 / 409 / 用户名已存在 | 409 / 409 / 用户名已存在 |
| `POST /api/auth/login` 正确 | 200 / 200 | 200 / 200 / 三段式 JWT |
| `POST /api/auth/login` 错误 | 401 / 401 | 401 / 401 / 用户名或密码错误 |
| `GET /api/users/me` 无 token | 401 / 401 | 401 / 401 / 未登录，请先登录 |
| `GET /api/todos` 带 token | 200 / 200 | 200 / 200 / 数据与创建一致 |
| `GET /api/todos/{别人的id}` | 403 / 403 | 403 / 403 / 无权限查看该待办事项 |
| `DELETE /api/todos/{不存在}` | 404 / 404 | 404 / 404 / 待办事项不存在 |

> 建议提交实验报告时补一张 Apifox 用例通过截图；不要用本文档冒充 Apifox 截图。

---

## 7. 应用重启验证记录

### 7.1 操作

1. 用 `java -jar demo/target/demo-0.0.1-SNAPSHOT.jar` 首次启动（`DB_PASSWORD`、`JWT_SECRET` 通过环境变量注入）；
2. 未登录 `GET /api/users/me` → 401，确认就绪；
3. 注册 `restart_1208185615` / `123456`，登录拿 token，创建待办 `restart-persist`（id=18）；
4. 停止 Java 进程，确认 8080 释放；
5. 用**同一 `JWT_SECRET`** 再次启动；
6. 用**重启前的旧 token**验证；再验证重复注册/错误密码/重新登录；最后注销清理。

### 7.2 结果

| 检查 | 结果 | 证据 |
|---|---|---|
| 第一次启动就绪 | PASS | 未登录 `/api/users/me` HTTP 401 |
| 注册 | PASS | `code=200`，用户名 `restart_1208185615` |
| 登录/创建待办 | PASS | token 三段式；todo id=18，title=`restart-persist` |
| 重启后旧 token 查个人信息 | PASS | `GET /api/users/me` code 200，name 一致 |
| 重启后查同一待办 | PASS | code 200；id=18、title=`restart-persist` 未变 |
| 重启后重复注册 | PASS | HTTP 409 + body `code=409`「用户名已存在」 |
| 重启后错误密码 | PASS | HTTP 401 + body `code=401`「用户名或密码错误」 |
| 重启后正确密码重新登录 | PASS | HTTP 200 + 新 token |
| 清理账号 | PASS | `DELETE /api/users/me` code 200 |

结论：
- **数据保留**：MySQL 中用户/待办跨进程保留；
- **旧 token 可用**：JWT 密钥未轮换，`token_version` 持久化在库；
- **约束仍生效**：唯一键（重复注册 409）、密码校验（401）重启后不失效；
- 如果轮换 `JWT_SECRET`，旧 token 失效是预期行为，需要重新登录。

---

## 8. Docker（选做，本次不适用）

- 本机 `docker` 命令不存在；
- 工程内没有 `Dockerfile` / `docker-compose.yml`；
- 因此本次 **不执行，记录为 N/A**，不伪造容器结果。

若要补做：见方案 §5.7，重点是容器启停后验证 §7.2 的同一组检查，并用 volume 保留 MySQL 数据。

---

## 9. 安全与日志检查

| 检查 | 方法 | 结果 |
|---|---|---|
| 数据库不存明文密码 | `UserServiceImplTest#registerStoresBcryptHash` 捕获 `insertUser` 参数 | `$2` 开头，`matches` 通过，≠明文 |
| 改密重新哈希 | `#updatePasswordSuccess` | 新密文可匹配新密码，不匹配旧密码 |
| 接口不返回密码/版本号 | `UserAuthControllerTest#meHidesSensitiveFields`、`SecurityContractTest#userJsonHidesSecrets` | `password`/`tokenVersion` 均不存在 |
| 待办不返回内部字段 | `SecurityContractTest#todoJsonHidesInternalFields` | `userId`/`clearDue` 均不存在 |
| 日志不含密码/token | `SecurityContractTest#loginLogDoesNotLeakCredentials` | 登录日志仅“用户登录成功” |
| 实体日志不打印密码 | `SecurityContractTest#userToStringExcludesPassword` | `@ToString.Exclude` 生效 |
| 500 不泄露内部细节 | `GlobalExceptionHandlerTest#unexpectedExceptionDoesNotLeakDetails` | 仅“系统繁忙，请稍后再试” |
| 异常日志可排查 | `#unexpectedExceptionIsLoggedWithStacktrace` | ERROR + `ThrowableProxy` 保留根因 |
| 配置无真实密钥 | `SecurityContractTest#configUsesPlaceholders` | `${DB_PASSWORD}` / `${DB_USERNAME}` / `${JWT_SECRET}` |
| SQL 参数日志 | 配置检查 | 不使用 `StdOutImpl`，mapper 级别 `info` |

---

## 10. 证据归档

| 证据 | 位置 |
|---|---|
| 测试方案/流程 | [unit-test-plan.md](unit-test-plan.md) |
| 本执行记录 | [test-record-20261208.md](test-record-20261208.md) |
| 单测源码 | [demo/src/test/java](../../demo/src/test/java) |
| Surefire 报告 | `demo/target/surefire-reports/` |
| API 冒烟脚本 | [scripts/api-smoke.ps1](../../scripts/api-smoke.ps1) |
| 浏览器用例 | [browser-smoke.html](browser/browser-smoke.html) |
| 浏览器运行截图 | [browser-smoke.png](evidence/browser-smoke.png) |
| API 冒烟完整日志（109 条） | [api-smoke-20261208.log](evidence/api-smoke-20261208.log) |
| DB 故障测试日志（8 条） | [db-failure-20261208.log](evidence/db-failure-20261208.log) |
| Apifox 契约/方案 | [openapi.json](../apifox/openapi.json)、[APIfox接口测试方案.md](../apifox/APIfox接口测试方案.md) |
| 测试库初始化 | [schema.sql](../../demo/src/main/resources/schema.sql) |

> 证据中不保存完整 JWT、数据库密码；重启验证用的临时 token 文件已在验证后删除。

---

## 11. 遗留风险 / 后续建议

| 编号 | 风险 | 建议 |
|---|---|---|
| R1 | 登录失败提示区分“用户不存在/密码错误”，可枚举用户名 | 统一为“用户名或密码错误”；同步改测试与冒烟 |
| R2 | 未知 `/api/**` 路径无 token 返回 404（R13） | 若要求统一鉴权，把 token 校验前移到 Filter/网关 |
| R3 | Service 仍返回含 password 字段的 `User` 实体，仅靠 JSON 注解隐藏 | 后续改 DTO/VO，避免非 JSON 出口泄露 |
| R4 | 无外键，依赖 `@Transactional` 清理待办 | 保持事务；如需强约束可加 FK/软删除 |
| R5 | 默认 JWT 密钥是开发占位符 | 生产必须设置强随机 `JWT_SECRET`，并考虑轮换方案 |
| R6 | 冒烟/浏览器用例使用共享开发库 | CI 建议用独立库/容器，避免并发干扰 |