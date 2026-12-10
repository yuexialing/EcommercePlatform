# EcommercePlatform 第一轮：TodoList 与网页登录

 TodoList 项目介绍：后端使用 Spring Boot + MyBatis + MySQL，前端是一个不需要构建、可直接在浏览器操作的单页。项目完成了注册、登录、退出、个人资料、修改密码、待办增删改查、筛选、排序和分页，并用 JWT 做接口鉴权。

这是商城项目的第一个迭代，只实现账号与待办部分，不是完整电商系统；后续轮次会继续在这个仓库上迭代。

## 1. 功能

### 1.1 账号

- 注册：用户名唯一，密码使用 BCrypt 加密后入库。
- 登录：校验用户名和密码，成功后返回 token。
- 退出：当前用户的 `token_version` 加一，旧 token 立即失效。
- 当前用户信息：`GET /api/users/me`。
- 按 ID 查询用户：只能查询自己，查别人返回 403。
- 修改用户名：校验重名；改成自己原来的名字不算重名。
- 修改密码：校验旧密码；修改成功后旧 token 立即失效，需要重新登录。
- 注销账号：在同一事务中先删除该用户的全部待办，再删除用户。

### 1.2 待办

- 创建待办：标题、内容、可选截止时间；所属用户从 token 中获取，不接受前端传入的 `userId`。
- 查询列表：按状态、关键字、创建时间、截止时间、是否逾期筛选。
- 排序：`created`、`updated`、`id`、`title`、`due` 五个字段，支持 `asc` / `desc`。
- 分页：默认第 1 页、每页 20 条，每页最多 100 条。
- 查询详情：只能查看自己的待办。
- 修改：标题、内容、完成状态、截止时间均可单独修改；`clearDue: true` 可清空截止时间。
- 删除：只能删除自己的待办。
- 数据隔离：列表/更新/删除 SQL 带 `user_id`；详情查询后在 Service 校验归属；创建时 `user_id` 取自 token，不能通过改 URL 访问别人的数据。

### 1.3 网页

页面入口：`http://localhost:8080/`。

- 注册、登录、退出。
- 登录后查看和修改用户名、修改密码。
- 新建、编辑、完成/取消完成、删除待办。
- 按状态、关键字、逾期、时间范围筛选，支持排序和分页。
- 操作成功/失败都有页面提示；登录失效时会回到登录页。
- 页面使用原生 HTML/CSS/JavaScript，不依赖 Node.js 或前端构建工具。

## 2. 技术栈

| 层次 | 技术 | 版本/说明 |
| --- | --- | --- |
| 语言 | Java |  21 |
| 后端框架 | Spring Boot | 4.0.9 |
| Web | Spring Web MVC | `spring-boot-starter-webmvc` |
| 数据访问 | MyBatis | `mybatis-spring-boot-starter` 4.0.1，XML 映射 |
| 数据库 | MySQL | 8.x，库名 `learn_backend` |
| 鉴权 | JWT | `jjwt` 0.9.1 + JAXB，HS256 |
| 密码 | BCrypt | `spring-security-crypto` |
| 参数校验 | Jakarta Validation | `spring-boot-starter-validation` |
| 简化代码 | Lombok | `@Data` `@Slf4j` 等 |
| 构建 | Maven Wrapper | `mvnw` / `mvnw.cmd` |
| 测试 | JUnit 5、Mockito、MockMvc、AssertJ | 单元、接口、数据库故障、安全契约 |
| 前端 | 原生 HTML/CSS/JavaScript | `src/main/resources/static/index.html` |


## 3. 目录结构

