package com.unigo.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.unigo.dto.EnrollmentStatusDTO;
import com.unigo.entity.EnrollRecord;
import com.unigo.mapper.EnrollRecordMapper;
import com.unigo.service.impl.EnrollmentQueryServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class EnrollmentQueryServiceImplTest {
    @BeforeClass
    public static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, EnrollRecord.class);
    }

    @Mock
    private EnrollRecordMapper enrollRecordMapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private SetOperations<String, String> setOperations;
    @InjectMocks
    private EnrollmentQueryServiceImpl enrollmentQueryService;

    @Test
    public void shouldReturnEnrolledWhenDatabaseRecordExists() {
        EnrollRecord record = new EnrollRecord();
        record.setStatus(1);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));

        EnrollmentStatusDTO result = enrollmentQueryService.queryStatus(1L, 2L);

        assertEquals("ENROLLED", result.getStatus());
        verify(stringRedisTemplate, never()).opsForSet();
    }

    @Test
    public void shouldReturnCancelledWhenDatabaseRecordCancelled() {
        EnrollRecord record = new EnrollRecord();
        record.setStatus(2);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));

        EnrollmentStatusDTO result = enrollmentQueryService.queryStatus(1L, 2L);

        assertEquals("CANCELLED", result.getStatus());
        verify(stringRedisTemplate, never()).opsForSet();
    }

    @Test
    public void shouldReturnProcessingWhenRedisReservationExists() {
        doReturn(null).when(enrollRecordMapper).selectOne(any(Wrapper.class));
        doReturn(setOperations).when(stringRedisTemplate).opsForSet();
        doReturn(true).when(setOperations).isMember("enroll:order:2", "1");

        EnrollmentStatusDTO result = enrollmentQueryService.queryStatus(1L, 2L);

        assertEquals("PROCESSING", result.getStatus());
    }

    @Test
    public void shouldReturnNotEnrolledWhenNoRecordOrReservationExists() {
        doReturn(null).when(enrollRecordMapper).selectOne(any(Wrapper.class));
        doReturn(setOperations).when(stringRedisTemplate).opsForSet();
        doReturn(false).when(setOperations).isMember("enroll:order:2", "1");

        EnrollmentStatusDTO result = enrollmentQueryService.queryStatus(1L, 2L);

        assertEquals("NOT_ENROLLED", result.getStatus());
    }

    @Test
    public void shouldRejectUnknownDatabaseStatus() {
        EnrollRecord record = new EnrollRecord();
        record.setStatus(3);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> enrollmentQueryService.queryStatus(1L, 2L));

        assertEquals("报名记录状态异常", thrown.getMessage());
    }
}
