import { NextFunction, Request, Response } from 'express';
import { query } from '../db/pool';
import { UserRole, verifyAccessToken } from '../utils/jwt';

export async function authenticate(
  req: Request,
  res: Response,
  next: NextFunction
): Promise<void> {
  try {
    const authHeader = req.header('Authorization');
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
      res.status(401).json({
        success: false,
        code: 'AUTH_TOKEN_MISSING',
        message: 'Authorization Bearer token is required.',
      });
      return;
    }

    const token = authHeader.slice('Bearer '.length).trim();
    let claims;
    try {
      claims = verifyAccessToken(token);
    } catch {
      res.status(401).json({
        success: false,
        code: 'SESSION_EXPIRED_06AM',
        message: 'Token expired or invalid. Please sign in again.',
      });
      return;
    }

    const nowMs = Date.now();
    if (!claims.sessionExpiresAtEpochMs || nowMs >= claims.sessionExpiresAtEpochMs) {
      res.status(401).json({
        success: false,
        code: 'SESSION_EXPIRED_06AM',
        message: 'Daily 06:00 AM session reset reached. Please log in again.',
      });
      return;
    }

    // Validate active user & forced revocation timestamp from central users_and_roles table
    const userRes = await query<{
      id: string;
      branch_id: string | null;
      branch_code: string | null;
      role: UserRole;
      is_active: boolean;
      session_revoked_after: Date | null;
      tenant_schema_name: string | null;
      branch_active: boolean | null;
    }>(
      `SELECT u.id, u.branch_id, u.branch_code, u.role, u.is_active, u.session_revoked_after,
              b.tenant_schema_name, b.is_active AS branch_active
       FROM users_and_roles u
       LEFT JOIN branches b ON b.id = u.branch_id
       WHERE u.id = $1`,
      [claims.sub]
    );

    const user = userRes.rows[0];
    if (!user || !user.is_active) {
      res.status(401).json({
        success: false,
        code: 'ACCOUNT_INACTIVE',
        message: 'Account is inactive or not found.',
      });
      return;
    }

    if (user.role !== 'SUPER_ADMIN' && user.branch_active === false) {
      res.status(403).json({
        success: false,
        code: 'BRANCH_INACTIVE',
        message: 'Assigned branch is currently inactive.',
      });
      return;
    }

    if (user.session_revoked_after && claims.iat) {
      const revokedSec = Math.floor(new Date(user.session_revoked_after).getTime() / 1000);
      if (claims.iat <= revokedSec) {
        res.status(401).json({
          success: false,
          code: 'SESSION_REVOKED',
          message: 'Session was revoked by an administrator.',
        });
        return;
      }
    }

    // For Callers, enforce device authorization & revocation status
    if (user.role === 'CALLER') {
      const headerDeviceId = req.header('X-Device-Id') || claims.deviceId;
      if (!claims.callerId || !headerDeviceId || (claims.deviceId && headerDeviceId !== claims.deviceId)) {
        res.status(401).json({
          success: false,
          code: 'DEVICE_REVOKED',
          message: 'Device verification failed.',
        });
        return;
      }

      const deviceRes = await query<{ is_authorized: boolean; is_revoked: boolean }>(
        `SELECT is_authorized, is_revoked
         FROM caller_devices
         WHERE caller_id = $1 AND device_id = $2`,
        [claims.callerId, headerDeviceId]
      );
      const device = deviceRes.rows[0];
      if (!device || !device.is_authorized || device.is_revoked) {
        res.status(401).json({
          success: false,
          code: 'DEVICE_REVOKED',
          message: 'This device is unauthorized or has been revoked by an admin.',
        });
        return;
      }
    }

    req.auth = {
      userId: user.id,
      callerId: claims.callerId,
      branchId: user.branch_id,
      branchCode: user.branch_code,
      tenantSchemaName: user.tenant_schema_name,
      role: user.role,
      deviceId: claims.deviceId,
      sessionExpiresAtEpochMs: claims.sessionExpiresAtEpochMs,
    };

    next();
  } catch (err) {
    next(err);
  }
}

export function requireRole(...allowedRoles: UserRole[]) {
  return (req: Request, res: Response, next: NextFunction): void => {
    if (!req.auth || !allowedRoles.includes(req.auth.role)) {
      res.status(403).json({
        success: false,
        code: 'FORBIDDEN_ROLE',
        message: 'Insufficient permissions for this resource.',
      });
      return;
    }
    next();
  };
}

