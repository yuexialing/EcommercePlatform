-- 应用启动时自动执行(spring.sql.init.mode=always)
-- 只创建不存在的表,不会清空或修改已有数据(CREATE TABLE IF NOT EXISTS实现)
CREATE TABLE IF NOT EXISTS users (
  id            int          NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  username      varchar(50)  NOT NULL                COMMENT '用户名,唯一',
  password      varchar(100) NOT NULL                COMMENT 'BCrypt 密文',
  token_version int          NOT NULL DEFAULT 0      COMMENT 'token版本号,退出/改密时+1',
  created_time  timestamp    NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
  updated_time  timestamp    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE IF NOT EXISTS todos (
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