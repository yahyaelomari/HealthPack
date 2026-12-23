-- Gives a slot back, but only if this login still holds it: the hold may have run out and be someone else's now.
if redis.call('get', KEYS[1]) == ARGV[1] then
  return redis.call('del', KEYS[1], KEYS[2])
end
return 0
