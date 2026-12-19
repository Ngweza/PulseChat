const { pubClient } = require('./redis');

const MAINTENANCE_KEY = 'pulsechat:maintenance';

async function isMaintenanceMode() {
  if (!pubClient.isReady) {
    throw new Error('Redis indisponível: não foi possível verificar a manutenção.');
  }

  const value = await pubClient.get(MAINTENANCE_KEY);
  return value === 'true';
}

module.exports = { isMaintenanceMode, MAINTENANCE_KEY };