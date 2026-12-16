package com.unigo.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.entity.Activity;
import com.unigo.entity.ActivityQuota;
import com.unigo.mapper.ActivityMapper;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.service.ActivityService;
import com.unigo.utils.CacheClient;
import com.unigo.utils.RedisConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

@Service
public class ActivityServiceImpl implements ActivityService {
    @Resource
    private ActivityMapper activityMapper;
    @Resource
    private CacheClient cacheClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ActivityQuotaMapper activityQuotaMapper;

    @Override
    public Page<Activity> queryPage(long current, long size) {
        return activityMapper.selectPage(new Page<>(current, size), null);
    }

    @Override
    public Activity queryById(long id) {
        return cacheClient.queryWithLogicalExpire(
                RedisConstants.CACHE_ACTIVITY_KEY,
                id,
                Activity.class,
                activityMapper::selectById,
                RedisConstants.CACHE_ACTIVITY_TTL,
                TimeUnit.MINUTES
        );
    }

    @Override
    public long queryRemainingQuota(long id) {
        String value = stringRedisTemplate.opsForValue()
                .get(RedisConstants.ENROLL_QUOTA_KEY + id);
        if (StringUtils.hasText(value)) {
            long quota = Long.parseLong(value);
            if (quota < 0) {
                throw new IllegalStateException("活动名额数据不正确");
            }
            return quota;
        }
        ActivityQuota activityQuota = activityQuotaMapper.selectOne(
                new LambdaQueryWrapper<ActivityQuota>().eq(ActivityQuota::getActivityId, id));
        if (activityQuota == null) {
            throw new IllegalStateException("活动名额配置不存在");
        }
        if (activityQuota.getQuota() == null || activityQuota.getQuota() < 0) {
            throw new IllegalStateException("活动名额配置不正确");
        }
        return activityQuota.getQuota();
    }
}
