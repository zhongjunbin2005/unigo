package com.unigo.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.unigo.entity.ActivityQuota;
import com.unigo.entity.EnrollRecord;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.mapper.EnrollRecordMapper;
import com.unigo.service.impl.EnrollmentPersistenceServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class EnrollmentPersistenceServiceImplTest {
    @BeforeClass
    public static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, EnrollRecord.class);
        TableInfoHelper.initTableInfo(assistant, ActivityQuota.class);
    }

    @Mock
    private ActivityQuotaMapper activityQuotaMapper;
    @Mock
    private EnrollRecordMapper enrollRecordMapper;
    @InjectMocks
    private EnrollmentPersistenceServiceImpl enrollmentPersistenceService;

    @Test
    public void shouldCancelEnrollmentAndReturnDatabaseQuota() {
        EnrollRecord record = new EnrollRecord();
        record.setId(10L);
        record.setUserId(1L);
        record.setActivityId(2L);
        record.setStatus(1);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));
        doReturn(1).when(enrollRecordMapper).update(any(), any(Wrapper.class));
        doReturn(1).when(activityQuotaMapper).update(any(), any(Wrapper.class));

        enrollmentPersistenceService.cancelEnrollment(1L, 2L);

        verify(enrollRecordMapper).update(any(), any(Wrapper.class));
        verify(activityQuotaMapper).update(any(), any(Wrapper.class));
    }

    @Test
    public void shouldRejectCancellationBeforeRecordCreated() {
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> enrollmentPersistenceService.cancelEnrollment(1L, 2L));

        assertEquals("报名记录尚未生成，请稍后再试", thrown.getMessage());
        verify(activityQuotaMapper, never()).update(any(), any(Wrapper.class));
    }

    @Test
    public void shouldRejectRepeatedCancellation() {
        EnrollRecord record = new EnrollRecord();
        record.setStatus(2);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> enrollmentPersistenceService.cancelEnrollment(1L, 2L));

        assertEquals("报名已取消", thrown.getMessage());
        verify(activityQuotaMapper, never()).update(any(), any(Wrapper.class));
    }

    @Test
    public void shouldRollbackWhenDatabaseQuotaMissing() {
        EnrollRecord record = new EnrollRecord();
        record.setId(10L);
        record.setStatus(1);
        doReturn(record).when(enrollRecordMapper).selectOne(any(Wrapper.class));
        doReturn(1).when(enrollRecordMapper).update(any(), any(Wrapper.class));
        doReturn(0).when(activityQuotaMapper).update(any(), any(Wrapper.class));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> enrollmentPersistenceService.cancelEnrollment(1L, 2L));

        assertEquals("活动名额配置不存在", thrown.getMessage());
    }
}
