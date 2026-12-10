# Todo 单元测试与自动化验证方案（流程版）

> 目标：按本文顺序执行，就能得到**可重复、可断言、可归档**的测试结果；不产出 Word 文档。
> 被测工程：`demo/`（Spring Boot 4.0.9 + MyBatis + MySQL + JWT + BCrypt），JDK 21。
> 测试代码：`demo/src/test/java/com/example/demo/`。

---

## 0. 一页流程

```text
① 准备环境（JDK21 / Maven / MySQL / 环境变量）
        │
        ▼
② L1 单元测试（Mockito）         mvn test
   Service 业务规则 + 异常 + 写库失败
        │
        ▼
③ L2 MVC 切片测试（MockMvc）     mvn test
   接口契约：HTTP/业务码/提示/敏感字段
        │
        ▼
④ L3 真实 API 冒烟（MySQL）      scripts/api-smoke.ps1
   真实注册→登录→CRUD→退出→失效
        │
        ▼
⑤ L4 手工三件套
   a. 浏览器操作（browser-smoke.html，17 条断言）
   b. Apifox 接口调试（导入 openapi.json，按 §5.6 跑）
   c. 应用重启验证（数据/旧 token/重复注册/错误密码）
        │
        ▼
⑥ 归档证据（surefire 报告 + 本记录 + 截图/日志）
        │
        ▼
⑦ 验收：全绿、无明文凭据、失败不伪造成功
```

**默认不依赖数据库**：②③ 只加载 Spring MVC 切片或纯 Mockito，`mvn test` 不需要 MySQL。
④⑤ 才需要真实 MySQL，用独立测试库/测试账号，避免污染开发库。

---

## 1. 代码走查结论（测试要盯住的地方）

| 关注点 | 代码现状 | 测试策略 |
|---|---|---|
| 密码存储 | `BCryptPasswordEncoder`，`User.password` 有 `@JsonIgnore`、`@ToString.Exclude` | 断言库里是 `$2` 开头密文、`matches` 通过、JSON/日志无密码 |
| 鉴权 | `TokenInterceptor` 校验 JWT + `users.token_version`；退出/改密/注销版本号 +1 | 覆盖无 token、坏 token、过期、版本不一致、用户已删 |
| 越权 | 查详情 403；更新/删除 SQL 带 `user_id`，影响行数 0 → 404 | A 用户访问/修改 B 用户数据；请求体伪造 `userId` 无效 |
| 参数 | 空值/长度/时间格式/分页/排序白名单在 Service/Controller 手工校验 | 每个边界值一条断言，校验失败时不调用 Mapper |
| 写库失败 | 已补：`insert` 影响行数必须为 1；回查为 null 必须失败 | Mockito 抛 `DataAccessException`、返回 0、回查 null 三类 |
| 事务 | `updatePassword`、`updateProfile`、`deleteAccount` 标 `@Transactional` | 单测验注解；真实 DB 用触发器强制失败，验回滚 |
| 错误细节 | 500 只返回“系统繁忙”，ERROR 日志保留堆栈 | 响应不含 SQL/密钥；日志含异常对象 |
| 配置 | DB 密码/JWT 密钥走环境变量；mapper 目录小写；开启 schema 初始化 | `SecurityContractTest` 直接读 `application.yml` 断言 |
| 未知路径 | 不经过拦截器，统一 404（APIfox 方案 R13） | API 冒烟断言 404，不把它当“受保护接口” |

### 1.1 本次走查发现并修复的问题

