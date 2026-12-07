import dotenv from 'dotenv';
import { z } from 'zod';

if (process.env.NODE_ENV !== 'test') {
  dotenv.config();
}

const isTest = process.env.NODE_ENV === 'test';

const envSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PORT: z.coerce.number().int().positive().default(4000),
  DB_DRIVER: z.enum(['pg', 'pglite']).default(isTest ? 'pglite' : 'pg'),
  DATABASE_URL: z.string().optional(),
  PGLITE_DATA_DIR: z.string().default(isTest ? 'memory://' : '.pglite-data'),
  JWT_SECRET: z
    .string()
    .min(32, 'JWT_SECRET must be at least 32 characters')
    .default(isTest ? 'test_secret_key_for_caller_crm_must_be_32_plus_chars' : ''),
  CORS_ORIGIN: z.string().default('http://localhost:5173'),
  DEFAULT_BRANCH_TIMEZONE: z.string().default('Asia/Kolkata'),
  DAILY_RESET_HOUR: z.coerce.number().int().min(0).max(23).default(6),
  DAILY_RESET_MINUTE: z.coerce.number().int().min(0).max(59).default(0),
});

const parsed = envSchema.safeParse(process.env);
if (!parsed.success) {
  console.error('Invalid environment configuration:', parsed.error.flatten().fieldErrors);
  process.exit(1);
}

if (parsed.data.DB_DRIVER === 'pg' && !parsed.data.DATABASE_URL) {
  console.error('DATABASE_URL is required when DB_DRIVER=pg');
  process.exit(1);
}

export const env = parsed.data;
