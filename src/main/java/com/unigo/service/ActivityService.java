package com.unigo.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.entity.Activity;

public interface ActivityService {
    Page<Activity> queryPage(long current, long size);

    Activity queryById(long id);

    long queryRemainingQuota(long id);
}