```text
demo/
├─ pom.xml
├─ mvnw
├─ mvnw.cmd
├─ docs/EcommercePlatform.apifox.json  # Apifox 项目数据：接口 + 调试用例
├─ src/main/java/com/example/demo/
│  ├─ DemoApplication.java      # 启动类
│  ├─ controller/               # AuthController、UserController、TodoController
│  ├─ service/                  # 业务接口
│  │  └─ impl/                  # UserServiceImpl、TodoServiceImpl
│  ├─ mapper/                   # MyBatis Mapper 接口
│  ├─ entity/                   # User、Todo
│  ├─ common/                   # Result、PageResult、BusinessException、全局异常处理
│  ├─ interceptor/              # TokenInterceptor
│  ├─ filter/                   # CorsFilter
│  ├─ config/                   # 拦截器、过滤器、BCrypt 配置
│  ├─ context/                  # UserContext（ThreadLocal）
│  └─ utils/                    # JWTUtils
├─ src/main/resources/
│  ├─ application.yml           # 配置（敏感项在环境变量配置）
│  ├─ schema.sql                # 建表脚本，应用启动时自动执行
│  ├─ mapper/                   # UserMapper.xml、TodoMapper.xml
│  └─ static/index.html         # 网页入口
└─ src/test/java/com/example/demo/
   ├─ controller/               # 接口测试（MockMvc）
   ├─ service/                  # 业务单元测试
   ├─ interceptor/              # 拦截器测试
   ├─ utils/                    # JWT 测试
   ├─ security/                 # 安全契约测试
   ├─ common/                   # 全局异常测试
   └─ integration/              # 数据库故障集成测试
```

仓库根目录还有 `sql/schema.sql`，用于空库重建（会 `DROP TABLE`），不在上面的 `demo/` 树内；后文按 `demo/` 为根写成 `../sql/schema.sql`。

## 4. 本地运行

### 4.1 前置条件

- JDK 21（`java -version` 检查）。
- MySQL 8.x，已启动。
- 不需要单独安装 Maven，仓库自带 Maven Wrapper。
- 默认端口：应用 `8080`，MySQL `3306`。

### 4.2 创建数据库

首次初始化有两种方式，二选一：

1. **空库/开发环境重建**：执行仓库根目录的 `sql/schema.sql`。它会创建数据库、先 `DROP TABLE` 再建表；**会删除已有用户和待办**，不要对需要保留的数据执行。
2. **只创建空库，让应用启动时建表**：执行下面的 `CREATE DATABASE`，再按 4.4 启动。应用会执行 `src/main/resources/schema.sql`，该脚本只使用 `CREATE TABLE IF NOT EXISTS`，不会删数据。

```sql
CREATE DATABASE IF NOT EXISTS learn_backend
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
```

### 4.3 设置环境变量

`application.yml` 中数据库用户名、数据库密码、JWT 密钥都只写占位符，没有默认密码。启动前必须设置：

| 变量 | 必填 | 说明 |
| --- | --- | --- |
| `DB_USERNAME` | 是 | MySQL 用户名，例如 `root` |
| `DB_PASSWORD` | 是 | 该用户的密码 |
| `JWT_SECRET` | 是 | 至少 32 字节的随机字符串，用于 HS256 签名 |

PowerShell：

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "数据库密码"

# 生成 48 字节随机密钥
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 48
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```

macOS / Linux：

```bash
export DB_USERNAME='todo_app'
export DB_PASSWORD='数据库密码'
export JWT_SECRET="$(openssl rand -base64 48)"
```

### 4.4 启动

Windows：

```powershell
cd D:\EcommercePlatform\demo
.\mvnw.cmd spring-boot:run
```

macOS / Linux：

```bash
cd demo
./mvnw spring-boot:run
```

首次启动时，`spring.sql.init.mode=always` 会执行 `src/main/resources/schema.sql`，创建 `users`、`todos` 两张表。看到类似 `Started DemoApplication` 的日志后，打开：

```text
http://localhost:8080/
```

停止：在运行窗口按 `Ctrl+C`。如果 8080 被占用，先停止旧进程，或临时指定其他端口：

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```

### 4.5 配置项说明