| 问题 | 位置 | 修复 | 对应测试 |
|---|---|---|---|
| 数据库密码明文写死 | [application.yml](../../demo/src/main/resources/application.yml) | 改为 `${DB_PASSWORD:}`、`${DB_USERNAME:root}` | `SecurityContractTest#configUsesPlaceholders` |
| mapper 路径大小写与目录不一致（jar 内会加载不到） | 同上 | `classpath:mapper/*.xml` | `SecurityContractTest#configUsesCorrectMapperPathAndSchemaInit` |
| 注释说会自动建表，但没配 `spring.sql.init.mode`（空库启动无表） | 同上 | 增加 `mode: always` | 同上 |
| `Set.of(...).contains(null)` 抛 NPE（sort 未传时） | [TodoServiceImpl.java](../../demo/src/main/java/com/example/demo/service/impl/TodoServiceImpl.java) | 先判 `sort != null` 再查白名单 | `TodoServiceImplTest#listDefaultsAndShortCircuit` |
| `insertTodo` 返回 0 / 回查 null 仍返回成功 | 同上 | 抛 500，不返回 null 成功 | `TodoServiceImplTest#addFailsWhenInsertReturnsZero`、`#addFailsWhenReloadReturnsNull` |
| `insertUser` / `updateName` / `deleteUser` / `bumpTokenVersion` 返回值被忽略 | [UserServiceImpl.java](../../demo/src/main/java/com/example/demo/service/impl/UserServiceImpl.java) | 影响行数不符即失败 | `UserServiceImplTest#registerFailsWhenInsertReturnsZero` 等 |
| MyBatis `StdOutImpl` 打印全部 SQL 参数 | `application.yml` | 改 SLF4J，mapper 级别 `info` | `SecurityContractTest#configUsesCorrectMapperPathAndSchemaInit` |
| 未知路径 404 被旧脚本当 401 | `scripts/api-smoke.ps1` | 按实际契约改 404，并保留 R13 风险说明 | API 冒烟 COMMON-02 |

> 未改动但建议后续加固：登录失败对“用户不存在/密码错误”提示不同，存在用户名枚举风险；当前按既有契约测试，若要统一提示，需同步改 `UserServiceImplTest#loginUnknownUser` 和冒烟用例。

---

## 2. 测试分层与文件

| 层 | 技术 | 文件 | 用例数 | 是否依赖 MySQL |
|---|---|---|---:|---|
| L1 业务单元 | JUnit 5 + Mockito | [TodoServiceImplTest.java](../../demo/src/test/java/com/example/demo/service/TodoServiceImplTest.java) | 24 | 否 |
| L1 业务单元 | JUnit 5 + Mockito + 真 BCrypt | [UserServiceImplTest.java](../../demo/src/test/java/com/example/demo/service/UserServiceImplTest.java) | 27 | 否 |
| L1 鉴权 | Mockito | [TokenInterceptorTest.java](../../demo/src/test/java/com/example/demo/interceptor/TokenInterceptorTest.java) | 10 | 否 |
| L1 JWT | 真实签发/解析 | [JWTUtilsTest.java](../../demo/src/test/java/com/example/demo/utils/JWTUtilsTest.java) | 7 | 否 |
| L1 异常 | 直接调用 Handler + Logback | [GlobalExceptionHandlerTest.java](../../demo/src/test/java/com/example/demo/common/GlobalExceptionHandlerTest.java) | 9 | 否 |
| L2 MVC 切片 | `@WebMvcTest` + MockMvc | [TodoControllerTest.java](../../demo/src/test/java/com/example/demo/controller/TodoControllerTest.java) | 21 | 否 |
| L2 MVC 切片 | `@WebMvcTest` + MockMvc | [UserAuthControllerTest.java](../../demo/src/test/java/com/example/demo/controller/UserAuthControllerTest.java) | 26 | 否 |
| 安全契约 | Jackson/ObjectMapper + Logback + 读配置 | [SecurityContractTest.java](../../demo/src/test/java/com/example/demo/security/SecurityContractTest.java) | 6 | 否 |
| L3 真实 DB 故障 | `@SpringBootTest` + MySQL 触发器 | [DbFailureIntegrationTest.java](../../demo/src/test/java/com/example/demo/integration/DbFailureIntegrationTest.java) | 8 | **是（可选）** |
| 上下文 | `@SpringBootTest` | `DemoApplicationTests` | 1（默认跳过） | 是 |

