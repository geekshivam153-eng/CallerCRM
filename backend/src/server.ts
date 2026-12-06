import { createApp } from './app';
import { env } from './config/env';
import { closePool } from './db/pool';

const app = createApp();

const server = app.listen(env.PORT, () => {
  console.log(`Caller CRM API listening on port ${env.PORT} (${env.NODE_ENV}, db=${env.DB_DRIVER})`);
});

async function shutdown(signal: string) {
  console.log(`Received ${signal}, closing HTTP server and DB pool...`);
  server.close(async () => {
    await closePool();
    process.exit(0);
  });
}

process.on('SIGINT', () => void shutdown('SIGINT'));
process.on('SIGTERM', () => void shutdown('SIGTERM'));