| 配置 | 位置 | 默认值/说明 |
| --- | --- | --- |
| 数据库 URL | `application.yml` | `jdbc:mysql://localhost:3306/learn_backend?...serverTimezone=Asia/Shanghai` |
| 数据库用户名 | `application.yml` | `${DB_USERNAME}` |
| 数据库密码 | `application.yml` | `${DB_PASSWORD}` |
| 建表初始化 | `application.yml` | `spring.sql.init.mode=always` |
| Mapper 位置 | `application.yml` | `classpath:mapper/*.xml` |
| JWT 密钥 | `application.yml` | `${JWT_SECRET}`，启动时校验至少 32 字节 |
| JWT 有效期 | `application.yml` | `86400000` 毫秒（24 小时） |
| SQL 日志 | `application.yml` | Mapper 默认 `info`；排查时临时改为 `debug` |

如果数据库不在本机或端口不是 3306，修改 `spring.datasource.url`，不要把密码直接写进 URL。

## 5. 数据库设计、建表与 SQL 实现

### 5.1 `users`

| 字段 | 类型 | 约束/说明 |
| --- | --- | --- |
| `id` | `int` | 主键，自增 |
| `username` | `varchar(50)` | 非空，唯一索引 `uk_username` |
| `password` | `varchar(100)` | 非空，保存 BCrypt 密文，不保存明文 |
| `token_version` | `int` | 非空，默认 0；退出、改密时加一，用于作废旧 token |
| `created_time` | `timestamp` | 默认当前时间 |
| `updated_time` | `timestamp` | 默认当前时间，更新时自动刷新 |

用户名唯一约束既用于业务查重，也用于防止并发注册：两个请求同时通过“查重”时，最终只有一个能插入成功，另一个由数据库唯一约束抛出 `DuplicateKeyException`，接口返回 409。

### 5.2 `todos`

| 字段 | 类型 | 约束/说明 |
| --- | --- | --- |
| `id` | `int` | 主键，自增 |
| `title` | `varchar(100)` | 非空 |
| `user_id` | `int` | 非空，所属用户 |
| `content` | `varchar(1000)` | 非空 |
| `status` | `tinyint(1)` | 非空，默认 0；0 未完成，1 已完成 |
| `due_at` | `datetime` | 可空，截止时间 |
| `created_at` | `timestamp` | 默认当前时间 |
| `updated_at` | `timestamp` | 默认当前时间，更新时自动刷新 |

### 5.3 索引设计

- `PRIMARY KEY (id)`：InnoDB 聚簇索引，叶子节点存放整行数据。
- `uk_username (username)`：保证用户名唯一，也用于注册查重和登录查询。
- `idx_user_created (user_id, created_at)`：支持“某个用户的待办按创建时间筛选/排序”。复合索引遵循最左前缀，查询必须带 `user_id` 才能有效利用。
- `idx_user_due (user_id, due_at)`：支持按截止时间筛选和逾期查询。
- `status` 只有 0/1 两种值，选择性低，没有单独建索引；列表查询始终先带 `user_id`，再按需过滤状态。

查询时还要注意：

- 列表、计数都先按 `user_id` 定位，符合复合索引的最左前缀。
- 按创建时间排序、按截止时间筛选、逾期查询都有对应索引可用。
- `COUNT(*)` 只需要索引列时可能走覆盖索引，减少回表；具体执行计划可用 `EXPLAIN` 验证。
- 复合索引的列顺序不是随意的：等值条件（`user_id`）在前，范围/排序条件（时间）在后。

### 5.4 建表与初始化

项目有两套 schema 脚本，职责不同：

| 脚本 | 用途 | 是否删数据 | 执行方式 |
| --- | --- | --- | --- |
| `../sql/schema.sql` | 空库/开发环境一键重建 | **会 `DROP TABLE`** | 手工执行 |
| `src/main/resources/schema.sql` | 应用启动时初始化 | 不删数据 | Spring 自动执行 |

#### 5.4.1 `../sql/schema.sql`：空库重建脚本（会删表）

