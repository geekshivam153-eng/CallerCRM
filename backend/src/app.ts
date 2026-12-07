import cors from 'cors';
import express from 'express';
import rateLimit from 'express-rate-limit';
import helmet from 'helmet';
import { env } from './config/env';
import { errorHandler } from './middleware/errorHandler';
import { attendanceRouter } from './routes/attendanceRoutes';
import { authRouter } from './routes/authRoutes';
import { branchRouter } from './routes/branchRoutes';
import { callerRouter } from './routes/callerRoutes';
import { leaveRouter } from './routes/leaveRoutes';

export function createApp() {
  const app = express();

  app.set('trust proxy', 1);
  app.use(helmet());
  app.use(
    cors({
      origin: env.CORS_ORIGIN.split(',').map((o) => o.trim()),
      credentials: true,
    })
  );
  app.use(express.json({ limit: '2mb' }));

  const authLimiter = rateLimit({
    windowMs: 15 * 60 * 1000,
    max: 50,
    standardHeaders: true,
    legacyHeaders: false,
    message: {
      success: false,
      code: 'RATE_LIMIT_EXCEEDED',
      message: 'Too many authentication attempts. Please try again later.',
    },
  });

  app.get('/api/v1/health', (_req, res) => {
    res.json({
      success: true,
      service: 'caller-crm-api',
      server_now_epoch_ms: Date.now(),
    });
  });

  app.use('/api/v1/auth', authLimiter, authRouter);
  app.use('/api/v1/branches', branchRouter);
  app.use('/api/v1/attendance', attendanceRouter);
  app.use('/api/v1/leaves', leaveRouter);
  app.use('/api/v1/caller', callerRouter);

  app.use(errorHandler);
  return app;
}
