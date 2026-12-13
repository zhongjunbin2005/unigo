local userId = ARGV[1]
local removed = redis.call('srem', KEYS[2], userId)
if removed == 1 then
    redis.call('incr', KEYS[1])
end
return removed