该脚本会创建 `learn_backend` 库，并先删除再重建 `users`、`todos`。它适合第一次运行或确认可以清空数据的开发环境，**不要在生产库或需要保留数据的库上执行**。

```sql
CREATE DATABASE IF NOT EXISTS learn_backend
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE learn_backend;

DROP TABLE IF EXISTS todos;
DROP TABLE IF EXISTS users;

CREATE TABLE users (
  id            int          NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  username      varchar(50)  NOT NULL                COMMENT '用户名,唯一',
  password      varchar(100) NOT NULL                COMMENT 'BCrypt 密文',
  token_version int          NOT NULL DEFAULT 0      COMMENT 'token版本号,退出/改密时+1',
  created_time  timestamp    NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
  updated_time  timestamp    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE todos (
  id         int           NOT NULL AUTO_INCREMENT COMMENT '待办ID',
  title      varchar(100)  NOT NULL                COMMENT '标题',
  user_id    int           NOT NULL                COMMENT '所属用户ID',
  content    varchar(1000) NOT NULL                COMMENT '内容',
  status     tinyint(1)    NOT NULL DEFAULT 0      COMMENT '0未完成/1已完成',
  due_at     datetime      NULL DEFAULT NULL       COMMENT '截止时间,可为空',
  created_at timestamp     NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at timestamp     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  KEY idx_user_created (user_id, created_at),
  KEY idx_user_due (user_id, due_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='待办表';
```

#### 5.4.2 `src/main/resources/schema.sql`：应用启动初始化

- 只使用 `CREATE TABLE IF NOT EXISTS`，不会清空已有数据。
- `spring.sql.init.mode=always`，应用每次启动都会执行；重复启动不会重复建表，也不会删除用户和待办。
- 空库首次启动即可完成初始化，不需要手工执行 SQL。
- 如果后续修改表结构，`CREATE TABLE IF NOT EXISTS` 不会自动改旧表；需要手动 `ALTER TABLE`，或引入 Flyway/Liquibase 做版本化迁移。


#### 5.4.3 两份脚本怎么选

- 第一次运行、或确认可以清空开发数据：用 `../sql/schema.sql` 重建，再启动应用。
- 已有数据、只想正常启动：不要运行重建脚本，直接启动应用；它会执行 `src/main/resources/schema.sql`，保留原数据。
- 只创建空库、不执行 `DROP`：按 4.2 的 `CREATE DATABASE`，再启动应用。

### 5.5 动态 SQL

`TodoMapper.xml` 中：

- `<sql id="Base_Column_List">` 复用列清单。
- `<sql id="Condition_Where">` 被列表查询和计数查询共同引用，保证 `total` 和 `list` 的筛选条件一致。
- `<where>` + `<if>` 根据传入参数拼接可选条件，`<where>` 会自动去掉多余的前导 `AND`。
- 排序字段通过 `<choose>` 固定分支选择，Service 里还有 `SORT_WHITELIST` 白名单；用户输入不会拼进 SQL。
- 更新使用 `<set>` + `<if>`，只更新传入的字段；空 `SET` 在 Service 层提前拦截。
- 所有值都用 `#{}` 占位符，不使用 `${}` 拼接用户输入，避免 SQL 注入。
- 分页使用 `LIMIT #{offset}, #{limit}`，并额外加 `, id DESC` 作为稳定排序，减少翻页时重复或漏数据。

### 5.6 事务与失败处理

- 注册：查重 + 插入；并发冲突由 `uk_username` 兜底，捕获 `DuplicateKeyException` 返回 409。
- 改密：更新密码和 `token_version` 在同一事务中；任一步失败都回滚，不能让“密码已改但旧 token 还能用”的中间状态出现。
- 注销：删除待办和删除用户在同一个事务中；删除用户失败会回滚待办删除。
- 所有写操作都检查影响行数；不是 1 就抛业务异常，不能把失败当成功返回。
- 数据库异常由全局异常处理器转成 500 和通用提示，详细堆栈只写服务端日志。

