package com.unigo.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.dto.EnrollmentStatusDTO;
import com.unigo.entity.EnrollRecord;
import com.unigo.mapper.EnrollRecordMapper;
import com.unigo.service.EnrollmentQueryService;
import com.unigo.utils.RedisConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

@Service
public class EnrollmentQueryServiceImpl implements EnrollmentQueryService {
    @Resource
    private EnrollRecordMapper enrollRecordMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Page<EnrollRecord> queryMine(long userId, long current, long size, Integer status) {
        if (status != null && status != 1 && status != 2) {
            throw new IllegalArgumentException("报名状态不正确");
        }

        LambdaQueryWrapper<EnrollRecord> wrapper = new LambdaQueryWrapper<EnrollRecord>()
                .eq(EnrollRecord::getUserId, userId)
                .eq(status != null, EnrollRecord::getStatus, status)
                .orderByDesc(EnrollRecord::getCreateTime)
                .orderByDesc(EnrollRecord::getId);
        return enrollRecordMapper.selectPage(new Page<>(current, size), wrapper);
    }

    @Override
    public EnrollmentStatusDTO queryStatus(long userId, long activityId) {
        EnrollRecord record = enrollRecordMapper.selectOne(new LambdaQueryWrapper<EnrollRecord>()
                .eq(EnrollRecord::getUserId, userId)
                .eq(EnrollRecord::getActivityId, activityId)
                .orderByDesc(EnrollRecord::getId)
                .last("limit 1"));
        if (record != null) {
            if (Integer.valueOf(1).equals(record.getStatus())) {
                return new EnrollmentStatusDTO("ENROLLED", "报名成功");
            }
            if (Integer.valueOf(2).equals(record.getStatus())) {
                return new EnrollmentStatusDTO("CANCELLED", "已取消报名");
            }
            throw new IllegalStateException("报名记录状态异常");
        }

        Boolean reserved = stringRedisTemplate.opsForSet().isMember(
                RedisConstants.ENROLL_ORDER_KEY + activityId, Long.toString(userId));
        if (Boolean.TRUE.equals(reserved)) {
            return new EnrollmentStatusDTO("PROCESSING", "报名处理中");
        }
        return new EnrollmentStatusDTO("NOT_ENROLLED", "未报名");
    }
}
