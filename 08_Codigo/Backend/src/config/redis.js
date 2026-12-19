const { createClient } = require('redis');

const redisUrl = process.env.REDIS_URL || 'redis://127.0.0.1:6379';

function reconnectStrategy(retries) {
  const delay = Math.min(500 * Math.pow(2, retries), 5000);

  console.warn(
    `Redis indisponível. Nova tentativa em ${delay} ms (tentativa ${retries + 1}).`
  );

  return delay;
}

const redisOptions = {
  url: redisUrl,
  socket: {
    reconnectStrategy,
  },
};

const pubClient = createClient(redisOptions);
const subClient = pubClient.duplicate();

function registerRedisEvents(client, name) {
  client.on('connect', () => {
    console.log(`Redis (${name}): a estabelecer ligação.`);
  });

  client.on('ready', () => {
    console.log(`Redis (${name}): ligação pronta.`);
  });

  client.on('reconnecting', () => {
    console.warn(`Redis (${name}): a tentar reconectar.`);
  });

  client.on('end', () => {
    console.warn(`Redis (${name}): ligação encerrada.`);
  });

  client.on('error', (err) => {
    console.error(`Erro no Redis (${name}):`, err.message);
  });
}

registerRedisEvents(pubClient, 'publicação');
registerRedisEvents(subClient, 'subscrição');

async function connectRedis() {
  if (!pubClient.isOpen) {
    await pubClient.connect();
  }

  if (!subClient.isOpen) {
    await subClient.connect();
  }
}

module.exports = { pubClient, subClient, connectRedis };