## 6. 网页使用

1. 打开 `http://localhost:8080/`。
2. 首次使用点击“注册”，用户名不超过 50 个字符，密码 6–64 位。
3. 注册成功后登录；登录成功会把 JWT 保存在浏览器 `localStorage` 的 `todo.token` 中。
4. 在待办区域填写标题、内容、可选截止时间，创建待办。
5. 可以修改、标记完成/未完成、删除、筛选、排序和翻页。
6. 顶部可以修改用户名、修改密码、退出登录。
7. 修改密码或退出后，旧 token 失效；再访问受保护接口会提示重新登录。

页面是借助AI实现；主要目标是让注册、登录、鉴权、待办操作和错误提示都能在浏览器里完成。

## 7. HTTP 接口

### 7.1 统一响应格式

成功：

```json
{
  "code": 200,
  "message": "成功",
  "data": {}
}
```

失败也会返回真实的 HTTP 状态码，响应体仍是同一结构：

```json
{
  "code": 401,
  "message": "未登录，请先登录",
  "data": null
}
```

`code` 与 HTTP 状态码保持一致；`data` 在失败时为 `null`。接口不会把异常堆栈、SQL、密码等内部细节返回给前端。

### 7.2 接口列表

除特别标注外，`/api/**` 接口都需要请求头：

```http
Authorization: Bearer <登录接口返回的 token>
```

| 分组 | 方法 | 路径 | 需要登录 | 说明 |
| --- | --- | --- | --- | --- |
| Auth | POST | `/api/auth/login` | 否 | 登录，成功返回 JWT |
| Auth | POST | `/api/auth/logout` | 是 | 退出，当前 token 立即失效 |
| Users | POST | `/api/users` | 否 | 注册 |
| Users | GET | `/api/users/me` | 是 | 当前用户信息 |
| Users | GET | `/api/users/{id}` | 是 | 按 ID 查询，只能查自己，无实际作用重在演示响应403 |
| Users | PUT | `/api/users/me` | 是 | 修改用户名，body：`{"name":"..."}` |
| Users | PUT | `/api/users/me/password` | 是 | 修改密码，body：`{"oldPassword":"...","newPassword":"..."}` |
| Users | DELETE | `/api/users/me` | 是 | 注销账号，同时删除自己的待办 |
| Todos | POST | `/api/todos` | 是 | 创建待办 |
| Todos | GET | `/api/todos` | 是 | 列表、筛选、排序、分页 |
| Todos | GET | `/api/todos/{id}` | 是 | 待办详情 |
| Todos | PUT | `/api/todos/{id}` | 是 | 更新待办 |
| Todos | DELETE | `/api/todos/{id}` | 是 | 删除待办 |

注册和登录是拦截器白名单；其余接口由 `TokenInterceptor` 校验 token。

### 7.3 请求示例

登录：

```http
POST /api/auth/login
Content-Type: application/json

{
  "name": "demo_user",
  "password": "ChangeMe123!"
}
```

成功响应：

```json
{
  "code": 200,
  "message": "成功",
  "data": "<JWT>"
}
```

创建待办：

```http
POST /api/todos
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "title": "完成第一轮考核",
  "content": "整理 README、接口文档和测试记录",
  "dueAt": "2026-12-20T18:00:00"
}
```

更新待办（只传要改的字段）：

```http
PUT /api/todos/1
Authorization: Bearer <JWT>
Content-Type: application/json

{
  "status": true
}
```

清空截止时间：

```json
{
  "clearDue": true
}
```

`clearDue` 和 `dueAt` 不能同时传，否则返回 400。

列表查询参数：

