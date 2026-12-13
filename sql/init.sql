CREATE DATABASE IF NOT EXISTS unigo DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE unigo;

CREATE TABLE IF NOT EXISTS tb_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    phone VARCHAR(20) NOT NULL COMMENT '手机号或学号',
    password VARCHAR(100) NOT NULL COMMENT '加盐密码',
    nick_name VARCHAR(32) DEFAULT '' COMMENT '昵称',
    icon VARCHAR(255) DEFAULT '' COMMENT '头像',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE IF NOT EXISTS tb_activity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(100) NOT NULL COMMENT '活动标题',
    cover VARCHAR(255) DEFAULT '' COMMENT '封面',
    content TEXT COMMENT '活动详情',
    total_quota INT NOT NULL DEFAULT 0 COMMENT '总名额，0表示不限',
    start_time DATETIME NOT NULL COMMENT '报名开始时间',
    end_time DATETIME NOT NULL COMMENT '报名结束时间',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0未开始 1进行中 2已结束',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_start_time (start_time),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活动表';

CREATE TABLE IF NOT EXISTS tb_activity_quota (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    activity_id BIGINT NOT NULL COMMENT '活动ID',
    quota INT NOT NULL COMMENT '剩余名额',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_activity_id (activity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活动名额表';

CREATE TABLE IF NOT EXISTS tb_enroll_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    activity_id BIGINT NOT NULL COMMENT '活动ID',
    order_no VARCHAR(64) NOT NULL COMMENT '报名流水号',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1有效 2已取消',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_user_activity (user_id, activity_id),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_activity_id (activity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='报名记录表';

CREATE TABLE IF NOT EXISTS tb_post (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '作者ID',
    activity_id BIGINT DEFAULT NULL COMMENT '关联活动，NULL表示通用讨论',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '父评论ID，0表示顶层',
    content VARCHAR(1000) NOT NULL COMMENT '内容',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_activity_id (activity_id),
    KEY idx_parent_id (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='讨论帖与评论表';

CREATE TABLE IF NOT EXISTS tb_notice (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '接收人ID',
    type TINYINT NOT NULL COMMENT '1评论 2报名成功',
    content VARCHAR(255) NOT NULL COMMENT '通知内容',
    is_read TINYINT NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内通知表';

INSERT IGNORE INTO tb_activity (id, title, cover, content, total_quota, start_time, end_time, status)
VALUES (1, '校园编程分享会', '', '面向零基础同学的 Spring Boot 入门分享', 100, '2026-12-01 00:00:00', '2027-01-31 23:59:59', 1);

INSERT IGNORE INTO tb_activity_quota (activity_id, quota, version)
VALUES (1, 100, 0);

INSERT IGNORE INTO tb_user (phone, password, nick_name, icon)
VALUES ('13800138000', 'c39db5c0c96c1414de12628a5fcf5367', '测试用户', '');
