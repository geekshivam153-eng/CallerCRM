import fs from 'fs';
import path from 'path';
import { closePool, execRawSql } from './pool';

export async function runMigrations() {
  const schemaPath = path.join(__dirname, 'schema.sql');
  const sql = fs.readFileSync(schemaPath, 'utf8');
  console.log('Applying Caller CRM 23-table PostgreSQL schema...');
  await execRawSql(sql);
  console.log('Migration complete.');
}

if (require.main === module) {
  runMigrations()
    .catch((err) => {
      console.error('Migration failed:', err);
      process.exitCode = 1;
    })
    .finally(async () => {
      await closePool();
    });
}
