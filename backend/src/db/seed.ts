import bcrypt from 'bcryptjs';
import { closePool, withCentralTransaction } from './pool';

export async function seedDatabase() {
  const defaultPasswordHash = await bcrypt.hash('Caller@123', 10);
  const adminPasswordHash = await bcrypt.hash('Admin@1234', 10);

  await withCentralTransaction(async (client) => {
    const branchRes = await client.query<{ id: string }>(
      `INSERT INTO branches (branch_code, branch_name, address, city, state, pin_code, phone, email, timezone)
       VALUES ('BR-HQ-01', 'Mumbai HQ Branch', 'BKC Financial Hub, Bandra East', 'Mumbai', 'Maharashtra', '400051', '+91-22-40001000', 'hq@callercrm.local', 'Asia/Kolkata')
       ON CONFLICT (branch_code) DO UPDATE SET branch_name = EXCLUDED.branch_name
       RETURNING id`
    );
    const branchId = branchRes.rows[0].id;

    await client.query(
      `INSERT INTO branch_settings (branch_id, daily_reset_hour, daily_reset_minute, allow_multi_device_login)
       VALUES ($1, 6, 0, FALSE)
       ON CONFLICT (branch_id) DO NOTHING`,
      [branchId]
    );

    await client.query(
      `INSERT INTO attendance_locations (branch_id, location_name, address, latitude, longitude, allowed_radius_meters)
       SELECT $1, 'BKC Main Office', 'BKC Financial Hub, Bandra East, Mumbai', 19.0652, 72.8682, 200
       WHERE NOT EXISTS (SELECT 1 FROM attendance_locations WHERE branch_id = $1)`,
      [branchId]
    );

    await client.query(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES (NULL, NULL, 'SUPER_ADMIN', 'SA-001', 'superadmin@callercrm.local', '9000000001', 'System Super Admin', $1)
       ON CONFLICT (employee_id) DO NOTHING`,
      [adminPasswordHash]
    );

    await client.query(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES ($1, 'BR-HQ-01', 'BRANCH_ADMIN', 'BA-101', 'branchadmin@callercrm.local', '9000000002', 'Mumbai Branch Admin', $2)
       ON CONFLICT (employee_id) DO NOTHING`,
      [branchId, adminPasswordHash]
    );

    const callerUserRes = await client.query<{ id: string }>(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES ($1, 'BR-HQ-01', 'CALLER', 'EMP-101', 'caller101@callercrm.local', '9000000101', 'Aarav Sharma', $2)
       ON CONFLICT (employee_id) DO UPDATE SET full_name = EXCLUDED.full_name
       RETURNING id`,
      [branchId, defaultPasswordHash]
    );
    const callerUserId = callerUserRes.rows[0].id;

    await client.query(
      `INSERT INTO caller_profiles (user_id, branch_id, branch_code, employee_id, daily_call_target)
       VALUES ($1, $2, 'BR-HQ-01', 'EMP-101', 60)
       ON CONFLICT (user_id) DO NOTHING`,
      [callerUserId, branchId]
    );
  });

  console.log('Seed complete. Sample Caller: branch=BR-HQ-01, id=EMP-101, pass=Caller@123');
}

if (require.main === module) {
  seedDatabase()
    .catch((err) => {
      console.error('Seed failed:', err);
      process.exitCode = 1;
    })
    .finally(async () => {
      await closePool();
    });
}
