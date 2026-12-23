-- Notes a sign of life. By the clock of Redis, because the clocks of our servers can differ.
-- KEYS: the connections of one person, each with the moment until which it counts.
-- ARGV: this connection, how long it counts in ms. Returns 1 when the person was away until now.
local time = redis.call('time')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
redis.call('zremrangebyscore', KEYS[1], '-inf', now)
local others = redis.call('zcard', KEYS[1])
redis.call('zadd', KEYS[1], now + ARGV[2], ARGV[1])
redis.call('pexpire', KEYS[1], ARGV[2])
return others == 0 and 1 or 0
