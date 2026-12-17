package com.unigo.service;

import com.unigo.entity.ActivityQuota;
import com.unigo.mapper.ActivityMapper;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.service.impl.ActivityServiceImpl;
import com.unigo.utils.CacheClient;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class ActivityServiceImplTest {
    @Mock
    private ActivityMapper activityMapper;
    @Mock
    private CacheClient cacheClient;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ActivityQuotaMapper activityQuotaMapper;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @InjectMocks
    private ActivityServiceImpl activityService;

    @Before
    public void setUp() {
        doReturn(valueOperations).when(stringRedisTemplate).opsForValue();
    }

    @Test
    public void shouldReturnRedisQuotaIncludingZero() {
        doReturn("0").when(valueOperations).get("enroll:quota:1");

        assertEquals(0L, activityService.queryRemainingQuota(1L));

        verify(activityQuotaMapper, never()).selectById(1L);
    }

    @Test
    public void shouldFallbackToDatabaseWhenRedisQuotaMissing() {
        ActivityQuota quota = new ActivityQuota();
        quota.setQuota(8);
        doReturn(quota).when(activityQuotaMapper).selectOne(any());

        assertEquals(8L, activityService.queryRemainingQuota(1L));

        verify(stringRedisTemplate, never()).hasKey("enroll:quota:1");
    }

    @Test
    public void shouldRejectWhenQuotaConfigurationMissing() {
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> activityService.queryRemainingQuota(1L));

        assertEquals("活动名额配置不存在", thrown.getMessage());
    }

    @Test
    public void shouldRejectNegativeRedisQuota() {
        doReturn("-1").when(valueOperations).get("enroll:quota:1");

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> activityService.queryRemainingQuota(1L));

        assertEquals("活动名额数据不正确", thrown.getMessage());
    }
}
