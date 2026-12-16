package com.unigo.utils;

public class RedisConstants {
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 120L;
    public static final String CACHE_ACTIVITY_KEY = "cache:activity:";
    public static final Long CACHE_ACTIVITY_TTL = 30L;
    public static final Long CACHE_NULL_TTL = 2L;
    public static final Long CACHE_LOCK_TTL = 10L;
    public static final String ENROLL_QUOTA_KEY = "enroll:quota:";
    public static final String ENROLL_ORDER_KEY = "enroll:order:";
    public static final String ENROLL_TIME_KEY = "enroll:time:";
}
