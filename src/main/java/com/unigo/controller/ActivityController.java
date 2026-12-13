package com.unigo.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.dto.Result;
import com.unigo.entity.Activity;
import com.unigo.service.ActivityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/activity")
public class ActivityController {
    @Resource
    private ActivityService activityService;

    @GetMapping("/list")
    public Result queryList(@RequestParam(value = "current", defaultValue = "1") long current,
                            @RequestParam(value = "size", defaultValue = "10") long size) {
        if (current < 1) {
            current = 1;
        }
        if (size < 1 || size > 50) {
            size = 10;
        }
        Page<Activity> page = activityService.queryPage(current, size);
        return Result.ok(page.getRecords(), page.getTotal());
    }

    @GetMapping("/{id}/quota")
    public Result queryRemainingQuota(@PathVariable("id") long id) {
        return Result.ok(activityService.queryRemainingQuota(id));
    }

    @GetMapping("/{id}")
    public Result queryById(@PathVariable("id") long id) {
        Activity activity = activityService.queryById(id);
        if (activity == null) {
            return Result.fail("活动不存在");
        }
        return Result.ok(activity);
    }
}
