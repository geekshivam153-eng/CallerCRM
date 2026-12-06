import bcrypt from 'bcryptjs';
import { Router } from 'express';
import { z } from 'zod';
import { env } from '../config/env';
import { query, withBranchTransaction } from '../db/pool';
import { authenticate, enforceBranchIsolation } from '../middleware/authMiddleware';
import { signAccessToken, UserRole } from '../utils/jwt';
import { computeNextDailyResetEpochMs } from '../utils/sessionWindow';

export const authRouter = Router();

const loginSchema = z.object({
  identifier: z.string().min(2),
  password: z.string().min(6),
  branch_code: z.string().min(2),
  device_id: z.string().min(4).max(128).optional(),
  device_name: z.string().max(150).optional(),
  device_model: z.string().max(120).optional(),
  os_version: z.string().max(80).optional(),
  app_version: z.string().max(40).optional(),
});

authRouter.post('/login', async (req, res, next) => {
  try {
    const body = loginSchema.parse(req.body);
    const normalizedBranch = body.branch_code.trim().toUpperCase();
    const headerBranch = req.header('X-Branch-Code')?.trim().toUpperCase();
    if (headerBranch && headerBranch !== normalizedBranch) {
      res.status(403).json({
        success: false,
        code: 'BRANCH_ISOLATION_VIOLATION',
        message: 'Branch header mismatch during login.',
      });
      return;
    }

    const userRes = await query<{
      id: string;
      branch_id: string | null;
      branch_code: string | null;
      role: UserRole;
      employee_id: string | null;
      email: string | null;
      mobile: string | null;
      full_name: string;
      password_hash: string;
      is_active: boolean;
    }>(
      `SELECT id, branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash, is_active
       FROM users_and_roles
       WHERE LOWER(employee_id) = LOWER($1) OR LOWER(email) = LOWER($1) OR mobile = $1
       LIMIT 1`,
      [body.identifier.trim()]
    );

    const user = userRes.rows[0];
    if (!user || !(await bcrypt.compare(body.password, user.password_hash))) {
      res.status(401).json({
        success: false,
        code: 'INVALID_CREDENTIALS',
        message: 'Invalid credentials.',
      });
      return;
    }

    if (!user.is_active) {
      res.status(403).json({
        success: false,
        code: 'ACCOUNT_INACTIVE',
        message: 'Your account is deactivated. Contact your Branch Admin.',
      });
      return;
    }

    // Resolve and enforce target branch
    const branchRes = await query<{
      id: string;
      branch_code: string;
      branch_name: string;
      timezone: string;
      tenant_schema_name: string | null;
      is_active: boolean;
      daily_reset_hour: number | null;
      daily_reset_minute: number | null;
      allow_multi_device_login: boolean | null;
      max_devices_per_caller: number | null;
    }>(
      `SELECT b.id, b.branch_code, b.branch_name, b.timezone, b.tenant_schema_name, b.is_active,
              bs.daily_reset_hour, bs.daily_reset_minute, bs.allow_multi_device_login, bs.max_devices_per_caller
       FROM branches b
       LEFT JOIN branch_settings bs ON bs.branch_id = b.id
       WHERE b.branch_code = $1`,
      [normalizedBranch]
    );

    const branch = branchRes.rows[0];
    if (!branch || !branch.is_active) {
      res.status(404).json({
        success: false,
        code: 'BRANCH_NOT_FOUND',
        message: `Active branch '${normalizedBranch}' not found.`,
      });
      return;
    }

    if (user.role !== 'SUPER_ADMIN' && user.branch_code?.toUpperCase() !== branch.branch_code.toUpperCase()) {
      await query(
        `INSERT INTO audit_logs (branch_id, actor_user_id, actor_role, action, entity_type, metadata, ip_address, user_agent)
         VALUES ($1, $2, $3, 'LOGIN_BRANCH_MISMATCH', 'AUTH', $4::jsonb, $5, $6)`,
        [
          user.branch_id,
          user.id,
          user.role,
          JSON.stringify({ attempted_branch: normalizedBranch, assigned_branch: user.branch_code }),
          req.ip ?? null,
          req.header('User-Agent') ?? null,
        ]
      );
      res.status(403).json({
        success: false,
        code: 'BRANCH_ISOLATION_VIOLATION',
        message: 'You are not authorized to sign in to this branch.',
      });
      return;
    }

    let callerId: string | null = null;
    const deviceId = body.device_id || req.header('X-Device-Id') || null;

    if (user.role === 'CALLER') {
      if (!deviceId) {
        res.status(400).json({
          success: false,
          code: 'DEVICE_ID_REQUIRED',
          message: 'Device ID is required for mobile caller login.',
        });
        return;
      }

      const callerProfileRes = await query<{ id: string }>(
        `SELECT id FROM caller_profiles WHERE user_id = $1 AND branch_id = $2`,
        [user.id, branch.id]
      );
      callerId = callerProfileRes.rows[0]?.id ?? null;
      if (!callerId) {
        res.status(403).json({
          success: false,
          code: 'CALLER_PROFILE_MISSING',
          message: 'Caller profile not configured for this branch.',
        });
        return;
      }

      const deviceCheck = await withBranchTransaction(
        { branchId: branch.id, userId: user.id, role: user.role, tenantSchemaName: branch.tenant_schema_name },
        async (client) => {
          const existingDev = await client.query<{
            id: string;
            is_authorized: boolean;
            is_revoked: boolean;
          }>(
            `SELECT id, is_authorized, is_revoked
             FROM caller_devices
             WHERE caller_id = $1 AND device_id = $2`,
            [callerId, deviceId]
          );

          if (existingDev.rows[0]?.is_revoked || existingDev.rows[0]?.is_authorized === false) {
            return { allowed: false as const, reason: 'This device has been revoked or unauthorized.' };
          }

          const allowMulti = branch.allow_multi_device_login ?? false;
          const maxDevices = branch.max_devices_per_caller ?? 1;

          if (!existingDev.rows[0]) {
            const activeDevicesRes = await client.query<{ count: string }>(
              `SELECT COUNT(*)::text AS count
               FROM caller_devices
               WHERE caller_id = $1 AND is_revoked = FALSE AND is_authorized = TRUE`,
              [callerId]
            );
            const activeCount = Number(activeDevicesRes.rows[0]?.count ?? 0);
            if (!allowMulti && activeCount >= 1) {
              return {
                allowed: false as const,
                reason: 'Multi-device login is disabled for this branch. Ask admin to revoke previous device.',
              };
            }
            if (allowMulti && activeCount >= maxDevices) {
              return {
                allowed: false as const,
                reason: `Maximum device limit (${maxDevices}) reached for this caller.`,
              };
            }
          }

          await client.query(
            `INSERT INTO caller_devices (branch_id, caller_id, device_id, device_name, device_model, os_version, app_version, last_login_at)
             VALUES ($1, $2, $3, $4, $5, $6, $7, NOW())
             ON CONFLICT (caller_id, device_id) DO UPDATE SET
               device_name = COALESCE(EXCLUDED.device_name, caller_devices.device_name),
               device_model = COALESCE(EXCLUDED.device_model, caller_devices.device_model),
               os_version = COALESCE(EXCLUDED.os_version, caller_devices.os_version),
               app_version = COALESCE(EXCLUDED.app_version, caller_devices.app_version),
               last_login_at = NOW()`,
            [
              branch.id,
              callerId,
              deviceId,
              body.device_name ?? null,
              body.device_model ?? null,
              body.os_version ?? null,
              body.app_version ?? null,
            ]
          );

          await client.query(`UPDATE users_and_roles SET last_login_at = NOW() WHERE id = $1`, [user.id]);
          await client.query(
            `INSERT INTO audit_logs (branch_id, actor_user_id, actor_role, action, entity_type, entity_id, metadata, ip_address, user_agent)
             VALUES ($1, $2, $3, 'USER_LOGIN', 'AUTH', $4, $5::jsonb, $6, $7)`,
            [
              branch.id,
              user.id,
              user.role,
              callerId,
              JSON.stringify({ device_id: deviceId, branch_code: branch.branch_code }),
              req.ip ?? null,
              req.header('User-Agent') ?? null,
            ]
          );
          return { allowed: true as const };
        }
      );

      if (!deviceCheck.allowed) {
        res.status(403).json({
          success: false,
          code: 'DEVICE_REVOKED',
          message: deviceCheck.reason,
        });
        return;
      }
    } else {
      await query(`UPDATE users_and_roles SET last_login_at = NOW() WHERE id = $1`, [user.id]);
      await query(
        `INSERT INTO audit_logs (branch_id, actor_user_id, actor_role, action, entity_type, entity_id, metadata, ip_address, user_agent)
         VALUES ($1, $2, $3, 'ADMIN_LOGIN', 'AUTH', $4, $5::jsonb, $6, $7)`,
        [
          branch.id,
          user.id,
          user.role,
          user.id,
          JSON.stringify({ branch_code: branch.branch_code }),
          req.ip ?? null,
          req.header('User-Agent') ?? null,
        ]
      );
    }

    const serverNowEpochMs = Date.now();
    const sessionExpiresAtEpochMs = computeNextDailyResetEpochMs(
      serverNowEpochMs,
      branch.timezone || env.DEFAULT_BRANCH_TIMEZONE,
      branch.daily_reset_hour ?? env.DAILY_RESET_HOUR,
      branch.daily_reset_minute ?? env.DAILY_RESET_MINUTE
    );

    const accessToken = signAccessToken({
      sub: user.id,
      callerId,
      branchId: branch.id,
      branchCode: branch.branch_code,
      role: user.role,
      deviceId,
      sessionExpiresAtEpochMs,
    });

    res.json({
      success: true,
      data: {
        access_token: accessToken,
        server_now_epoch_ms: serverNowEpochMs,
        session_expires_at_epoch_ms: sessionExpiresAtEpochMs,
        user: {
          user_id: user.id,
          caller_id: callerId ?? user.id,
          employee_id: user.employee_id ?? '',
          full_name: user.full_name,
          email: user.email ?? '',
          role: user.role,
        },
        branch: {
          branch_id: branch.id,
          branch_code: branch.branch_code,
          branch_name: branch.branch_name,
          timezone: branch.timezone,
        },
      },
    });
  } catch (err) {
    next(err);
  }
});