| 参数 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `status` | boolean | 不筛选 | `true` 已完成，`false` 未完成 |
| `keyword` | string | 不筛选 | 在标题和内容中模糊匹配 |
| `createdFrom` / `createdTo` | ISO 时间 | 不筛选 | 创建时间范围，格式 `yyyy-MM-ddTHH:mm:ss` |
| `dueFrom` / `dueTo` | ISO 时间 | 不筛选 | 截止时间范围 |
| `overdue` | boolean | 不筛选 | `true` 只看未完成且已过截止时间的待办 |
| `sort` | string | `created` | `created` / `updated` / `id` / `title` / `due` |
| `order` | string | `desc` | `asc` / `desc` |
| `page` | int | `1` | 页码，小于 1 按 1 处理 |
| `size` | int | `20` | 每页条数，最大 100 |

列表响应的 `data` 是分页对象：

```json
{
  "total": 1,
  "page": 1,
  "size": 20,
  "list": [
    {
      "id": 1,
      "title": "完成第一轮考核",
      "content": "整理 README、接口文档和测试记录",
      "status": false,
      "dueAt": "2026-12-20T18:00:00",
      "createdAt": "2026-12-10T10:00:00",
      "updatedAt": "2026-12-10T10:00:00"
    }
  ]
}
```

### 7.4 错误状态码

| HTTP 状态 | 典型场景 |
| --- | --- |
| 400 | 参数为空、长度不合法、JSON 格式错误、时间格式错误、更新时没有传任何字段 |
| 401 | 未带 token、token 过期/伪造、退出或改密后旧 token 失效 |
| 403 | 查询其他用户的待办或用户信息 |
| 404 | 用户或待办不存在；更新/删除别人的待办也按 404 处理，避免泄露资源是否存在 |
| 405 | 请求方法错误，响应头带 `Allow` |
| 406 | `Accept` 无法满足 |
| 409 | 用户名已存在 |
| 415 | `Content-Type` 不是 `application/json` |
| 500 | 数据库写入失败、系统内部异常；只返回通用提示，详细堆栈写入服务端日志 |

## 8. 鉴权设计

### 8.1 JWT 内容

登录成功后签发 JWT，使用 HS256 签名，默认 24 小时过期。Payload 中包含：

- `sub`：用户 ID。
- `ver`：签发时的 `token_version`。
- `iat`：签发时间。
- `exp`：过期时间。

`JWT_SECRET` 少于 32 字节时应用启动失败，避免使用弱密钥。

### 8.2 请求流程

1. 浏览器登录，拿到 token。
2. 前端在后续请求中带上 `Authorization: Bearer <token>`。
3. `TokenInterceptor` 拦截 `/api/**`，放行注册、登录和 OPTIONS 预检。
4. 拦截器解析 token，校验签名和过期时间；解析失败返回 401。
5. 按 token 中的用户 ID 查询 `users` 表，比较 `token_version`；用户不存在或版本不一致返回 401。
6. 校验通过后，把用户 ID 写入 `UserContext`（ThreadLocal）。
7. Controller/Service 通过 `UserContext` 获取当前用户，不接受前端传入的 `userId`。
8. 请求结束后 `afterCompletion` 清理 ThreadLocal，避免线程复用导致用户串数据。

### 8.3 退出、改密和过期

- 退出：`POST /api/auth/logout` 把当前用户的 `token_version + 1`，旧 token 全部失效。
- 改密：更新密码后同样把 `token_version + 1`；旧 token 立即失效，用户需要重新登录。
- 过期：token 超过 24 小时，解析时被拒绝，返回 401。
- 注销：删除用户及其待办；之后再使用旧 token 会因用户不存在而返回 401。

### 8.4 Cookie、Session、Token 的区别及使用

- Cookie 是浏览器自动携带的小段数据；Session 通常把登录状态存在服务端，靠 Cookie 里的 Session ID 关联。
- 本项目不使用 Session，也不依赖 Cookie 保存登录态；token 由前端显式放进 `Authorization` 请求头。
- JWT 自带签名和过期时间，但并不是完全“无状态”：每次请求仍会查 `users` 表校验用户和 `token_version`，这样退出、改密、删号才能真正让旧 token 失效。
- 当前页面把 token 放在 `localStorage`，实现简单，但要注意 XSS 风险；生产环境可改为 HttpOnly、Secure、SameSite 的 Cookie，并配合 CSRF 防护。

