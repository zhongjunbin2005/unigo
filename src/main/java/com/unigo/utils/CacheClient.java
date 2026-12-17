package com.unigo.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

@Component
public class CacheClient {
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<Long> unlockScript;

    public CacheClient(StringRedisTemplate stringRedisTemplate,
                       @Qualifier("unlockScript") RedisScript<Long> unlockScript) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.unlockScript = unlockScript;
    }

    public void set(String key, Object value, long time, TimeUnit unit) {
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }

    public <R, ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type,
                                          Function<ID, R> dbFallback,
                                          long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String json = stringRedisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toBean(json, type);
        }
        if (json != null) {
            return null;
        }

        R result = dbFallback.apply(id);
        if (result == null) {
            stringRedisTemplate.opsForValue().set(key, "", RedisConstants.CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        setWithJitter(key, result, time, unit);
        return result;
    }

    public <R, ID> R queryWithMutex(String keyPrefix, ID id, Class<R> type,
                                    Function<ID, R> dbFallback,
                                    long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = "lock:" + key;

        for (int attempt = 0; attempt < 50; attempt++) {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(json)) {
                return JSONUtil.toBean(json, type);
            }
            if (json != null) {
                return null;
            }

            String lockValue = tryLock(lockKey);
            if (lockValue == null) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
                continue;
            }

            try {
                String recheckJson = stringRedisTemplate.opsForValue().get(key);
                if (StrUtil.isNotBlank(recheckJson)) {
                    return JSONUtil.toBean(recheckJson, type);
                }
                if (recheckJson != null) {
                    return null;
                }

                R result = dbFallback.apply(id);
                if (result == null) {
                    stringRedisTemplate.opsForValue().set(key, "", RedisConstants.CACHE_NULL_TTL, TimeUnit.MINUTES);
                } else {
                    setWithJitter(key, result, time, unit);
                }
                return result;
            } finally {
                unlock(lockKey, lockValue);
            }
        }
        throw new IllegalStateException("查询繁忙，请稍后重试");
    }

    public void setWithLogicalExpire(String key, Object value, long time, TimeUnit unit) {
        RedisData redisData = new RedisData(value, LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    public <R, ID> R queryWithLogicalExpire(String keyPrefix, ID id, Class<R> type,
                                            Function<ID, R> dbFallback,
                                            long time, TimeUnit unit) {
        String key = keyPrefix + id;
        String lockKey = "lock:" + key;

        for (int attempt = 0; attempt < 50; attempt++) {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(json)) {
                RedisData redisData = JSONUtil.toBean(json, RedisData.class);
                R result = convertData(redisData.getData(), type);
                if (redisData.getExpireTime().isAfter(LocalDateTime.now())) {
                    return result;
                }

                String lockValue = tryLock(lockKey);
                if (lockValue != null) {
                    CACHE_REBUILD_EXECUTOR.submit(() -> {
                        try {
                            R latest = dbFallback.apply(id);
                            if (latest != null) {
                                setWithLogicalExpire(key, latest, time, unit);
                            }
                        } finally {
                            unlock(lockKey, lockValue);
                        }
                    });
                }
                return result;
            }
            if (json != null) {
                return null;
            }

            String lockValue = tryLock(lockKey);
            if (lockValue == null) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
                continue;
            }

            try {
                String recheckJson = stringRedisTemplate.opsForValue().get(key);
                if (StrUtil.isNotBlank(recheckJson)) {
                    RedisData redisData = JSONUtil.toBean(recheckJson, RedisData.class);
                    return convertData(redisData.getData(), type);
                }
                if (recheckJson != null) {
                    return null;
                }
                R result = dbFallback.apply(id);
                if (result == null) {
                    stringRedisTemplate.opsForValue().set(key, "", RedisConstants.CACHE_NULL_TTL, TimeUnit.MINUTES);
                } else {
                    setWithLogicalExpire(key, result, time, unit);
                }
                return result;
            } finally {
                unlock(lockKey, lockValue);
            }
        }
        throw new IllegalStateException("查询繁忙，请稍后重试");
    }

    @SuppressWarnings("unchecked")
    private <R> R convertData(Object data, Class<R> type) {
        if (type == String.class) {
            return (R) data;
        }
        return JSONUtil.toBean(JSONUtil.toJsonStr(data), type);
    }

    private void setWithJitter(String key, Object value, long time, TimeUnit unit) {
        long jitterSeconds = ThreadLocalRandom.current().nextLong(301);
        stringRedisTemplate.opsForValue().set(
                key,
                JSONUtil.toJsonStr(value),
                unit.toSeconds(time) + jitterSeconds,
                TimeUnit.SECONDS
        );
    }

    private String tryLock(String key) {
        String lockValue = UUID.randomUUID().toString();
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(
                key, lockValue, RedisConstants.CACHE_LOCK_TTL, TimeUnit.SECONDS
        );
        return Boolean.TRUE.equals(locked) ? lockValue : null;
    }

    private void unlock(String key, String lockValue) {
        stringRedisTemplate.execute(unlockScript, Collections.singletonList(key), lockValue);
    }
}
