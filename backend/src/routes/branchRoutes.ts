import { Router } from 'express';
import { query } from '../db/pool';
import { authenticate, enforceBranchIsolation, requireRole } from '../middleware/authMiddleware';

export const branchRouter = Router();

/**
 * Super Admin Branch Selection Dashboard feed.
 * Returns one card summary per branch with live caller, attendance, contact, and follow-up counts.
 */
branchRouter.get('/', authenticate, requireRole('SUPER_ADMIN'), async (_req, res, next) => {
  try {
    const result = await query(
      `SELECT
          b.id AS branch_id,
          b.branch_code,
          b.branch_name,
          b.address,
          b.city,
          b.state,
          b.timezone,
          b.is_active,
          (SELECT COUNT(*)::int FROM caller_profiles cp
           JOIN users_and_roles u ON u.id = cp.user_id
           WHERE cp.branch_id = b.id AND u.is_active = TRUE) AS total_registered_callers,
          (SELECT COUNT(*)::int FROM attendance_records ar
           WHERE ar.branch_id = b.id AND ar.attendance_date = CURRENT_DATE
             AND ar.status IN ('Present', 'Late Present')) AS today_present_callers,
          (SELECT COUNT(*)::int FROM attendance_records ar
           WHERE ar.branch_id = b.id AND ar.attendance_date = CURRENT_DATE
             AND ar.status = 'Absent') AS today_absent_callers,
          (SELECT COUNT(*)::int FROM contact_assignments ca
           WHERE ca.branch_id = b.id AND ca.is_active = TRUE AND ca.caller_id IS NOT NULL) AS total_assigned_contacts,
          (SELECT COUNT(*)::int FROM calling_history ch
           WHERE ch.branch_id = b.id AND ch.call_started_at::date = CURRENT_DATE) AS calls_completed_today,
          (SELECT COUNT(*)::int FROM follow_ups fu
           WHERE fu.branch_id = b.id AND fu.status IN ('Scheduled', 'Due')) AS pending_follow_ups
       FROM branches b
       ORDER BY b.branch_name ASC`
    );

    res.json({ success: true, data: result.rows });
  } catch (err) {
    next(err);
  }
});

/**
 * Isolated single-branch overview (accessible by Super Admin or that branch's Branch Admin).
 */
branchRouter.get(
  '/:branchCode/summary',
  authenticate,
  requireRole('SUPER_ADMIN', 'BRANCH_ADMIN'),
  enforceBranchIsolation,
  async (req, res, next) => {
    try {
      const branch = req.effectiveBranch!;
      const result = await query(
        `SELECT
            b.id AS branch_id,
            b.branch_code,
            b.branch_name,
            b.address,
            b.timezone,
            (SELECT COUNT(*)::int FROM caller_profiles cp WHERE cp.branch_id = b.id) AS total_registered_callers,
            (SELECT COUNT(*)::int FROM attendance_records ar
             WHERE ar.branch_id = b.id AND ar.attendance_date = CURRENT_DATE
               AND ar.status IN ('Present', 'Late Present')) AS today_present_callers,
            (SELECT COUNT(*)::int FROM contact_assignments ca
             WHERE ca.branch_id = b.id AND ca.is_active = TRUE AND ca.caller_id IS NOT NULL) AS total_assigned_contacts,
            (SELECT COUNT(*)::int FROM follow_ups fu
             WHERE fu.branch_id = b.id AND fu.status IN ('Scheduled', 'Due')) AS pending_follow_ups
         FROM branches b
         WHERE b.id = $1`,
        [branch.branchId]
      );

      res.json({ success: true, data: result.rows[0] });
    } catch (err) {
      next(err);
    }
  }
);