authRouter.get('/session', authenticate, enforceBranchIsolation, async (req, res, next) => {
  try {
    const auth = req.auth!;
    const branch = req.effectiveBranch!;
    const userRes = await query<{
      id: string;
      employee_id: string | null;
      full_name: string;
      email: string | null;
      role: UserRole;
    }>(
      `SELECT id, employee_id, full_name, email, role FROM users_and_roles WHERE id = $1`,
      [auth.userId]
    );
    const user = userRes.rows[0];
    if (!user) {
      res.status(401).json({ success: false, code: 'ACCOUNT_INACTIVE', message: 'User not found.' });
      return;
    }

    res.json({
      success: true,
      data: {
        server_now_epoch_ms: Date.now(),
        session_expires_at_epoch_ms: auth.sessionExpiresAtEpochMs,
        user: {
          user_id: user.id,
          caller_id: auth.callerId ?? user.id,
          employee_id: user.employee_id ?? '',
          full_name: user.full_name,
          email: user.email ?? '',
          role: user.role,
        },
        branch: {
          branch_id: branch.branchId,
          branch_code: branch.branchCode,
          branch_name: branch.branchName,
          timezone: branch.timezone,
        },
      },
    });
  } catch (err) {
    next(err);
  }
});

authRouter.post('/logout', authenticate, async (req, res, next) => {
  try {
    const auth = req.auth!;
    await query(
      `INSERT INTO audit_logs (branch_id, actor_user_id, actor_role, action, entity_type, entity_id, ip_address, user_agent)
       VALUES ($1, $2, $3, 'USER_LOGOUT', 'AUTH', $4, $5, $6)`,
      [
        auth.branchId,
        auth.userId,
        auth.role,
        auth.callerId ?? auth.userId,
        req.ip ?? null,
        req.header('User-Agent') ?? null,
      ]
    );
    res.json({ success: true, message: 'Logged out successfully.' });
  } catch (err) {
    next(err);
  }
});
