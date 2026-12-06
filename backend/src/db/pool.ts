import { PGlite } from '@electric-sql/pglite';
import { Pool, QueryResult, QueryResultRow } from 'pg';
import { env } from '../config/env';

export interface DbClient {
  query<T extends QueryResultRow = QueryResultRow>(
    text: string,
    params?: unknown[]
  ): Promise<Pick<QueryResult<T>, 'rows' | 'rowCount'>>;
}

let pgPool: Pool | null = null;
let pgliteInstance: PGlite | null = null;

function getPgPool(): Pool {
  if (!pgPool) {
    pgPool = new Pool({
      connectionString: env.DATABASE_URL,
      max: 20,
      idleTimeoutMillis: 30_000,
      connectionTimeoutMillis: 10_000,
    });
  }
  return pgPool;
}

async function getPglite(): Promise<PGlite> {
  if (!pgliteInstance) {
    const dataDir = env.PGLITE_DATA_DIR === 'memory://' ? undefined : env.PGLITE_DATA_DIR;
    pgliteInstance = new PGlite(dataDir);
    await pgliteInstance.waitReady;
  }
  return pgliteInstance;
}

export async function query<T extends QueryResultRow = QueryResultRow>(
  text: string,
  params: unknown[] = []
): Promise<Pick<QueryResult<T>, 'rows' | 'rowCount'>> {
  if (env.DB_DRIVER === 'pglite') {
    const db = await getPglite();
    const res = await db.query<T>(text, params);
    return { rows: res.rows, rowCount: res.affectedRows ?? res.rows.length };
  }
  return getPgPool().query<T>(text, params);
}

export async function execRawSql(sql: string): Promise<void> {
  if (env.DB_DRIVER === 'pglite') {
    const db = await getPglite();
    await db.exec(sql);
    return;
  }
  await getPgPool().query(sql);
}

/**
 * Executes a branch-isolated database transaction.
 * Sets PostgreSQL transaction-local tenant context variables so queries
 * and optional Row-Level Security / tenant schemas enforce strict branch isolation.
 */
export async function withBranchTransaction<T>(
  context: {
    branchId: string;
    userId?: string;
    role?: string;
    tenantSchemaName?: string | null;
  },
  fn: (client: DbClient) => Promise<T>
): Promise<T> {
  if (env.DB_DRIVER === 'pglite') {
    const db = await getPglite();
    return db.transaction(async (tx) => {
      const wrapped: DbClient = {
        query: async <R extends QueryResultRow = QueryResultRow>(t: string, p: unknown[] = []) => {
          const r = await tx.query<R>(t, p);
          return { rows: r.rows, rowCount: r.affectedRows ?? r.rows.length };
        },
      };
      await wrapped.query(`SELECT set_config('app.current_branch_id', $1, true)`, [context.branchId]);
      if (context.userId) {
        await wrapped.query(`SELECT set_config('app.current_user_id', $1, true)`, [context.userId]);
      }
      if (context.role) {
        await wrapped.query(`SELECT set_config('app.current_role', $1, true)`, [context.role]);
      }
      if (context.tenantSchemaName) {
        const safeSchema = context.tenantSchemaName.replace(/[^a-zA-Z0-9_]/g, '');
        await wrapped.query(`SET LOCAL search_path TO "${safeSchema}", public`);
      }
      return fn(wrapped);
    });
  }

  const client = await getPgPool().connect();
  try {
    await client.query('BEGIN');
    await client.query(`SELECT set_config('app.current_branch_id', $1, true)`, [context.branchId]);
    if (context.userId) {
      await client.query(`SELECT set_config('app.current_user_id', $1, true)`, [context.userId]);
    }
    if (context.role) {
      await client.query(`SELECT set_config('app.current_role', $1, true)`, [context.role]);
    }
    if (context.tenantSchemaName) {
      const safeSchema = context.tenantSchemaName.replace(/[^a-zA-Z0-9_]/g, '');
      await client.query(`SET LOCAL search_path TO "${safeSchema}", public`);
    }

    const result = await fn(client);
    await client.query('COMMIT');
    return result;
  } catch (err) {
    await client.query('ROLLBACK');
    throw err;
  } finally {
    client.release();
  }
}

export async function withCentralTransaction<T>(
  fn: (client: DbClient) => Promise<T>
): Promise<T> {
  if (env.DB_DRIVER === 'pglite') {
    const db = await getPglite();
    return db.transaction(async (tx) => {
      const wrapped: DbClient = {
        query: async <R extends QueryResultRow = QueryResultRow>(t: string, p: unknown[] = []) => {
          const r = await tx.query<R>(t, p);
          return { rows: r.rows, rowCount: r.affectedRows ?? r.rows.length };
        },
      };
      return fn(wrapped);
    });
  }

  const client = await getPgPool().connect();
  try {
    await client.query('BEGIN');
    const result = await fn(client);
    await client.query('COMMIT');
    return result;
  } catch (err) {
    await client.query('ROLLBACK');
    throw err;
  } finally {
    client.release();
  }
}

export async function closePool(): Promise<void> {
  if (pgPool) {
    await pgPool.end();
    pgPool = null;
  }
  if (pgliteInstance) {
    await pgliteInstance.close();
    pgliteInstance = null;
  }
}
