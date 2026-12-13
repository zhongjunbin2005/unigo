package com.unigo.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.dto.EnrollmentStatusDTO;
import com.unigo.entity.EnrollRecord;

public interface EnrollmentQueryService {
    Page<EnrollRecord> queryMine(long userId, long current, long size, Integer status);

    EnrollmentStatusDTO queryStatus(long userId, long activityId);
}
