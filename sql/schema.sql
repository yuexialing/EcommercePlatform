-- ============================================================
-- TodoList 数据库初始化脚本（空库一键初始化）
-- 用法:mysql -u root -p < sql/schema.sql
-- 说明:会重建 learn_backend 库中的 users / todos 两张表
-- ============================================================

CREATE DATABASE IF NOT EXISTS learn_backend
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE learn_backend;

DROP TABLE IF EXISTS todos;
DROP TABLE IF EXISTS users;

-- 用户表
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

-- 待办表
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