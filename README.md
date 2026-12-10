# EcommercePlatform

EcommercePlatform 是一个面向电商场景的全栈练习项目。第一轮以 TodoList 为业务载体，练习 HTTP 接口、Spring Boot、MySQL、JWT 鉴权与前后端协作；后续轮次会继续迭代商品、购物车、订单和支付模块。

> 当前进度：第一轮已完成。应用代码和测试在 `demo/`，接口文档在 `docs/`，完整说明见 [demo/README.md](demo/README.md)。

## 本轮功能

### 账号

- 注册、登录、退出；
- 查看和修改个人资料；
- 修改密码，改密后旧 token 立即失效；
- 注销账号；
- JWT 鉴权，未登录不能访问受保护接口；
- 用户只能访问自己的待办和个人信息。

### 待办

- 创建、列表、详情、修改、删除；
- 标记完成 / 未完成；
- 按状态、关键字、时间范围、是否逾期筛选；
- 按创建时间、更新时间、ID、标题、截止时间排序；
- 分页查询；
- 非法参数、目标不存在、越权访问都有明确响应。

### 网页

- 原生 HTML/CSS/JavaScript，单页应用，不需要 Node.js 或前端构建工具；
- 注册、登录、退出；
- 查看和修改用户名、修改密码；
- 待办的增删改查、筛选、排序和分页；
- 操作成功和失败都有页面提示。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 语言 | Java 21 |
| 后端框架 | Spring Boot 4.0.9 |
| Web | Spring Web MVC |
| 数据访问 | MyBatis 4.0.1，XML 映射 |
| 数据库 | MySQL 8.x，库名 `learn_backend` |
| 鉴权 | JWT（jjwt 0.9.1，HS256） |
| 密码 | BCrypt |
| 构建 | Maven Wrapper |
| 测试 | JUnit 5、Mockito、MockMvc、AssertJ |
| 前端 | 原生 HTML/CSS/JavaScript |

## 目录结构

```text
EcommercePlatform/
├─ demo/                          # Spring Boot 应用
│  ├─ src/main/java/              # Controller、Service、Mapper、鉴权与异常处理
│  ├─ src/main/resources/
│  │  ├─ application.yml          # 配置，敏感项从环境变量读取
│  │  ├─ schema.sql               # 应用启动时建表，不删数据
│  │  ├─ mapper/                  # MyBatis XML
│  │  └─ static/index.html        # 网页入口
│  ├─ src/test/java/              # 单元、接口、鉴权、安全契约测试
│  └─ README.md                   # 完整运行、接口、测试与设计说明
├─ docs/
│  └─ EcommercePlatform.apifox.json  # Apifox 项目数据：接口 + 调试用例
├─ sql/                           # 空库重建脚本
└─ README.md
```

## 快速开始

### 1. 环境要求

- JDK 21；
- MySQL 8.x，已启动；
- 不需要单独安装 Maven，仓库自带 Maven Wrapper；
- 默认端口：应用 `8080`，MySQL `3306`。

### 2. 创建数据库

创建一个空库，应用启动时会自动建表：

```sql
CREATE DATABASE IF NOT EXISTS learn_backend
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
```

如果确实需要清空并重建全部数据，可以执行 `sql/schema.sql`。该脚本会先 `DROP TABLE`，**会删除已有用户和待办**，不要对需要保留的数据执行。

### 3. 设置环境变量

数据库用户名、数据库密码和 JWT 密钥都从环境变量读取，仓库中没有默认密码。

PowerShell：

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "你的数据库密码"

# 生成 48 字节随机密钥
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 48
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```

macOS / Linux：

```bash
export DB_USERNAME='root'
export DB_PASSWORD='你的数据库密码'
export JWT_SECRET="$(openssl rand -base64 48)"
```

`JWT_SECRET` 至少 32 字节，正式使用时应使用随机生成的长密钥。

### 4. 启动应用

Windows：

```powershell
cd demo
.\mvnw.cmd spring-boot:run
```

macOS / Linux：

```bash
cd demo
./mvnw spring-boot:run
```

看到类似 `Started DemoApplication` 的日志后，打开：

```text
http://localhost:8080/
```

如果 8080 被占用，可以临时指定其他端口：

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```

停止应用：在运行窗口按 `Ctrl+C`。

### 5. 测试

```powershell
cd demo
.\mvnw.cmd test
```

最近一次完整执行结果：

```text
Tests run: 139, Failures: 0, Errors: 0, Skipped: 9
BUILD SUCCESS
```

其中 9 个跳过项为 1 个 Spring 上下文测试和 8 个需要独立数据库故障环境的测试，不是失败。

## 接口文档与调试

- Apifox 项目数据：`docs/EcommercePlatform.apifox.json`，包含 13 个接口和 77 个调试用例。在 Apifox 中选择“导入项目数据”，该文件不是 OpenAPI 文件。
- 更完整的数据库、接口、测试、安全和故障排查说明：`demo/README.md`。

Apifox 导出文件中的账号、密码和 token 均为本机测试数据，导入后请替换为自己的环境数据，不要用于生产环境。

## 说明与限制

- 这是商城项目的第一个迭代，只包含账号和 TodoList，不是完整电商系统。
- Docker 在本轮为选学内容，当前未提供 `Dockerfile` 和 `compose.yaml`。
- 应用使用 JWT 鉴权，修改密码、退出或注销账号后旧 token 会失效。
- 数据库初始化脚本分为两种：`sql/schema.sql` 用于空库重建，`demo/src/main/resources/schema.sql` 用于应用启动时安全建表。
- 密码使用 BCrypt 存储，接口不返回密码字段。

## 后续计划

- 商品与分类管理；
- 购物车；
- 订单与库存；
- 支付与收货信息；
- 更完整的权限和后台管理功能。

## 仓库

GitHub：<https://github.com/yuexialing/EcommercePlatform>