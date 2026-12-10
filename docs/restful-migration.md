# RESTful 改造记录

改造时间：2026-12-07
范围：全部现有 HTTP 接口（用户 / 认证 / 待办）

## 1. 新旧接口对照

### 1.1 用户与认证

| 旧接口 | 新接口 | 说明 |
|---|---|---|
| `POST /api/user/register` | `POST /api/users` | 创建用户（注册）；请求体不变 `{name,password}` |
| `POST /api/user/login` | `POST /api/auth/login` | 登录；请求体不变 |
| `POST /api/user/logout` | `POST /api/auth/logout` | 退出；需带 token |
| `GET /api/user/me` | `GET /api/users/me` | 当前用户 |
| `GET /api/user/findById?id=1` | `GET /api/users/{id}` | id 改路径参数；仍只能查自己 |
| `PUT /api/user/profile` | `PUT /api/users/me` | 改用户名；请求体不变 |
| `PUT /api/user/password` | `PUT /api/users/me/password` | 改密码；请求体不变 |
| `DELETE /api/user/me` | `DELETE /api/users/me` | 注销账号 |

### 1.2 待办

| 旧接口 | 新接口 | 说明 |
|---|---|---|
| `POST /api/todo/add` | `POST /api/todos` | 请求体不变 `{title,content}` |
| `GET /api/todo/list?...` | `GET /api/todos?...` | 查询参数不变 |
| `GET /api/todo/{id}` | `GET /api/todos/{id}` | 不变 |
| `POST /api/todo/update`（id 在 body） | `PUT /api/todos/{id}` | **id 移到路径**；body 只放要改的字段 |
| `POST /api/todo/delete`（id 在 body） | `DELETE /api/todos/{id}` | **id 移到路径**，无请求体 |

## 2. 设计说明

| 资源 | 路径 | 语义 |
|---|---|---|
| 用户集合 | `/api/users` | `POST` 创建（注册） |
| 用户单体 | `/api/users/{id}` | `GET` 查询；`{id}` 必须等于当前用户 |
| 当前用户 | `/api/users/me` | 单数别名，等价于"自己这个资源" |
| 登录会话 | `/api/auth/login` / `/api/auth/logout` | 登录/退出不是资源 CRUD，用动作接口更直观 |
| 待办集合 | `/api/todos` | `POST` 创建 / `GET` 列表（含筛选、排序、分页） |
| 待办单体 | `/api/todos/{id}` | `GET` 详情 / `PUT` 更新 / `DELETE` 删除 |

遵循的规则：

1. 资源用**名词复数**（`users`、`todos`），不再用动词（`add/update/delete`）；
2. 用 **HTTP 方法**表达操作：`POST` 创建、`GET` 查询、`PUT` 更新、`DELETE` 删除；
3. 资源标识放**路径**（`/todos/1`），不放请求体；
4. 筛选/排序/分页用**查询参数**，不新增接口；
5. 未登录仍由 `TokenInterceptor` 统一拦截（401），与风格改造无关。

## 3. 代码变更

| 文件 | 变更 |
|---|---|
| [AuthController.java](../demo/src/main/java/com/example/demo/controller/AuthController.java) | **新增**：`/api/auth/login`、`/api/auth/logout`（原 UserController 里的登录/退出迁出） |
| [UserController.java](../demo/src/main/java/com/example/demo/controller/UserController.java) | 类路径 `/api/user` → `/api/users`；注册改为 `POST /api/users`；`findById` → `GET /{id}`；`profile` → `PUT /me`；`password` → `PUT /me/password` |
| [TodoController.java](../demo/src/main/java/com/example/demo/controller/TodoController.java) | 类路径 `/api/todo` → `/api/todos`；`add` → `POST`；`list` → `GET`；`update` → `PUT /{id}`；`delete` → `DELETE /{id}` |
| [InterceptorConfig.java](../demo/src/main/java/com/example/demo/config/InterceptorConfig.java) | 放行白名单改为 `/api/users`（注册）和 `/api/auth/login` |

## 4. 破坏性变更（调用方必须同步）

| 变更 | 影响 |
|---|---|
| 旧路径全部失效 | 访问旧路径返回 `code=404`「接口不存在」，不再是 500 |
| `update`/`delete` 的 id 从 body 移到路径 | 请求体里不再需要（也不应再传）`id` |
| 登录/退出路径变更 | 前端登录、退出按钮要改 URL |
| `GET /api/users/{id}` 只能查自己 | 查别人 → `code=403` |

## 5. 顺带修复的两个问题

1. **`username` 映射不到实体 `name`**：`User` 实体字段叫 `name`，数据库列叫 `username`，驼峰映射对不上，导致 `/api/users/me` 返回 `"name": null`。
   修复：UserMapper.xml 增加 `resultMap`：

   ```xml
   <resultMap id="UserResultMap" type="com.example.demo.entity.User" autoMapping="true">
       <id column="id" property="id"/>
       <result column="username" property="name"/>
   </resultMap>
   ```

   三个查询（findById / findByName / findAll）改用 `resultMap="UserResultMap"`。

2. **未知路径被 500 兜底吞掉**：Spring 6.1+ 未匹配路由抛 `NoResourceFoundException`，原来落到 `@ExceptionHandler(Exception.class)`，返回 HTTP 200 + `code=500`，看起来像"旧接口还能用"。
   修复：`GlobalExceptionHandler` 增加：

   ```java
   @ExceptionHandler(NoResourceFoundException.class)
   public Result<?> handleNoResourceFound(NoResourceFoundException e) {
       return Result.error(404, "接口不存在: /" + e.getResourcePath());
   }
   ```

## 6. 验证记录（真实 HTTP 冒烟）

| 用例 | 结果 |
|---|---|
| `POST /api/users` 注册 | `code=200` |
| `POST /api/auth/login` | `code=200`，拿到 token |
| `GET /api/users/me` | `code=200`，`name=rest_user2`（映射修复生效） |
| `GET /api/users/{id}` | `code=200` |
| `POST /api/todos` | `code=200`，返回 id |
| `GET /api/todos` | `{total:1, page:1, size:10, list:[...]}` |
| `PUT /api/todos/{id}` `{status:true}` | `code=200`，`status=true` |
| `DELETE /api/todos/{id}` | `code=200` |
| `POST /api/todo/add`（旧路径） | `code=404`「接口不存在: /api/todo/add」 |
| 退出后用旧 token 请求 | HTTP **401** |
| `DELETE /api/users/me` | `code=200` |

测试数据已清理（users/todos 均为 0 行），临时服务已关闭。

## 7. 前端对接速查

```text
POST   /api/users              {name,password}          注册
POST   /api/auth/login         {name,password}          → data=token
POST   /api/auth/logout        (Bearer)                 退出
GET    /api/users/me           (Bearer)
GET    /api/users/{id}         (Bearer)
PUT    /api/users/me           {name}                   改用户名
PUT    /api/users/me/password  {oldPassword,newPassword}
DELETE /api/users/me           (Bearer)                 注销

POST   /api/todos              {title,content}
GET    /api/todos              ?status&keyword&sort&page&size
GET    /api/todos/{id}
PUT    /api/todos/{id}         {title?,content?,status?}
DELETE /api/todos/{id}
```