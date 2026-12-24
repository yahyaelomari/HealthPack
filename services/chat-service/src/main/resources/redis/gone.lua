-- Forgets one connection. KEYS: the connections of one person. ARGV: this connection.
-- Returns 1 when the person has no other one.
local time = redis.call('time')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
redis.call('zrem', KEYS[1], ARGV[1])
return redis.call('zcount', KEYS[1], '(' .. now, '+inf') == 0 and 1 or 0
