-- Counts what one person sent in the last while. In one script, so two copies of the service can't both take the last place.
-- KEYS: the times of what was sent. ARGV: how many are allowed, in how many ms. Returns 1 when one more is fine.
local time = redis.call('time')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
redis.call('zremrangebyscore', KEYS[1], '-inf', now - ARGV[2])
if redis.call('zcard', KEYS[1]) >= tonumber(ARGV[1]) then
  return 0
end
redis.call('zadd', KEYS[1], now, time[1] .. '.' .. time[2])
redis.call('pexpire', KEYS[1], ARGV[2])
return 1
