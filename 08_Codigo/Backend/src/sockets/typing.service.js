const { pubClient } = require('../config/redis');

const KEY_PREFIX = 'pulsechat:typing:';
const TYPING_TTL_MS = 8000;
const REDIS_KEY_TTL_MS = 30000;
const SWEEP_INTERVAL_MS = 2000;

const START_SCRIPT = `
local key = KEYS[1]
local deviceId = ARGV[1]
local now = tonumber(ARGV[2])
local expiresAt = tonumber(ARGV[3])

local removed = redis.call('ZREMRANGEBYSCORE', key, '-inf', now)
local activeBefore = redis.call('ZCARD', key)

redis.call('ZADD', key, expiresAt, deviceId)
redis.call('PEXPIRE', key, ${REDIS_KEY_TTL_MS})

return {activeBefore, removed}
`;

const STOP_SCRIPT = `
local key = KEYS[1]
local deviceId = ARGV[1]

local removed = redis.call('ZREM', key, deviceId)
local remaining = redis.call('ZCARD', key)

if remaining == 0 then
    redis.call('DEL', key)
end

if removed == 1 and remaining == 0 then
    return 1
end

return 0
`;

const SWEEP_SCRIPT = `
local key = KEYS[1]
local now = tonumber(ARGV[1])

local removed = redis.call('ZREMRANGEBYSCORE', key, '-inf', now)
local remaining = redis.call('ZCARD', key)

if removed > 0 and remaining == 0 then
    redis.call('DEL', key)
    return 1
end

return 0
`;

function getTypingKey(roomId, userId) {
  return `${KEY_PREFIX}${roomId}:${userId}`;
}

async function startTyping(io, roomId, userId, socketId) {
  const now = Date.now();

  const [activeBefore, expiredCount] = await pubClient.eval(START_SCRIPT, {
    keys: [getTypingKey(roomId, userId)],
    arguments: [
      socketId,
      String(now),
      String(now + TYPING_TTL_MS),
    ],
  });

  if (Number(expiredCount) > 0 && Number(activeBefore) === 0) {
    io.to(roomId).except(`user:${userId}`).emit('stop_typing', {
      roomId,
      userId,
    });
  }

  if (Number(activeBefore) === 0) {
    io.to(roomId).except(`user:${userId}`).emit('typing', {
      roomId,
      userId,
    });
  }
}

async function stopTyping(io, roomId, userId, socketId) {
  const becameInactive = await pubClient.eval(STOP_SCRIPT, {
    keys: [getTypingKey(roomId, userId)],
    arguments: [socketId],
  });

  if (Number(becameInactive) === 1) {
    io.to(roomId).except(`user:${userId}`).emit('stop_typing', {
      roomId,
      userId,
    });
  }
}

let sweepTimer = null;
let sweepRunning = false;

async function sweepExpiredTyping(io) {
  if (sweepRunning || !pubClient.isReady) {
    return;
  }

  sweepRunning = true;

  try {
    for await (const result of pubClient.scanIterator({
      MATCH: `${KEY_PREFIX}*`,
      COUNT: 100,
    })) {
      const keys = Array.isArray(result)
        ? result
        : Array.isArray(result?.keys)
          ? result.keys
          : [result];

      for (const key of keys) {
        if (typeof key !== 'string') {
          continue;
        }

        const becameInactive = await pubClient.eval(SWEEP_SCRIPT, {
          keys: [key],
          arguments: [String(Date.now())],
        });

        if (Number(becameInactive) === 1) {
          const parts = key.slice(KEY_PREFIX.length).split(':');

          if (parts.length === 2) {
            const [roomId, userId] = parts;

            io.to(roomId).except(`user:${userId}`).emit('stop_typing', {
              roomId,
              userId,
            });
          }
        }
      }
    }
  } catch (error) {
    console.error('Erro ao limpar estados de escrita:', error.message);
  } finally {
    sweepRunning = false;
  }
}

function startTypingSweeper(io) {
  if (sweepTimer) {
    return;
  }

  sweepTimer = setInterval(() => {
    sweepExpiredTyping(io);
  }, SWEEP_INTERVAL_MS);

  sweepTimer.unref();
}

async function stopTypingSweeper() {
  if (sweepTimer) {
    clearInterval(sweepTimer);
    sweepTimer = null;
  }

  while (sweepRunning) {
    await new Promise(resolve => setTimeout(resolve, 25));
  }
}

module.exports = {
  startTyping,
  stopTyping,
  startTypingSweeper,
  stopTypingSweeper,
};