/**
 * Enforces strict multi-tenant branch isolation.
 * - For CALLER & BRANCH_ADMIN: ALWAYS resolves branch from authenticated token/user DB record.
 *   Rejects any request whose X-Branch-Code header or route :branchCode differs from their assigned branch.
 * - For SUPER_ADMIN: resolves target branch from X-Branch-Code header or :branchCode route param.
 */
export async function enforceBranchIsolation(
  req: Request,
  res: Response,
  next: NextFunction
): Promise<void> {
  try {
    const auth = req.auth;
    if (!auth) {
      res.status(401).json({
        success: false,
        code: 'UNAUTHENTICATED',
        message: 'Authentication required.',
      });
      return;
    }

    const headerBranchCode = req.header('X-Branch-Code')?.trim().toUpperCase();
    const paramBranchCode =
      typeof req.params.branchCode === 'string'
        ? req.params.branchCode.trim().toUpperCase()
        : undefined;

    if (auth.role === 'SUPER_ADMIN') {
      const targetCode = paramBranchCode || headerBranchCode;
      if (!targetCode) {
        res.status(400).json({
          success: false,
          code: 'BRANCH_CONTEXT_REQUIRED',
          message: 'Super Admin must specify a target branch via X-Branch-Code or route parameter.',
        });
        return;
      }
      const branchRes = await query<{
        id: string;
        branch_code: string;
        branch_name: string;
        timezone: string;
        tenant_schema_name: string | null;
        is_active: boolean;
      }>(
        `SELECT id, branch_code, branch_name, timezone, tenant_schema_name, is_active
         FROM branches
         WHERE branch_code = $1`,
        [targetCode]
      );
      const branch = branchRes.rows[0];
      if (!branch || !branch.is_active) {
        res.status(404).json({
          success: false,
          code: 'BRANCH_NOT_FOUND',
          message: `Active branch '${targetCode}' not found.`,
        });
        return;
      }
      req.effectiveBranch = {
        branchId: branch.id,
        branchCode: branch.branch_code,
        branchName: branch.branch_name,
        timezone: branch.timezone,
        tenantSchemaName: branch.tenant_schema_name,
      };
      next();
      return;
    }

    // CALLER or BRANCH_ADMIN: NEVER trust client-supplied branch over authenticated branch
    const assignedCode = auth.branchCode?.toUpperCase();
    if (!auth.branchId || !assignedCode) {
      res.status(403).json({
        success: false,
        code: 'BRANCH_ISOLATION_VIOLATION',
        message: 'No branch assigned to this account.',
      });
      return;
    }

    if (
      (headerBranchCode && headerBranchCode !== assignedCode) ||
      (paramBranchCode && paramBranchCode !== assignedCode)
    ) {
      // Log potential cross-tenant tampering attempt
      await query(
        `INSERT INTO audit_logs (branch_id, actor_user_id, actor_role, action, entity_type, metadata, ip_address, user_agent)
         VALUES ($1, $2, $3, 'CROSS_BRANCH_ACCESS_DENIED', 'BRANCH_ISOLATION', $4::jsonb, $5, $6)`,
        [
          auth.branchId,
          auth.userId,
          auth.role,
          JSON.stringify({
            assigned_branch: assignedCode,
            attempted_header: headerBranchCode ?? null,
            attempted_param: paramBranchCode ?? null,
            path: req.originalUrl,
          }),
          req.ip ?? null,
          req.header('User-Agent') ?? null,
        ]
      );

      res.status(403).json({
        success: false,
        code: 'BRANCH_ISOLATION_VIOLATION',
        message: 'Cross-branch access is strictly prohibited.',
      });
      return;
    }

    const branchRes = await query<{
      id: string;
      branch_code: string;
      branch_name: string;
      timezone: string;
      tenant_schema_name: string | null;
    }>(
      `SELECT id, branch_code, branch_name, timezone, tenant_schema_name
       FROM branches
       WHERE id = $1 AND is_active = TRUE`,
      [auth.branchId]
    );
    const branch = branchRes.rows[0];
    if (!branch) {
      res.status(403).json({
        success: false,
        code: 'BRANCH_INACTIVE',
        message: 'Assigned branch is inactive.',
      });
      return;
    }

    req.effectiveBranch = {
      branchId: branch.id,
      branchCode: branch.branch_code,
      branchName: branch.branch_name,
      timezone: branch.timezone,
      tenantSchemaName: branch.tenant_schema_name,
    };

    next();
  } catch (err) {
    next(err);
  }
}
