-- 压测专用活动，名额 50 个，200 个人抢，验证不超卖
-- 用 id=99 避免和现有活动冲突；报名时间设为长期开放

USE unigo;

INSERT INTO tb_activity (id, title, cover, content, total_quota, start_time, end_time, status)
VALUES (99, 'JMeter压测专用活动', '', '压测用完即删', 50,
        '2026-01-01 00:00:00', '2027-12-31 23:59:59', 1)
ON DUPLICATE KEY UPDATE
    title = VALUES(title),
    total_quota = VALUES(total_quota),
    start_time = VALUES(start_time),
    end_time = VALUES(end_time),
    status = VALUES(status);

INSERT INTO tb_activity_quota (activity_id, quota, version)
VALUES (99, 50, 0)
ON DUPLICATE KEY UPDATE quota = 50, version = 0;

-- 清理 Redis 中活动 99 的旧数据（在 Redis 命令行执行）
-- DEL enroll:quota:99 enroll:order:99 enroll:time:99
-- DEL cache:activity:99
