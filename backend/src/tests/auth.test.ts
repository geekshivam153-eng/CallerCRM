import assert from 'node:assert/strict';
import { AddressInfo } from 'node:net';
import { after, before, test } from 'node:test';

// Force isolated in-memory PGlite & test JWT secret before importing app/env
process.env.NODE_ENV = 'test';
process.env.DB_DRIVER = 'pglite';
process.env.PGLITE_DATA_DIR = 'memory://';
process.env.JWT_SECRET = 'test_secret_key_for_caller_crm_must_be_32_plus_chars';

import { createApp } from '../app';
import { runMigrations } from '../db/migrate';
import { closePool, query } from '../db/pool';
import { seedDatabase } from '../db/seed';
import { signAccessToken } from '../utils/jwt';
import { computeNextDailyResetEpochMs } from '../utils/sessionWindow';

let baseUrl = '';
let server: ReturnType<ReturnType<typeof createApp>['listen']>;

before(async () => {
  await runMigrations();
  await seedDatabase();

  const app = createApp();
  await new Promise<void>((resolve) => {
    server = app.listen(0, '127.0.0.1', () => {
      const addr = server.address() as AddressInfo;
      baseUrl = `http://127.0.0.1:${addr.port}/api/v1`;
      resolve();
    });
  });
});

