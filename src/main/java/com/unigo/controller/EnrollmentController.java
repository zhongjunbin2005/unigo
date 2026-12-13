package com.unigo.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.unigo.dto.Result;
import com.unigo.dto.UserDTO;
import com.unigo.entity.EnrollRecord;
import com.unigo.service.EnrollmentQueryService;
import com.unigo.service.EnrollmentService;
import com.unigo.utils.UserHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/enroll")
public class EnrollmentController {
    @Resource
    private EnrollmentService enrollmentService;
    @Resource
    private EnrollmentQueryService enrollmentQueryService;

    @GetMapping("/list")
    public Result queryMine(@RequestParam(value = "current", defaultValue = "1") long current,
                            @RequestParam(value = "size", defaultValue = "10") long size,
                            @RequestParam(value = "status", required = false) Integer status) {
        if (current < 1) {
            current = 1;
        }
        if (size < 1 || size > 50) {
            size = 10;
        }
        if (status != null && status != 1 && status != 2) {
            return Result.fail("报名状态不正确");
        }

        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }

        Page<EnrollRecord> page = enrollmentQueryService.queryMine(user.getId(), current, size, status);
        return Result.ok(page.getRecords(), page.getTotal());
    }

    @GetMapping("/{activityId}/status")
    public Result queryStatus(@PathVariable("activityId") long activityId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        return Result.ok(enrollmentQueryService.queryStatus(user.getId(), activityId));
    }

    @PostMapping("/{activityId}")
    public Result enroll(@PathVariable("activityId") long activityId) {
        return Result.ok(enrollmentService.enroll(activityId));
    }

    @DeleteMapping("/{activityId}")
    public Result cancel(@PathVariable("activityId") long activityId) {
        enrollmentService.cancel(activityId);
        return Result.ok();
    }
}
