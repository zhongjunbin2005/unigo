package com.unigo.service.impl;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.unigo.dto.EnrollmentMessage;
import com.unigo.dto.UserDTO;
import com.unigo.entity.Activity;
import com.unigo.entity.ActivityQuota;
import com.unigo.mapper.ActivityMapper;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.service.EnrollmentPersistenceService;
import com.unigo.service.EnrollmentService;
import com.unigo.utils.RedisConstants;
import com.unigo.utils.UserHolder;
import com.unigo.config.RabbitMQConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.UUID;

@Slf4j
@Service
public class EnrollmentServiceImpl implements EnrollmentService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedisScript<Long> enrollScript;
    @Resource
    private RedisScript<Long> compensateEnrollScript;
    @Resource
    private RabbitTemplate rabbitTemplate;
    @Resource
    private ActivityMapper activityMapper;
    @Resource
    private ActivityQuotaMapper activityQuotaMapper;
    @Resource
    private EnrollmentPersistenceService enrollmentPersistenceService;

    @Override
    public String enroll(long activityId) {
        UserDTO user = UserHolder.getUser();
        initializeEnrollment(activityId);
        validateEnrollmentTime(activityId);

        EnrollmentMessage message = new EnrollmentMessage(
                user.getId(), activityId, UUID.randomUUID().toString().replace("-", "")
        );

        Long result = stringRedisTemplate.execute(
                enrollScript,
                Arrays.asList(
                        RedisConstants.ENROLL_QUOTA_KEY + activityId,
                        RedisConstants.ENROLL_ORDER_KEY + activityId
                ),
                user.getId().toString(),
                Long.toString(activityId)
        );

        if (result == null) {
            throw new IllegalStateException("报名结果异常，请稍后重试");
        }
        if (result == 4) {
            throw new IllegalStateException("活动未开放报名");
        }
        if (result == 1) {
            throw new IllegalStateException("名额已满");
        }
        if (result == 2) {
            throw new IllegalStateException("不可重复报名");
        }
        if (result != 0) {
            throw new IllegalStateException("报名结果异常，请稍后重试");
        }

        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.ENROLL_QUEUE, JSONUtil.toJsonStr(message));
        } catch (RuntimeException e) {
            compensateEnrollment(activityId, user.getId(), e);
            throw e;
        }
        return message.getOrderNo();
    }

    @Override
    public void cancel(long activityId) {
        UserDTO user = UserHolder.getUser();
        enrollmentPersistenceService.cancelEnrollment(user.getId(), activityId);

        try {
            Long removed = stringRedisTemplate.execute(
                    compensateEnrollScript,
                    Arrays.asList(
                            RedisConstants.ENROLL_QUOTA_KEY + activityId,
                            RedisConstants.ENROLL_ORDER_KEY + activityId
                    ),
                    user.getId().toString()
            );
            if (removed == null) {
                log.error("取消报名后 Redis 补偿结果为空，activityId={}, userId={}", activityId, user.getId());
            } else if (removed == 1) {
                log.warn("取消报名，已返还 Redis 名额并移除报名标记，activityId={}, userId={}", activityId, user.getId());
            } else {
                log.warn("取消报名，Redis 报名标记不存在，activityId={}, userId={}", activityId, user.getId());
            }
        } catch (RuntimeException e) {
            log.error("取消报名后 Redis 补偿异常，activityId={}, userId={}", activityId, user.getId(), e);
        }
    }

    private void validateEnrollmentTime(long activityId) {
        String timeVal = stringRedisTemplate.opsForValue()
                .get(RedisConstants.ENROLL_TIME_KEY + activityId);
        if (timeVal == null) {
            throw new IllegalStateException("活动报名时间配置不存在");
        }
        String[] parts = timeVal.split("\\|");
        long start = Long.parseLong(parts[0]);
        long end = Long.parseLong(parts[1]);
        long now = System.currentTimeMillis();
        if (now < start) {
            throw new IllegalStateException("活动尚未开放报名");
        }
        if (now > end) {
            throw new IllegalStateException("活动报名已结束");
        }
    }

    private void initializeEnrollment(long activityId) {
        String quotaKey = RedisConstants.ENROLL_QUOTA_KEY + activityId;
        String timeKey = RedisConstants.ENROLL_TIME_KEY + activityId;
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(quotaKey))
                && Boolean.TRUE.equals(stringRedisTemplate.hasKey(timeKey))) {
            return;
        }

        Activity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw new IllegalStateException("活动不存在");
        }
        if (activity.getStartTime() == null || activity.getEndTime() == null) {
            throw new IllegalStateException("活动报名时间配置不完整");
        }
        long start = activity.getStartTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long end = activity.getEndTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        stringRedisTemplate.opsForValue().setIfAbsent(timeKey, start + "|" + end);

        ActivityQuota activityQuota = activityQuotaMapper.selectOne(
                new LambdaQueryWrapper<ActivityQuota>()
                        .eq(ActivityQuota::getActivityId, activityId)
        );
        if (activityQuota == null) {
            throw new IllegalStateException("活动名额配置不存在");
        }
        if (activityQuota.getQuota() == null || activityQuota.getQuota() < 0) {
            throw new IllegalStateException("活动名额配置不正确");
        }
        stringRedisTemplate.opsForValue().setIfAbsent(quotaKey, activityQuota.getQuota().toString());
    }

    private void compensateEnrollment(long activityId, long userId, RuntimeException original) {
        try {
            Long removed = stringRedisTemplate.execute(
                    compensateEnrollScript,
                    Arrays.asList(
                            RedisConstants.ENROLL_QUOTA_KEY + activityId,
                            RedisConstants.ENROLL_ORDER_KEY + activityId
                    ),
                    Long.toString(userId)
            );
            if (removed == null) {
                original.addSuppressed(new IllegalStateException("MQ 发送失败，Redis 补偿结果为空"));
                log.error("MQ 发送失败，Redis 补偿结果为空，activityId={}, userId={}", activityId, userId);
            } else if (removed == 1) {
                log.warn("MQ 发送失败，已返还报名资格，activityId={}, userId={}", activityId, userId);
            } else {
                log.warn("MQ 发送失败，报名标记不存在，无需返还名额，activityId={}, userId={}", activityId, userId);
            }
        } catch (RuntimeException compensationError) {
            original.addSuppressed(compensationError);
            log.error("MQ 发送失败，Redis 补偿异常，activityId={}, userId={}", activityId, userId, compensationError);
        }
    }
}