### 8.5 数据隔离

- 待办的列表、更新、删除 SQL 带 `user_id`；详情查询后在 Service 校验归属，越权时拒绝访问。
- 详情接口先查待办，再比较 `todo.userId` 与当前用户；不是自己的返回 403。
- 更新/删除别人的待办返回 404，不暴露资源是否存在。
- 用户信息接口只能查自己；`GET /api/users/{id}` 的 ID 与当前用户不一致时返回 403。

## 9. 分层与 MVC

### 9.1 请求路径

```text
浏览器页面（View）
   │  HTTP + JSON
   ▼
Controller（AuthController / UserController / TodoController）
   │  参数校验、取当前用户、组装 Result
   ▼
Service（UserServiceImpl / TodoServiceImpl）
   │  业务规则、事务、权限判断
   ▼
Mapper（UserMapper / TodoMapper，XML 中写 SQL）
   │
   ▼
MySQL（users / todos）
```

响应按相反方向返回：Mapper 返回实体 → Service 返回业务结果 → Controller 包装成 `Result` / `PageResult` → 页面用 JavaScript 渲染。

### 9.2 MVC 与 三层架构在代码中的体现

- Model：`User`、`Todo` 以及 `Result`、`PageResult` 等数据模型。
- View：`static/index.html` 是浏览器看到的页面；接口返回的 JSON 也是给页面消费的数据，不是 JSP 服务端模板。
- Controller：接收 HTTP 请求、做参数校验、调用 Service、返回 JSON。
- Service、Mapper 是后端代码分层，不属于 MVC 的三个角色；把它们直接等同于 MVC 是不准确的。

## 10. 接口文档与 Apifox 调试

### 10.1 文档入口

- Apifox 项目数据（接口 + 调试用例）：`docs/EcommercePlatform.apifox.json`
- 内容：13 个接口，77 条调试用例（15 条正向、62 条负向），按 `Auth`、`Users`、`Todos` 分组。
- 导入方式：Apifox → 团队项目 → 导入项目 → 选择该文件；已有项目可用“项目设置 → 导入数据”选择 Apifox 格式。
- 该文件是 Apifox 项目格式，不是 OpenAPI；导入后不能再按 OpenAPI 方式使用。
- 导入后把环境里的 Base URL 改为本机 `http://localhost:8080`；用例中的测试账号、密码、token 需要替换为自己环境的数据。

用例是请求模板，响应结果和状态码需要人工核对；自动化断言仍以 `src/test/java` 下的 JUnit 测试为准。

### 10.2 调试步骤

1. 导入项目数据后，先看 `Auth / 登录`。
2. 在 Apifox 环境中把 Base URL 改为本机 `http://localhost:8080`。
3. 先调用 `POST /api/users` 注册，再调用 `POST /api/auth/login`。
4. 复制登录响应中的 `data` 字符串（JWT），在 Apifox 的 Auth 配置中选择 Bearer Token，或手动加请求头：

   ```http
   Authorization: Bearer <token>
   ```

5. 调用 `GET /api/users/me` 验证 token。
6. 调用 `POST /api/todos` 创建待办，再测试列表、详情、更新、删除。
7. 删除请求头或使用过期 token，确认受保护接口返回 401。
8. 用用户 A 的 token 访问用户 B 的待办，确认返回 403/404，不能读到或改到别人的数据。
9. 调用退出接口后，再用旧 token 访问，确认返回 401。
10. 在 Apifox 中逐条运行 77 条调试用例；正向用例先准备可用账号和 token，负向用例重点核对 400/401/403/404/409/415 等状态码。


## 11. 测试

### 11.1 运行

```powershell
cd D:\EcommercePlatform\demo
.\mvnw.cmd test
```

macOS / Linux：

```bash
cd demo
./mvnw test
```

