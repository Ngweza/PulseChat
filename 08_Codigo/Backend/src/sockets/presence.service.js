const { pubClient } = require('../config/redis');
const messages = require('../repositories/message.repositories');

const KEY_PREFIX = 'pulsechat:presence:sessions:';
const LAST_SEEN_PREFIX = 'pulsechat:presence:last_seen:';

const SESSION_TTL_MS = 15000;
const HEARTBEAT_INTERVAL_MS = 5000;
const SWEEP_INTERVAL_MS = 3000;
const LAST_SEEN_TTL_SECONDS = 7776000;

const ADD_SESSION_SCRIPT = `
local key = KEYS[1]
local lastSeenKey = KEYS[2]
local socketId = ARGV[1]
local now = tonumber(ARGV[2])
local expiresAt = tonumber(ARGV[3])

local removed = redis.call('ZREMRANGEBYSCORE', key, '-inf', now)
local activeBefore = redis.call('ZCARD', key)

if removed > 0 and activeBefore == 0 then
  redis.call('SET', lastSeenKey, ARGV[2], 'EX', ${LAST_SEEN_TTL_SECONDS})
end

redis.call('ZADD', key, expiresAt, socketId)
-- A limpeza das sessões é responsabilidade do sweeper.

return {activeBefore, removed}
`;

const REMOVE_SESSION_SCRIPT = `
local key = KEYS[1]
local lastSeenKey = KEYS[2]
local socketId = ARGV[1]
local now = ARGV[2]

local removed = redis.call('ZREM', key, socketId)
local remaining = redis.call('ZCARD', key)

if removed == 1 and remaining == 0 then
  redis.call('DEL', key)
  redis.call('SET', lastSeenKey, now, 'EX', ${LAST_SEEN_TTL_SECONDS})
  return 1
end

return 0
`;

const SWEEP_SCRIPT = `
local key = KEYS[1]
local lastSeenKey = KEYS[2]
local now = tonumber(ARGV[1])

local removed = redis.call('ZREMRANGEBYSCORE', key, '-inf', now)
local remaining = redis.call('ZCARD', key)

if removed > 0 and remaining == 0 then
  redis.call('DEL', key)
  redis.call('SET', lastSeenKey, ARGV[2], 'EX', ${LAST_SEEN_TTL_SECONDS})
  return 1
end

return 0
`;

const localSessions = new Map();

let sweepTimer = null;
let heartbeatTimer = null;
let sweepRunning = false;
let heartbeatRunning = false;

function getSessionKey(userId) {
  return `${KEY_PREFIX}${userId}`;
}

function getLastSeenKey(userId) {
  return `${LAST_SEEN_PREFIX}${userId}`;
}

function toISODate(timestamp) {
  const value = Number(timestamp);
  return Number.isFinite(value) && value > 0
    ? new Date(value).toISOString()
    : null;
}

async function notifyRoomMembers(io, userId, rooms, status, lastSeen = null) {
  if (!rooms.length) return;

  io.to(rooms).except(`user:${userId}`).emit('presence_update', {
    userId,
    status,
    lastSeen,
  });
}

async function addOrRefreshSession(io, userId, socketId, roomIds) {
  const now = Date.now();

  const result = await pubClient.eval(ADD_SESSION_SCRIPT, {
    keys: [
      getSessionKey(userId),
      getLastSeenKey(userId),
    ],
    arguments: [
      socketId,
      String(now),
      String(now + SESSION_TTL_MS),
    ],
  });

  const activeBefore = Number(result[0]);
  const expiredCount = Number(result[1]);

  if (expiredCount > 0 && activeBefore === 0) {
    await notifyRoomMembers(
      io,
      userId,
      roomIds,
      'offline',
      toISODate(now)
    );
  }

  if (activeBefore === 0) {
    await notifyRoomMembers(io, userId, roomIds, 'online');
  }
}

async function registerSession(io, userId, socketId, roomIds) {
  localSessions.set(socketId, {
    userId,
    roomIds: [...roomIds],
  });

  await addOrRefreshSession(io, userId, socketId, roomIds);
}

