
const express = require('express');
const cors = require('cors');
const helmet = require('helmet');
const messagesRoutes = require('./routes/messages.routes');
const { isMaintenanceMode } = require('./config/maintenance');

const app = express();
app.set('trust proxy', 1);

app.use(helmet());
app.use(cors());
app.use(express.json());

// Health continua acessível mesmo durante a manutenção.
app.get('/health', async (req, res) => {
  try {
    const { checkDatabase } = require('./config/database');
    const { pubClient } = require('./config/redis');

    const database = await checkDatabase();

    if (!pubClient.isReady) {
      throw new Error('Redis não está pronto');
    }

    res.json({
      status: 'ok',
      database: 'connected',
      instance: process.env.INSTANCE_ID || process.env.HOSTNAME || 'local',
      redis: 'connected',
      time: database.time,
    });
  } catch (error) {
    res.status(503).json({
      status: 'error',
      message: 'Um ou mais serviços não estão disponíveis',
    });
  }
});

// Bloquear escritas HTTP durante o switchover.
app.use(async (req, res, next) => {
  if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(req.method)) {
    try {
      if (await isMaintenanceMode()) {
        return res.status(503).json({
          status: 'maintenance',
          message: 'Serviço temporariamente em manutenção.',
        });
      }
    } catch (error) {
      console.error('Não foi possível verificar a manutenção:', error.message);
      return res.status(503).json({
        status: 'unavailable',
        message: 'Serviço temporariamente indisponível.',
      });
    }
  }

  next();
});

app.use('/api/messages', messagesRoutes);

const authRoutes = require('./routes/auth.routes');
const roomsRoutes = require('./routes/rooms.routes');


app.use('/api/auth', authRoutes);
app.use('/api/rooms', roomsRoutes);

app.use("/api/users", require("./routes/users.routes"));

app.use("/api/conversations", require("./routes/conversations.routes"));

module.exports = app;