测试前同样要设置 `DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`；`DbFailureIntegrationTest` 会连接本机 MySQL 并临时创建触发器模拟写失败，不要指向生产库。

### 11.2 覆盖范围

| 测试类 | 覆盖内容 |
| --- | --- |
| `TodoServiceImplTest` | 创建、查询、更新、删除；空标题/空内容、超长字段、非法时间、分页边界、排序回退、越权、目标不存在 |
| `UserServiceImplTest` | 注册、BCrypt 密文、重复注册、登录成功/失败、退出、改资料、改密、注销；事务注解与写失败 |
| `TodoControllerTest` | 待办接口正常/非法参数/未登录/非法 token/JSON 错误/越权/数据库失败 500/方法不允许 |
| `UserAuthControllerTest` | 注册、登录、退出、当前用户、按 ID 查询、改资料、改密、注销；旧 token 失效、未登录、重复注册 |
| `TokenInterceptorTest` | 非 Controller 放行、OPTIONS 放行、缺 token、错误 scheme、非法 token、用户不存在、版本不一致、上下文清理 |
| `JWTUtilsTest` | 签发/解析、过期、篡改、换密钥、垃圾 token、短密钥拒绝、token 不含密码 |
| `GlobalExceptionHandlerTest` | 业务异常映射真实 HTTP 状态、参数错误、JSON 错误、405/415/404、500 不泄露内部细节 |
| `SecurityContractTest` | 响应不包含 password/tokenVersion/userId、日志不落密码/token、配置使用环境变量占位符 |
| `DbFailureIntegrationTest` | 注册/创建/删除/改密/改资料/退出/更新/删除在数据库写失败时的回滚与数据一致性 |
| `DemoApplicationTests` | Spring 上下文加载 |

测试断言预期状态码、错误消息和数据库副作用，不只打印响应。

### 11.3 执行记录

待填写实际运行结果：执行时间、JDK/Maven/MySQL 版本、通过/失败/跳过数量、失败用例及修复情况。当前不要写“全部通过”。


## 12. 安全说明

- 密码使用 BCrypt 加密存储，数据库和日志中不出现明文密码。
- `User.password`、`User.tokenVersion` 使用 `@JsonIgnore`，`User.toString()` 排除密码。
- 接口错误响应不返回堆栈、SQL、数据库连接信息；详细异常只写服务端日志。
- 数据库账号、数据库密码、JWT 密钥全部通过环境变量注入；仓库中的 `application.yml` 只有占位符。
- SQL 使用 `#{}` 参数绑定；排序字段使用白名单 + `<choose>` 固定分支，不拼接用户输入。
- 待办的列表、更新、删除带 `user_id`；详情查询后在 Service 校验归属；用户信息接口只能访问自己。
- JWT 设置了过期时间；退出、改密、删号通过 `token_version` 让旧 token 失效。
- `CorsFilter` 当前允许所有来源，是为了本地页面/端口调试方便；生产环境会限制为实际前端域名。


## 13. 已知限制与未完成项

- Dockerfile / compose.yaml 为选学内容，本轮未做。
- Apifox 项目数据中的请求地址默认是本机 `http://localhost:8080`；导入后按自己的环境修改，用例中的账号、密码和 token 也要替换。

## 14. 提交清单

- [x] 后端源码：`src/main/java`
- [x] 网页：`src/main/resources/static/index.html`
- [x] 依赖与构建：`pom.xml`、`mvnw`、`mvnw.cmd`
- [x] 建表脚本：`src/main/resources/schema.sql`（启动初始化）、`../sql/schema.sql`（空库重建）
- [x] 配置示例：`src/main/resources/application.yml`（仅占位符）
- [x] 接口文档：Apifox 共享链接、`接口文档.md`、`接口文档.html`
- [x] 自动化测试：`src/test/java`
- [ ] Dockerfile / compose.yaml（选学，未做）
- [x] Apifox 项目数据（接口 + 调试用例）：`docs/EcommercePlatform.apifox.json`（77 条用例）