after(async () => {
  if (server) {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
  await closePool();
});

test('computeNextDailyResetEpochMs calculates exact 06:00 AM IST boundary', () => {
  // 2026-12-06 23:55:00+05:30 -> 2026-12-07 06:00:00+05:30
  const nightMs = Date.parse('2026-12-06T23:55:00+05:30');
  const nextMorning = computeNextDailyResetEpochMs(nightMs, 'Asia/Kolkata', 6, 0);
  assert.equal(nextMorning, Date.parse('2026-12-07T06:00:00+05:30'));

  // 2026-12-07 05:59:59+05:30 -> same morning 06:00:00+05:30
  const preResetMs = Date.parse('2026-12-07T05:59:59+05:30');
  assert.equal(
    computeNextDailyResetEpochMs(preResetMs, 'Asia/Kolkata', 6, 0),
    Date.parse('2026-12-07T06:00:00+05:30')
  );

  // 2026-12-07 06:00:00+05:30 -> next day 2026-12-08 06:00:00+05:30
  const atResetMs = Date.parse('2026-12-07T06:00:00+05:30');
  assert.equal(
    computeNextDailyResetEpochMs(atResetMs, 'Asia/Kolkata', 6, 0),
    Date.parse('2026-12-08T06:00:00+05:30')
  );

  // Year rollover 2026-12-31 23:55:00+05:30 -> 2027-01-01 06:00:00+05:30
  const nyeMs = Date.parse('2026-12-31T23:55:00+05:30');
  assert.equal(
    computeNextDailyResetEpochMs(nyeMs, 'Asia/Kolkata', 6, 0),
    Date.parse('2027-01-01T06:00:00+05:30')
  );
});

test('health endpoint responds 200 OK', async () => {
  const res = await fetch(`${baseUrl}/health`);
  assert.equal(res.status, 200);
  const body = (await res.json()) as { success: boolean; service: string };
  assert.equal(body.success, true);
  assert.equal(body.service, 'caller-crm-api');
});

test('caller login, session validation, branch isolation, single-device policy, and 06AM expiry', async () => {
  // 1. Login with lowercase employee_id works
  const loginRes = await fetch(`${baseUrl}/auth/login`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Branch-Code': 'BR-HQ-01',
    },
    body: JSON.stringify({
      identifier: 'emp-101',
      password: 'Caller@123',
      branch_code: 'BR-HQ-01',
      device_id: 'device-pixel-1',
      device_name: 'Google Pixel',
    }),
  });
  assert.equal(loginRes.status, 200);
  const loginBody = (await loginRes.json()) as {
    success: boolean;
    data: {
      access_token: string;
      server_now_epoch_ms: number;
      session_expires_at_epoch_ms: number;
      user: { user_id: string; caller_id: string; role: string };
      branch: { branch_id: string; branch_code: string };
    };
  };
  assert.equal(loginBody.success, true);
  assert.equal(loginBody.data.branch.branch_code, 'BR-HQ-01');
  assert.ok(loginBody.data.session_expires_at_epoch_ms > loginBody.data.server_now_epoch_ms);

  const token = loginBody.data.access_token;

  // 2. Valid session check
  const sessionRes = await fetch(`${baseUrl}/auth/session`, {
    headers: {
      Authorization: `Bearer ${token}`,
      'X-Branch-Code': 'BR-HQ-01',
      'X-Device-Id': 'device-pixel-1',
    },
  });
  assert.equal(sessionRes.status, 200);

  // 3. Cross-branch spoofing attempt must be blocked (403 BRANCH_ISOLATION_VIOLATION) and audited
  const spoofRes = await fetch(`${baseUrl}/auth/session`, {
    headers: {
      Authorization: `Bearer ${token}`,
      'X-Branch-Code': 'BR-OTHER-99',
      'X-Device-Id': 'device-pixel-1',
    },
  });
  assert.equal(spoofRes.status, 403);
  const spoofBody = (await spoofRes.json()) as { code: string };
  assert.equal(spoofBody.code, 'BRANCH_ISOLATION_VIOLATION');

  const auditRes = await query<{ count: string }>(
    `SELECT COUNT(*)::text AS count FROM audit_logs WHERE action = 'CROSS_BRANCH_ACCESS_DENIED'`
  );
  assert.equal(Number(auditRes.rows[0].count), 1);

  // 4. Caller cannot access Super Admin /branches endpoint
  const forbiddenBranchesRes = await fetch(`${baseUrl}/branches`, {
    headers: {
      Authorization: `Bearer ${token}`,
      'X-Device-Id': 'device-pixel-1',
    },
  });
  assert.equal(forbiddenBranchesRes.status, 403);

  // 5. Second unauthorized device blocked by single-device branch setting
  const secondDeviceRes = await fetch(`${baseUrl}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      identifier: 'EMP-101',
      password: 'Caller@123',
      branch_code: 'BR-HQ-01',
      device_id: 'device-pixel-2',
    }),
  });
  assert.equal(secondDeviceRes.status, 403);
  const secondDevBody = (await secondDeviceRes.json()) as { code: string };
  assert.equal(secondDevBody.code, 'DEVICE_REVOKED');

  // 6. Expired 06:00 AM boundary token rejected with 401 SESSION_EXPIRED_06AM
  const expiredToken = signAccessToken({
    sub: loginBody.data.user.user_id,
    callerId: loginBody.data.user.caller_id,
    branchId: loginBody.data.branch.branch_id,
    branchCode: 'BR-HQ-01',
    role: 'CALLER',
    deviceId: 'device-pixel-1',
    sessionExpiresAtEpochMs: Date.now() - 10_000,
  });
  const expiredRes = await fetch(`${baseUrl}/auth/session`, {
    headers: {
      Authorization: `Bearer ${expiredToken}`,
      'X-Branch-Code': 'BR-HQ-01',
      'X-Device-Id': 'device-pixel-1',
    },
  });
  assert.equal(expiredRes.status, 401);
  const expiredBody = (await expiredRes.json()) as { code: string };
  assert.equal(expiredBody.code, 'SESSION_EXPIRED_06AM');
});

test('super admin can fetch branch selection dashboard cards', async () => {
  const saLogin = await fetch(`${baseUrl}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      identifier: 'SA-001',
      password: 'Admin@1234',
      branch_code: 'BR-HQ-01',
    }),
  });
  assert.equal(saLogin.status, 200);
  const saBody = (await saLogin.json()) as { data: { access_token: string } };

  const branchesRes = await fetch(`${baseUrl}/branches`, {
    headers: { Authorization: `Bearer ${saBody.data.access_token}` },
  });
  assert.equal(branchesRes.status, 200);
  const branchesBody = (await branchesRes.json()) as {
    success: boolean;
    data: Array<{ branch_code: string; total_registered_callers: number }>;
  };
  assert.equal(branchesBody.success, true);
  assert.equal(branchesBody.data.length, 1);
  assert.equal(branchesBody.data[0].branch_code, 'BR-HQ-01');
  assert.equal(branchesBody.data[0].total_registered_callers, 2);
});