**默认 `mvn test`：130 条通过、9 条跳过（8 条 DB 故障 + 1 条上下文），0 失败。**
**加跑 DB 故障：8 条通过。**

---

## 3. 需求覆盖矩阵

### 3.1 Todo 增删改查 + 非法参数 + 目标不存在

| 场景 | 测试 |
|---|---|
| 新增成功、`status` 服务端强制 false、`userId` 取 token、标题/内容去空格 | `TodoControllerTest#createSuccess`、`#createIgnoresClientControlledFields`；`TodoServiceImplTest#addSuccess` |
| 新增：空/全空格/超长标题、空/超长内容 | `TodoServiceImplTest#addInvalidTitleOrContent` |
| 新增：请求体坏 JSON、`dueAt` 格式错 | `TodoControllerTest#createMalformedJson`；`TodoServiceImplTest#listRejectsBadDateFormat`（同一解析器） |
| 列表：默认分页、筛选、排序、分页夹取、空结果短路 | `TodoControllerTest#listDefaults`、`#listAllFilters`；`TodoServiceImplTest#listDefaultsAndShortCircuit`、`#listClampsPagination`、`#listPassesFilters`、`#listFallsBackOnInvalidSort` |
| 列表：非法 `status` 类型、非法时间格式、起止时间倒置 | `TodoControllerTest#listInvalidStatusType`；`TodoServiceImplTest#listRejectsBadDateFormat`、`#listRejectsReversedRanges` |
| 详情：成功/不存在 404/id 非数字 400 | `TodoControllerTest#detailSuccess`、`#detailNotFound`、`#detailNonNumericId`；`TodoServiceImplTest#detailOwn`、`#detailNotFound`、`#detailNullId` |
| 更新：部分字段、`clearDue`、无字段、冲突、空/超长、不存在 | `TodoControllerTest#updateClearDue`、`#updateNoFields`；`TodoServiceImplTest#updateSuccess`、`#updateNoFields`、`#updateClearDueConflict`、`#updateInvalidFields`、`#updateNotFoundOrForbidden` |
| 删除：成功、重复删、不存在、id 非法 | `TodoControllerTest#deleteSuccess`、`#deleteNotFound`；`TodoServiceImplTest#deleteSuccess`、`#deleteNotFound`、`#deleteNullId` |
| 结果不返回内部字段 `userId`/`clearDue` | `TodoControllerTest#createSuccess`、`#updateClearDue`；`SecurityContractTest#todoJsonHidesInternalFields` |

### 3.2 注册、登录、退出、个人信息、修改密码

| 场景 | 测试 |
|---|---|
| 注册成功、密码 BCrypt 落库 | `UserAuthControllerTest#registerSuccess`；`UserServiceImplTest#registerStoresBcryptHash` |
| 注册参数：空/超长用户名、空/过短/过长密码 | `UserAuthControllerTest#registerInvalidParams` |
| 重复注册（先查重、并发唯一键） | `UserAuthControllerTest#registerDuplicate`；`UserServiceImplTest#registerDuplicateByPreCheck`、`#registerDuplicateByUniqueConstraint` |
| 登录成功、错误密码、用户不存在、空参数、坏 JSON | `UserAuthControllerTest#loginSuccess`、`#loginWrongPassword`、`#loginUnknownUser`、`#loginInvalidParams`、`#loginMalformedJson`；`UserServiceImplTest#loginSuccess`、`#loginWrongPassword`、`#loginUnknownUser` |
| 退出成功、未登录退出 401 | `UserAuthControllerTest#logoutSuccess`、`#logoutWithoutToken`；`UserServiceImplTest#logoutSuccess`、`#logoutUserMissing` |
| 个人信息：字段正确、不返回 password/tokenVersion | `UserAuthControllerTest#meHidesSensitiveFields`；`SecurityContractTest#userJsonHidesSecrets` |
| 修改用户名：成功、重名、空/超长、并发唯一键 | `UserAuthControllerTest#updateProfileSuccess`、`#updateProfileDuplicate`、`#updateProfileInvalidName`；`UserServiceImplTest#updateProfileSuccess`、`#updateProfileDuplicate`、`#updateProfileSameNameAllowed`、`#updateProfileDuplicateKeyRace` |
| 修改密码：成功重哈希 + 版本号 +1、旧密码错、长度非法 | `UserAuthControllerTest#updatePasswordSuccess`、`#updatePasswordWrongOld`、`#updatePasswordInvalidParams`；`UserServiceImplTest#updatePasswordSuccess`、`#updatePasswordWrongOld`、`#updatePasswordInvalidLength` |
| 注销账号（删待办 + 删用户） | `UserAuthControllerTest#deleteAccountSuccess`；`UserServiceImplTest#deleteAccountSuccess` |

