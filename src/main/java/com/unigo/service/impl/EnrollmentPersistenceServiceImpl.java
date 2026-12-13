package com.unigo.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.unigo.dto.EnrollmentMessage;
import com.unigo.entity.ActivityQuota;
import com.unigo.entity.EnrollRecord;
import com.unigo.mapper.ActivityQuotaMapper;
import com.unigo.mapper.EnrollRecordMapper;
import com.unigo.service.EnrollmentPersistenceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

@Service
public class EnrollmentPersistenceServiceImpl implements EnrollmentPersistenceService {
    @Resource
    private ActivityQuotaMapper activityQuotaMapper;
    @Resource
    private EnrollRecordMapper enrollRecordMapper;

    @Override
    @Transactional
    public void createEnrollment(EnrollmentMessage message) {
        Integer count = enrollRecordMapper.selectCount(new LambdaQueryWrapper<EnrollRecord>()
                .eq(EnrollRecord::getUserId, message.getUserId())
                .eq(EnrollRecord::getActivityId, message.getActivityId())
                .eq(EnrollRecord::getStatus, 1));
        if (count > 0) {
            return;
        }

        int rows = activityQuotaMapper.update(null, new LambdaUpdateWrapper<ActivityQuota>()
                .eq(ActivityQuota::getActivityId, message.getActivityId())
                .gt(ActivityQuota::getQuota, 0)
                .setSql("quota = quota - 1, version = version + 1"));
        if (rows == 0) {
            throw new IllegalStateException("数据库名额不足");
        }

        EnrollRecord record = new EnrollRecord();
        record.setUserId(message.getUserId());
        record.setActivityId(message.getActivityId());
        record.setOrderNo(message.getOrderNo());
        record.setStatus(1);
        enrollRecordMapper.insert(record);
    }

    @Override
    public boolean hasEnrollment(long userId, long activityId) {
        Integer count = enrollRecordMapper.selectCount(new LambdaQueryWrapper<EnrollRecord>()
                .eq(EnrollRecord::getUserId, userId)
                .eq(EnrollRecord::getActivityId, activityId)
                .eq(EnrollRecord::getStatus, 1));
        return count > 0;
    }

    @Override
    @Transactional
    public void cancelEnrollment(long userId, long activityId) {
        EnrollRecord record = enrollRecordMapper.selectOne(new LambdaQueryWrapper<EnrollRecord>()
                .eq(EnrollRecord::getUserId, userId)
                .eq(EnrollRecord::getActivityId, activityId)
                .last("limit 1"));
        if (record == null) {
            throw new IllegalStateException("报名记录尚未生成，请稍后再试");
        }
        if (record.getStatus() != null && record.getStatus() == 2) {
            throw new IllegalStateException("报名已取消");
        }
        if (record.getStatus() == null || record.getStatus() != 1) {
            throw new IllegalStateException("报名状态不正确");
        }

        int rows = enrollRecordMapper.update(null, new LambdaUpdateWrapper<EnrollRecord>()
                .eq(EnrollRecord::getId, record.getId())
                .eq(EnrollRecord::getStatus, 1)
                .set(EnrollRecord::getStatus, 2));
        if (rows == 0) {
            throw new IllegalStateException("报名状态已变化，请重试");
        }

        int quotaRows = activityQuotaMapper.update(null, new LambdaUpdateWrapper<ActivityQuota>()
                .eq(ActivityQuota::getActivityId, activityId)
                .setSql("quota = quota + 1, version = version + 1"));
        if (quotaRows == 0) {
            throw new IllegalStateException("活动名额配置不存在");
        }
    }
}
