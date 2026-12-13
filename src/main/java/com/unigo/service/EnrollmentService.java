package com.unigo.service;

public interface EnrollmentService {
    String enroll(long activityId);

    void cancel(long activityId);
}
