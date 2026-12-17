package com.unigo.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.unigo.entity.Activity;
import com.unigo.entity.ActivityQuota;
import com.unigo.mapper.ActivityMapper;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.utils.CacheClient;
import com.unigo.utils.RedisConstants;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class ActivityWarmUpRunner implements ApplicationRunner {
    @Resource
    private ActivityMapper activityMapper;
    @Resource
    private ActivityQuotaMapper activityQuotaMapper;
    @Resource
    private CacheClient cacheClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void run(ApplicationArguments args) {
        List<Activity> activities = activityMapper.selectList(null);
        if (activities == null) {
            return;
        }
        for (Activity activity : activities) {
            Long id = activity.getId();
            if (id == null || activity.getStartTime() == null || activity.getEndTime() == null) {
                continue;
            }
            String timeValue = toMillis(activity.getStartTime()) + "|" + toMillis(activity.getEndTime());
            cacheClient.setWithLogicalExpire(
                    RedisConstants.ENROLL_TIME_KEY + id,
                    timeValue,
                    RedisConstants.CACHE_ACTIVITY_TTL,
                    TimeUnit.MINUTES
            );

            ActivityQuota quota = activityQuotaMapper.selectOne(
                    new LambdaQueryWrapper<ActivityQuota>().eq(ActivityQuota::getActivityId, id)
            );
            if (quota != null && quota.getQuota() != null && quota.getQuota() >= 0) {
                stringRedisTemplate.opsForValue().setIfAbsent(
                        RedisConstants.ENROLL_QUOTA_KEY + id,
                        quota.getQuota().toString()
                );
            }
        }
    }

    public static long toMillis(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