### 3.3 未登录访问 / 登录失效 / 退出后访问

| 场景 | 测试 |
|---|---|
| 无 Authorization、非 Bearer、坏 token | `TokenInterceptorTest#missingHeader`、`#wrongScheme`、`#invalidToken`；`TodoControllerTest#createWithoutToken`、`#createWithInvalidToken`；`UserAuthControllerTest#meWithoutToken` |
| token 过期、篡改、换密钥 | `JWTUtilsTest#expiredToken`、`#tamperedToken`、`#tokenSignedWithAnotherSecret`、`#garbageToken` |
| 用户已删 / 版本号不一致（退出、改密、注销后） | `TokenInterceptorTest#userDeleted`、`#tokenVersionMismatch`、`#nullTokenVersion` |
| 退出后旧 token 立即失效 | `UserAuthControllerTest#oldTokenInvalidAfterLogout`；`UserServiceImplTest#logoutSuccess` |
| 改密后旧 token 失效 | `UserServiceImplTest#updatePasswordSuccess`（版本号 +1）；`DbFailureIntegrationTest#updatePasswordRollsBackOnFailure`（DB 侧） |
| ThreadLocal 不串用户 | `TodoControllerTest#userContextDoesNotLeakBetweenRequests`、`TokenInterceptorTest#afterCompletionClearsContext` |

### 3.4 用户访问/修改其他用户数据

| 场景 | 测试 |
|---|---|
| 查他人待办详情 403 | `TodoControllerTest#detailOtherUserForbidden`；`TodoServiceImplTest#detailOtherUser` |
| 改/删他人待办：SQL 带 `user_id`，影响行数 0 → 404 | `TodoServiceImplTest#updateNotFoundOrForbidden`、`#deleteNotFound`；`TodoControllerTest#deleteNotFound` |
| 列表只查当前用户 | `TodoServiceImplTest#listPassesFilters`（校验 Mapper 收到当前 `userId`）；`TodoControllerTest#listAllFilters` |
| 查他人用户信息 403 | `UserAuthControllerTest#getUserByIdOther` |
| 请求体伪造 `userId`/`status` 无效 | `TodoControllerTest#createIgnoresClientControlledFields`；`TodoServiceImplTest#addSuccess` |

### 3.5 数据库操作失败：返回失败、不伪造成功、不留坏数据

| 失败形态 | 测试 | 断言 |
|---|---|---|
| Mapper 抛 `DataAccessException` | `TodoServiceImplTest#addPropagatesDatabaseException`、`UserServiceImplTest#registerPropagatesDatabaseException`、`#updatePasswordDatabaseException`、`#deleteAccountTodoFailure` | 异常原样上抛，不被 catch 成成功 |
| `insert` 影响行数 0 | `TodoServiceImplTest#addFailsWhenInsertReturnsZero`、`UserServiceImplTest#registerFailsWhenInsertReturnsZero` | 业务码 500，不返回 data |
| 写后回查 null | `TodoServiceImplTest#addFailsWhenReloadReturnsNull` | 业务码 500，不返回 null 成功 |
| 更新/删除影响行数 0 | `TodoServiceImplTest#updateNotFoundOrForbidden`、`#deleteNotFound` | 404，不假装成功 |
| 改密时改密成功但版本号更新失败 | `UserServiceImplTest#updatePasswordBumpFailure` | 抛 500，`@Transactional` 保证回滚 |
| 注销时删待办成功、删用户失败 | `DbFailureIntegrationTest#deleteAccountRollsBackTodoDeletion` | 真实 MySQL 触发器强制失败，`todos` 行数仍为 1 |
| 注册/新增/改密/改名/退出/更新/删除任意一步 DB 失败 | `DbFailureIntegrationTest` 8 条 | 异常 + 表数据保持原状 |
| 接口层 DB 异常不泄露细节 | `TodoControllerTest#databaseFailureReturnsGeneric500`、`GlobalExceptionHandlerTest#unexpectedExceptionDoesNotLeakDetails` | `code=500`、message=“系统繁忙，请稍后再试” |

