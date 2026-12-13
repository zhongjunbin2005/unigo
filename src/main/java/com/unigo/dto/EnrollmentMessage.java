package com.unigo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EnrollmentMessage {
    private Long userId;
    private Long activityId;
    private String orderNo;
}
