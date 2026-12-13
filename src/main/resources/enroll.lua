local userId = ARGV[1]
local activityId = ARGV[2]

local quotaKey = 'enroll:quota:' .. activityId
local orderKey = 'enroll:order:' .. activityId

local quota = tonumber(redis.call('get', quotaKey))
if quota == nil then
    return 4
end

if quota <= 0 then
    return 1
end

if redis.call('sismember', orderKey, userId) == 1 then
    return 2
end

redis.call('decr', quotaKey)
redis.call('sadd', orderKey, userId)
return 0