### 3.6 密码/日志/配置安全

| 要求 | 测试 |
|---|---|
| 数据库不存明文 | `UserServiceImplTest#registerStoresBcryptHash`、`#updatePasswordSuccess` |
| 接口不返回 password/tokenVersion/userId/clearDue | `UserAuthControllerTest#meHidesSensitiveFields`、`SecurityContractTest#userJsonHidesSecrets`、`#todoJsonHidesInternalFields` |
| 日志不含密码/token | `SecurityContractTest#loginLogDoesNotLeakCredentials`、`#userToStringExcludesPassword` |
| 500 不返回内部错误细节，但日志保留堆栈 | `GlobalExceptionHandlerTest#unexpectedExceptionDoesNotLeakDetails`、`#unexpectedExceptionIsLoggedWithStacktrace` |
| 配置示例不含真实密钥 | `SecurityContractTest#configUsesPlaceholders`、`#configUsesCorrectMapperPathAndSchemaInit` |

---

## 4. 断言怎么写（这是“不是只打印响应”的关键）

每条用例至少断言以下 1～3 类，禁止只 `console.log`/`System.out.println`：

1. **HTTP 层**：成功 `status().isOk()`；400/401/403/404/405/409/415/500 分别用 `isBadRequest()`/`isUnauthorized()`/`isForbidden()`/`isNotFound()`/`isMethodNotAllowed()`/`isConflict()`/`isUnsupportedMediaType()`/`isInternalServerError()`，不能一律 `isOk()`；
2. **业务层**：`jsonPath("$.code").value(400)`、`jsonPath("$.message").value("标题不能为空")`；
3. **数据层**：`verify(mapper).insertTodo(captor.capture())` 后断言 `userId/status/title`；DB 测试用 `COUNT(*)`；
4. **反向断言**：`jsonPath("$.data.password").doesNotExist()`、`doesNotContain("password")`；
5. **异常**：`assertThatThrownBy(...).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("code", 404)`；
6. **日志**：Logback `ListAppender` 取 `ILoggingEvent`，断言无密码/token、异常日志有 `ThrowableProxy`；
7. **事务**：`AnnotatedElementUtils.hasAnnotation(..., Transactional.class)` + 真实 DB 回滚。

示例（节选自 `TodoServiceImplTest`）：

```java
when(todoMapper.insertTodo(any(Todo.class))).thenReturn(0);

assertThatThrownBy(() -> todoService.addTodo(USER_ID, "t", "c", null))
        .isInstanceOf(BusinessException.class)
        .hasFieldOrPropertyWithValue("code", 500);

verify(todoMapper, never()).findById(anyInt());
```

---

## 5. 执行流程（可直接复制）

### 5.1 默认单测（不需要 MySQL）

```powershell
cd D:\EcommercePlatform\demo
.\mvnw.cmd test
```

期望：`Tests run: 139, Failures: 0, Errors: 0, Skipped: 9`（130 条执行 + 9 条按条件跳过）。
查看报告：`demo/target/surefire-reports/`。

> 若 Maven 报 `~/.m2` 无写权限，可把本地仓库指到可写目录：
> `.\mvnw.cmd -Dmaven.repo.local=D:\maven-repo test`。

