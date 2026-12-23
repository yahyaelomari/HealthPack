-- Who is connected. KEYS: the connections of each person. Returns a 1 or a 0 for each, as one text.
local time = redis.call('time')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
local answer = {}
for i, key in ipairs(KEYS) do
  answer[i] = redis.call('zcount', key, '(' .. now, '+inf') > 0 and '1' or '0'
end
return table.concat(answer)