async function addRoomToSession(io, userId, socketId, roomId) {
  const session = localSessions.get(socketId);

  if (!session || session.roomIds.includes(roomId)) return;

  session.roomIds.push(roomId);

  await notifyRoomMembers(io, userId, [roomId], 'online');
}

async function unregisterSession(io, userId, socketId) {
  const session = localSessions.get(socketId);
  localSessions.delete(socketId);

  const now = Date.now();

  const becameOffline = await pubClient.eval(REMOVE_SESSION_SCRIPT, {
    keys: [
      getSessionKey(userId),
      getLastSeenKey(userId),
    ],
    arguments: [
      socketId,
      String(now),
    ],
  });

  if (Number(becameOffline) === 1) {
    const roomIds = session?.roomIds || await messages.getUserRooms(userId);

    await notifyRoomMembers(
      io,
      userId,
      roomIds,
      'offline',
      toISODate(now)
    );
  }
}

async function refreshLocalSessions(io) {
  if (!pubClient.isReady || heartbeatRunning) return;

  heartbeatRunning = true;

  try {
    for (const [socketId, session] of localSessions) {
      try {
        await addOrRefreshSession(
          io,
          session.userId,
          socketId,
          session.roomIds
        );
      } catch (error) {
        console.error(
          'Erro ao renovar sessão de presença:',
          error.message
        );
      }
    }
  } finally {
    heartbeatRunning = false;
  }
}

async function sweepExpiredSessions(io) {
  if (sweepRunning || !pubClient.isReady) return;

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
        if (typeof key !== 'string') continue;

        const userId = key.slice(KEY_PREFIX.length);
        const now = Date.now();

        const becameOffline = await pubClient.eval(SWEEP_SCRIPT, {
          keys: [
            key,
            getLastSeenKey(userId),
          ],
          arguments: [
            String(now),
            String(now),
          ],
        });

        if (Number(becameOffline) === 1) {
          const roomIds = await messages.getUserRooms(userId);

          await notifyRoomMembers(
            io,
            userId,
            roomIds,
            'offline',
            toISODate(now)
          );
        }
      }
    }
  } catch (error) {
    console.error(
      'Erro ao limpar sessões de presença:',
      error.message
    );
  } finally {
    sweepRunning = false;
  }
}

async function getPresence(userId) {
  const now = Date.now();

  const result = await pubClient.eval(`
    local count = redis.call('ZCOUNT', KEYS[1], '(' .. ARGV[1], '+inf')
    local lastSeen = redis.call('GET', KEYS[2])
    return {count, lastSeen or ''}
  `, {
    keys: [
      getSessionKey(userId),
      getLastSeenKey(userId),
    ],
    arguments: [String(now)],
  });

  const isOnline = Number(result[0]) > 0;

  return {
    userId,
    status: isOnline ? 'online' : 'offline',
    lastSeen: isOnline ? null : toISODate(result[1]),
  };
}

function startPresenceSweeper(io) {
  if (sweepTimer) return;

  heartbeatTimer = setInterval(() => {
    refreshLocalSessions(io);
  }, HEARTBEAT_INTERVAL_MS);

  sweepTimer = setInterval(() => {
    sweepExpiredSessions(io);
  }, SWEEP_INTERVAL_MS);

  heartbeatTimer.unref();
  sweepTimer.unref();
}

async function stopPresenceSweeper() {
  if (heartbeatTimer) {
    clearInterval(heartbeatTimer);
    heartbeatTimer = null;
  }

  if (sweepTimer) {
    clearInterval(sweepTimer);
    sweepTimer = null;
  }

  while (sweepRunning || heartbeatRunning) {
    await new Promise(resolve => setTimeout(resolve, 25));
  }
}

module.exports = {
  registerSession,
  addRoomToSession,
  unregisterSession,
  getPresence,
  startPresenceSweeper,
  stopPresenceSweeper,
};