### 5.2 可选：真实数据库故障 + 事务回滚

先建独立测试库（不要用开发库）：

```powershell
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS learn_backend_test DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
$env:RUN_DB_TESTS='true'
$env:DB_PASSWORD='<你的本地密码>'   # 不要写进代码/文档
cd D:\EcommercePlatform\demo
.\mvnw.cmd -Dtest=DbFailureIntegrationTest test
```

原理：测试用 MySQL `BEFORE INSERT/UPDATE/DELETE` 触发器 `SIGNAL SQLSTATE '45000'` 强制失败，再断言表数据未被改坏；`deleteAccount` 用例专门验证“待办已删、删用户失败 → 事务回滚，待办仍在”。

### 5.3 真实 API 冒烟（109 条）

```powershell
cd D:\EcommercePlatform\demo
$env:DB_PASSWORD='<你的本地密码>'
.\mvnw.cmd -DskipTests package
java -jar target\demo-0.0.1-SNAPSHOT.jar
```

另开一个窗口：

```powershell
cd D:\EcommercePlatform
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\api-smoke.ps1 -Base http://127.0.0.1:8080
```

期望：`TOTAL 109: PASS 109 / FAIL 0`。脚本会自动清理测试账号。

### 5.4 浏览器操作（17 条断言）

```powershell
cd D:\EcommercePlatform
python -m http.server 8000 --directory docs\testing\browser

# 另开窗口（Edge 路径按本机调整）
& 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe' `
  --headless=new --disable-gpu --no-first-run `
  --user-data-dir=D:\EcommercePlatform\.edge-profile `
  --virtual-time-budget=20000 --dump-dom `
  http://127.0.0.1:8000/browser-smoke.html
```

期望标题：`BROWSER-SMOKE PASS TOTAL 17: PASS 17 / FAIL 0`。
页面不是“点一下看看”，而是用真实 `fetch` 逐条断言：注册/重复注册/错误密码/登录/创建/非法标题/列表/详情/更新/无 token/退出/旧 token 失效/重登/数据保留/删除/404/清理。

### 5.5 应用重启验证（手工流程）

```powershell
# 1) 启动（同一 JWT_SECRET）
$env:DB_PASSWORD='<本地密码>'
$env:JWT_SECRET='local-dev-secret-please-change-0123456789'
java -jar demo\target\demo-0.0.1-SNAPSHOT.jar

# 2) 另开窗口：注册/登录/创建待办，记下 token 与 todoId
#    POST /api/users -> POST /api/auth/login -> POST /api/todos

# 3) 停掉应用（Ctrl+C），确认 8080 端口释放

# 4) 用同一 JWT_SECRET 重新启动

# 5) 用“旧 token”直接请求：
#    GET /api/users/me        -> 200
#    GET /api/todos/{todoId}  -> 200，id/title 与重启前一致
#    POST /api/users（同名）  -> HTTP 409 / body code 409
#    POST /api/auth/login（错密码）-> HTTP 401 / code 401
#    POST /api/auth/login（对密码）-> 200
#    DELETE /api/users/me     -> 清理

```
判读：
- 旧 token 仍可用，说明 **JWT 密钥未变 + token_version 已持久化**；
- 待办还在，说明 **MySQL 数据跨进程保留**；
- 若你轮换了 `JWT_SECRET`，旧 token 失效是**预期**，不是 bug，需要重新登录。
- 需要查库时：`SELECT id,user_id,title,status FROM todos WHERE id=?;`

### 5.6 Apifox 接口调试

1. 打开 Apifox → 项目 → 导入数据 → OpenAPI/Swagger → 选 [openapi.json](../apifox/openapi.json)；
2. 环境管理 → 新建「本地 dev」→ `baseUrl = http://127.0.0.1:8080`；
3. 目录 Auth → Bearer Token → `{{token}}`；登录接口后置脚本把 `data` 写入环境变量 `token`；
4. 按 APIfox 方案 §6.4 跑 P0 主链路；再跑 5 条错误分支：重复注册 409、错密码 401、无 token 401、访问他人待办 403、删除不存在 404；
5. 每条用例在“断言”里写：HTTP 状态、`body.code`、`body.message`；不要只看响应。

