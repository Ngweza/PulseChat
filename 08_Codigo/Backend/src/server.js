require('dotenv').config();

const http = require('http');
const { Server } = require('socket.io');
const { createAdapter } = require('@socket.io/redis-adapter');

const { configureSockets } = require('./sockets');

const app = require('./app');
const { pool } = require('./config/database');
const { pubClient, subClient, connectRedis } = require('./config/redis');
const typingService = require('./sockets/typing.service');
const presenceService = require('./sockets/presence.service');
const { cleanupAbandonedTemporaryFiles } = require('./middleware/attachment-upload');

const PORT = Number(process.env.PORT || 3000);
const server = http.createServer(app);

const io = new Server(server, {
  cors: {
    origin: process.env.CORS_ORIGIN || '*',
  },

  pingInterval: 5000,
  pingTimeout: 5000,
});

app.set('io', io);

async function start() {
  try {
    await pool.query('SELECT 1');
    console.log('PostgreSQL ligado.');

    await connectRedis();
    io.adapter(createAdapter(pubClient, subClient));
    configureSockets(io);
    console.log('Redis ligado; adaptador Socket.IO configurado.');

    try {
      const removed = await cleanupAbandonedTemporaryFiles();
      console.log(`Limpeza de anexos temporários concluída: ${removed} ficheiro(s) removido(s).`);
    } catch (cleanupError) {
      console.error('Aviso: não foi possível limpar anexos temporários abandonados:', cleanupError.message);
    }


    server.listen(PORT, '0.0.0.0', () => {
      console.log(`Backend a escutar na porta ${PORT}.`);
    });
  } catch (error) {
    console.error('Não foi possível iniciar o backend:', error.message);
    process.exitCode = 1;
    await Promise.allSettled([
      pool.end(),
      pubClient.isOpen ? pubClient.quit() : Promise.resolve(),
      subClient.isOpen ? subClient.quit() : Promise.resolve(),
    ]);
  }
}

async function shutdown() {
  await presenceService.stopPresenceSweeper();
  await typingService.stopTypingSweeper();
  io.close();
  await Promise.allSettled([
    pool.end(),
    pubClient.isOpen ? pubClient.quit() : Promise.resolve(),
    subClient.isOpen ? subClient.quit() : Promise.resolve(),
  ]);
  process.exit(0);
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

start();
