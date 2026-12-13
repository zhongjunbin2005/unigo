package com.unigo.service;

import com.unigo.dto.EnrollmentMessage;

public interface EnrollmentPersistenceService {
    void createEnrollment(EnrollmentMessage message);

    boolean hasEnrollment(long userId, long activityId);

    void cancelEnrollment(long userId, long activityId);
}
