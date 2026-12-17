package com.unigo.service;

import com.unigo.config.RabbitMQConfig;
import com.unigo.dto.UserDTO;
import com.unigo.entity.Activity;
import com.unigo.entity.ActivityQuota;
import com.unigo.mapper.ActivityMapper;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.service.EnrollmentPersistenceService;
import com.unigo.service.impl.EnrollmentServiceImpl;
import com.unigo.utils.CacheClient;
import com.unigo.utils.UserHolder;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import com.baomidou.mybatisplus.core.conditions.Wrapper;

import java.time.LocalDateTime;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class EnrollmentServiceImplTest {
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private RedisScript<Long> enrollScript;
    @Mock
    private RedisScript<Long> compensateEnrollScript;
    @Mock
    private RabbitTemplate rabbitTemplate;
    @Mock
    private ActivityMapper activityMapper;
    @Mock
    private ActivityQuotaMapper activityQuotaMapper;
    @Mock
    private EnrollmentPersistenceService enrollmentPersistenceService;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private CacheClient cacheClient;
    @InjectMocks
    private EnrollmentServiceImpl enrollmentService;

    @Before
    public void setUp() {
        UserDTO user = new UserDTO();
        user.setId(1L);
        UserHolder.saveUser(user);
        Activity activity = new Activity();
        activity.setStartTime(LocalDateTime.now().minusDays(1));
        activity.setEndTime(LocalDateTime.now().plusDays(1));
        lenient().doReturn(activity).when(activityMapper).selectById(1L);
        lenient().doReturn(true).when(stringRedisTemplate).hasKey("enroll:quota:1");
        lenient().doReturn(valueOperations).when(stringRedisTemplate).opsForValue();
        lenient().doAnswer(invocation -> {
            Function<Long, String> fallback = invocation.getArgument(3);
            return fallback.apply(invocation.getArgument(1));
        }).when(cacheClient).queryWithLogicalExpire(
                anyString(), anyLong(), eq(String.class), any(), anyLong(), any()
        );
    }

    @After
    public void tearDown() {
        UserHolder.removeUser();
    }

    @Test
    public void shouldSendMessageWhenEnrollSucceeds() {
        doAnswer(invocation -> 0L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString(), anyString());

        String orderNo = enrollmentService.enroll(1L);

        assertEquals(32, orderNo.length());
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.ENROLL_QUEUE), anyString());
        verify(stringRedisTemplate).execute(any(RedisScript.class), anyList(), anyString(), anyString());
        verify(stringRedisTemplate, times(0)).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    public void shouldCompensateRedisWhenCancelSucceeds() {
        doAnswer(invocation -> 1L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString());

        enrollmentService.cancel(1L);

        verify(enrollmentPersistenceService).cancelEnrollment(1L, 1L);
        verify(stringRedisTemplate).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    public void shouldNotCompensateRedisWhenCancelFails() {
        IllegalStateException cancelError = new IllegalStateException("报名记录尚未生成，请稍后再试");
        doThrow(cancelError).when(enrollmentPersistenceService).cancelEnrollment(1L, 1L);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.cancel(1L));

        assertSame(cancelError, thrown);
        verify(stringRedisTemplate, never()).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    public void shouldNotOverwriteExistingQuota() {
        doAnswer(invocation -> 0L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString(), anyString());

        enrollmentService.enroll(1L);

        verify(activityQuotaMapper, never()).selectOne(any(Wrapper.class));
        verify(stringRedisTemplate.opsForValue(), never()).setIfAbsent(anyString(), anyString());
    }

    @Test
    public void shouldInitializeMissingQuotaFromDatabase() {
        doReturn(false).when(stringRedisTemplate).hasKey("enroll:quota:1");
        ActivityQuota quota = new ActivityQuota();
        quota.setQuota(8);
        doReturn(quota).when(activityQuotaMapper).selectOne(any(Wrapper.class));
        doAnswer(invocation -> 0L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString(), anyString());

        enrollmentService.enroll(1L);

        verify(activityQuotaMapper).selectOne(any(Wrapper.class));
        verify(stringRedisTemplate.opsForValue()).setIfAbsent("enroll:quota:1", "8");
    }

    @Test
    public void shouldRejectWhenQuotaConfigurationMissing() {
        doReturn(false).when(stringRedisTemplate).hasKey("enroll:quota:1");

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertEquals("活动名额配置不存在", thrown.getMessage());
    }

    @Test
    public void shouldRejectBeforeEnrollmentStarts() {
        Activity activity = new Activity();
        activity.setStartTime(LocalDateTime.now().plusDays(1));
        activity.setEndTime(LocalDateTime.now().plusDays(2));
        doReturn(activity).when(activityMapper).selectById(1L);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertEquals("活动尚未开放报名", thrown.getMessage());
    }

    @Test
    public void shouldRejectAfterEnrollmentEnds() {
        Activity activity = new Activity();
        activity.setStartTime(LocalDateTime.now().minusDays(2));
        activity.setEndTime(LocalDateTime.now().minusDays(1));
        doReturn(activity).when(activityMapper).selectById(1L);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertEquals("活动报名已结束", thrown.getMessage());
    }

    @Test
    public void shouldRejectWhenActivityMissing() {
        doReturn(null).when(activityMapper).selectById(1L);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertEquals("活动报名时间配置不存在", thrown.getMessage());
    }

    @Test
    public void shouldRejectWhenEnrollmentTimeIncomplete() {
        doReturn(new Activity()).when(activityMapper).selectById(1L);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertEquals("活动报名时间配置不存在", thrown.getMessage());
    }

    @Test
    public void shouldCompensateEnrollmentWhenSendFails() {
        AmqpException sendError = new AmqpException("broker unavailable");
        doAnswer(invocation -> 0L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString(), anyString());
        doAnswer(invocation -> 1L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString());
        doThrow(sendError).when(rabbitTemplate).convertAndSend(anyString(), anyString());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertSame(sendError, thrown);
        verify(stringRedisTemplate).execute(any(RedisScript.class), anyList(), anyString(), anyString());
        verify(stringRedisTemplate).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    public void shouldKeepOriginalErrorWhenCompensationFails() {
        AmqpException sendError = new AmqpException("broker unavailable");
        RedisConnectionFailureException compensationError = new RedisConnectionFailureException("redis unavailable");
        doAnswer(invocation -> 0L).when(stringRedisTemplate)
                .execute(any(RedisScript.class), anyList(), anyString(), anyString());
        doAnswer(invocation -> {
            throw compensationError;
        }).when(stringRedisTemplate).execute(any(RedisScript.class), anyList(), anyString());
        doThrow(sendError).when(rabbitTemplate).convertAndSend(anyString(), anyString());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> enrollmentService.enroll(1L));

        assertSame(sendError, thrown);
        assertEquals(1, thrown.getSuppressed().length);
        assertSame(compensationError, thrown.getSuppressed()[0]);
    }
}