> 本机未安装 Apifox 桌面端，本次记录用同契约的真实 HTTP 调试替代（见 [test-record](test-record-20261208.md) §6）；Apifox 步骤可按上面复跑，不伪造截图。

### 5.7 Docker（选做，本机不适用）

本工程当前没有 `Dockerfile` / `docker-compose.yml`，且本机 `docker` 命令不可用，故本次 **N/A**。若要做，最小闭环：
- `mvn -DskipTests package` → 基于 `eclipse-temurin:21-jre` 写 Dockerfile；
- `docker build -t todo-demo .` → `docker run --rm -p 8080:8080 -e DB_PASSWORD=... todo-demo`；
- 启停各一次，重复 §5.5 的“旧 token/数据保留/重复注册/错密码”检查；
- 用 MySQL 容器时加 named volume，验证 `docker restart` 后数据仍在。

---

## 6. 手工验证记录表（复制到你的实验报告）

| 项目 | 操作 | 预期 | 实际 | 结论 |
|---|---|---|---|---|
| 浏览器 | 打开 browser-smoke.html | 17/17 PASS |  |  |
| 浏览器-错误提示 | 重复注册/错密码/空标题 | 409/401/400 文案准确 |  |  |
| Apifox-P0 | 注册→登录→建→查→改→删 | 全 200 |  |  |
| Apifox-异常 | 无 token/他人数据/不存在 | 401/403/404 |  |  |
| 重启-数据 | 重启后查同一 todo | id/title 不变 |  |  |
| 重启-登录 | 旧 token 访问 me | 200 |  |  |
| 重启-约束 | 同名注册/错密码 | 409/401 |  |  |
| Docker | 启停容器（选做） | 数据保留 | N/A |  |

---

## 7. 验收标准（Definition of Done）

- [ ] `mvn test`：0 failures / 0 errors；默认跳过项只有 DB/上下文条件用例；
- [ ] `RUN_DB_TESTS=true`：`DbFailureIntegrationTest` 8/8；
- [ ] `api-smoke.ps1`：109/109；
- [ ] 浏览器：17/17；
- [ ] 重启：旧 token 可用、数据保留、重复注册 409、错密码 401；
- [ ] 响应/日志/配置扫描：无明文密码、无 token、无 SQL 细节、无真实密钥；
- [ ] 任何 DB 失败用例都断言“失败”，没有任何“异常后仍返回 code=200 成功”；
- [ ] 证据归档：surefire 报告 + [test-record](test-record-20261208.md) + 浏览器 DOM/截图 + 冒烟日志。

---

## 8. 常见问题

**Q1：`mvn test` 报数据库连接失败？**
默认单测不连库；若失败，检查是否误把 `@SpringBootTest` 的用例打开了（`RUN_DB_TESTS` 未设置时应跳过）。`DemoApplicationTests` 已加条件跳过。

**Q2：DB 故障测试报 `Unknown database 'learn_backend_test'`？**
先执行 §5.2 的建库语句；测试用 `application-it.yml`，不会碰 `learn_backend`。

**Q3：重启后旧 token 失效？**
检查两次启动的 `JWT_SECRET` 是否一致；轮换密钥后旧 token 失效是设计如此。

**Q4：为什么未知路径无 token 返回 404 而不是 401？**
`TokenInterceptor` 只对已映射到 Controller 的 `/api/**` 生效；未知路径走 `NoResourceFoundException`。这不是受保护接口，已在 APIfox 方案 R13 记录；若要统一 401，需要把鉴权前移到 Filter/网关。

**Q5：测试里为什么用 Mockito 而不全部连库？**
单元测试要快、稳定、可定位；真实 DB 行为用 §5.2 的 8 条集成测试补足。两层都要有，不能只做其中一层。