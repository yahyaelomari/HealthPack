-- Holds a slot for one login. In one script, so two logins asking at once can't both get it.
-- KEYS: the slot, and the note of which slot this login holds. ARGV: the login, how long in ms.
-- Returns the milliseconds left, or 0 when somebody else holds the slot.
local owner = redis.call('get', KEYS[1])
if owner == ARGV[1] then
  return redis.call('pttl', KEYS[1]) -- asking again doesn't make it longer
end
if owner then
  return 0
end
-- One slot at a time: choosing another gives the first one back.
local previous = redis.call('get', KEYS[2])
if previous and redis.call('get', previous) == ARGV[1] then
  redis.call('del', previous)
end
redis.call('set', KEYS[1], ARGV[1], 'PX', ARGV[2])
redis.call('set', KEYS[2], KEYS[1], 'PX', ARGV[2])
return tonumber(ARGV[2])
