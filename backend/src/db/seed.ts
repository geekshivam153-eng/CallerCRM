import bcrypt from 'bcryptjs';
import { closePool, withCentralTransaction } from './pool';

export async function seedDatabase() {
  const defaultPasswordHash = await bcrypt.hash('Caller@123', 10);
  const adminPasswordHash = await bcrypt.hash('Admin@1234', 10);

  await withCentralTransaction(async (client) => {
    // Ensure maps_link column exists on existing local DBs
    await client.query(`ALTER TABLE attendance_locations ADD COLUMN IF NOT EXISTS maps_link TEXT`);

    // 1. Branch
    const branchRes = await client.query<{ id: string }>(
      `INSERT INTO branches (branch_code, branch_name, address, city, state, pin_code, phone, email, timezone)
       VALUES ('BR-HQ-01', 'Kanpur HQ Branch', 'Kakadeo / Swaroop Nagar Hub, Kanpur', 'Kanpur', 'Uttar Pradesh', '208025', '+91-512-4000100', 'hq@callercrm.local', 'Asia/Kolkata')
       ON CONFLICT (branch_code) DO UPDATE SET
         branch_name = EXCLUDED.branch_name,
         address = EXCLUDED.address,
         city = EXCLUDED.city,
         state = EXCLUDED.state
       RETURNING id`
    );
    const branchId = branchRes.rows[0].id;

    // 2. Branch Settings
    await client.query(
      `INSERT INTO branch_settings (branch_id, daily_reset_hour, daily_reset_minute, allow_multi_device_login)
       VALUES ($1, 6, 0, FALSE)
       ON CONFLICT (branch_id) DO NOTHING`,
      [branchId]
    );

    // 3. Geofenced Attendance Location (User-specified coordinates & Google Maps link)
    const existingLoc = await client.query<{ id: string }>(
      `SELECT id FROM attendance_locations WHERE branch_id = $1 LIMIT 1`,
      [branchId]
    );
    if (existingLoc.rows[0]) {
      await client.query(
        `UPDATE attendance_locations
         SET location_name = 'Kanpur Branch Office',
             address = 'Mapped Branch Geofence, Kanpur, UP',
             maps_link = 'https://maps.app.goo.gl/yKYr16krcc5zaMS86',
             latitude = 26.479065642147326,
             longitude = 80.30022267551946,
             allowed_radius_meters = 200,
             applicable_working_days = ARRAY[1, 2, 3, 4, 5, 6],
             start_time = '09:30:00',
             regular_closing_time = '10:00:00',
             late_closing_time = '11:30:00',
             is_active = TRUE
         WHERE id = $1`,
        [existingLoc.rows[0].id]
      );
    } else {
      await client.query(
        `INSERT INTO attendance_locations (
           branch_id, location_name, address, maps_link, latitude, longitude,
           allowed_radius_meters, applicable_working_days, start_time, regular_closing_time, late_closing_time
         ) VALUES (
           $1, 'Kanpur Branch Office', 'Mapped Branch Geofence, Kanpur, UP',
           'https://maps.app.goo.gl/yKYr16krcc5zaMS86',
           26.479065642147326, 80.30022267551946, 200,
           ARRAY[1, 2, 3, 4, 5, 6], '09:30:00', '10:00:00', '11:30:00'
         )`,
        [branchId]
      );
    }

    // 4. Super Admin
    const saRes = await client.query<{ id: string }>(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES (NULL, NULL, 'SUPER_ADMIN', 'SA-001', 'superadmin@callercrm.local', '9000000001', 'System Super Admin', $1)
       ON CONFLICT (employee_id) DO UPDATE SET full_name = EXCLUDED.full_name
       RETURNING id`,
      [adminPasswordHash]
    );
    const superAdminId = saRes.rows[0].id;

    // 5. Branch Admin
    const baRes = await client.query<{ id: string }>(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES ($1, 'BR-HQ-01', 'BRANCH_ADMIN', 'BA-101', 'branchadmin@callercrm.local', '9000000002', 'Kanpur Branch Admin', $2)
       ON CONFLICT (employee_id) DO UPDATE SET full_name = EXCLUDED.full_name
       RETURNING id`,
      [branchId, adminPasswordHash]
    );
    const branchAdminId = baRes.rows[0].id;

    // 6. Primary Caller: Mansi (EMP-101)
    const mansiUserRes = await client.query<{ id: string }>(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES ($1, 'BR-HQ-01', 'CALLER', 'EMP-101', 'mansi@callercrm.local', '9000000101', 'Mansi', $2)
       ON CONFLICT (employee_id) DO UPDATE SET
         full_name = EXCLUDED.full_name,
         email = EXCLUDED.email
       RETURNING id`,
      [branchId, defaultPasswordHash]
    );
    const mansiUserId = mansiUserRes.rows[0].id;

    const mansiProfileRes = await client.query<{ id: string }>(
      `INSERT INTO caller_profiles (user_id, branch_id, branch_code, employee_id, address, pin_code, joining_date, daily_call_target)
       VALUES ($1, $2, 'BR-HQ-01', 'EMP-101', 'Swaroop Nagar, Kanpur', '208002', '2025-04-01', 30)
       ON CONFLICT (user_id) DO UPDATE SET daily_call_target = 30
       RETURNING id`,
      [mansiUserId, branchId]
    );
    const mansiCallerId = mansiProfileRes.rows[0].id;

    // 7. Second Caller: Aarav Verma (EMP-102) so Admins see multiple team members
    const aaravUserRes = await client.query<{ id: string }>(
      `INSERT INTO users_and_roles (branch_id, branch_code, role, employee_id, email, mobile, full_name, password_hash)
       VALUES ($1, 'BR-HQ-01', 'CALLER', 'EMP-102', 'aarav@callercrm.local', '9000000102', 'Aarav Verma', $2)
       ON CONFLICT (employee_id) DO UPDATE SET full_name = EXCLUDED.full_name
       RETURNING id`,
      [branchId, defaultPasswordHash]
    );
    const aaravUserId = aaravUserRes.rows[0].id;

    const aaravProfileRes = await client.query<{ id: string }>(
      `INSERT INTO caller_profiles (user_id, branch_id, branch_code, employee_id, address, pin_code, joining_date, daily_call_target)
       VALUES ($1, $2, 'BR-HQ-01', 'EMP-102', 'Civil Lines, Kanpur', '208001', '2025-06-15', 30)
       ON CONFLICT (user_id) DO NOTHING
       RETURNING id`,
      [aaravUserId, branchId]
    );
    const aaravCallerId =
      aaravProfileRes.rows[0]?.id ??
      (
        await client.query<{ id: string }>(
          `SELECT id FROM caller_profiles WHERE user_id = $1`,
          [aaravUserId]
        )
      ).rows[0].id;

    // 8. Sample Customers + Assignments for Mansi (EMP-101)
    const sampleCustomers = [
      {
        name: 'Rajesh Kumar Gupta',
        mobile: '9839011223',
        alt: '9839011224',
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208002',
        bank: 'State Bank of India',
        branch: 'Swaroop Nagar',
        status: 'Follow-up Required',
        bucket: 'Overdue Follow-up',
        assignmentStatus: 'Overdue',
        notes: 'Requested home loan rate comparison and EMI sheet.',
        calledHoursAgo: 5,
      },
      {
        name: 'Priya Singhania',
        mobile: '9839122334',
        alt: null,
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208001',
        bank: 'HDFC Bank',
        branch: 'Civil Lines',
        status: 'Not Called',
        bucket: 'Todays Pending',
        assignmentStatus: 'Assigned',
        notes: 'New inbound credit card & personal loan inquiry.',
        calledHoursAgo: null,
      },
      {
        name: 'Vikramaditya Mishra',
        mobile: '9839233445',
        alt: '9839233440',
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208025',
        bank: 'ICICI Bank',
        branch: 'Kakadeo',
        status: 'Not Answered',
        bucket: 'Yesterdays Missed',
        assignmentStatus: 'In Progress',
        notes: 'Ring no answer yesterday evening; retry morning.',
        calledHoursAgo: 26,
      },
      {
        name: 'Sunita Agarwal',
        mobile: '9839344556',
        alt: null,
        city: 'Lucknow',
        state: 'Uttar Pradesh',
        pin: '226001',
        bank: 'Axis Bank',
        branch: 'Hazratganj',
        status: 'Not Called',
        bucket: 'Older Pending',
        assignmentStatus: 'Assigned',
        notes: 'Business OD renewal lead.',
        calledHoursAgo: null,
      },
      {
        name: 'Ankit Tiwari',
        mobile: '9839455667',
        alt: null,
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208012',
        bank: 'Punjab National Bank',
        branch: 'Govind Nagar',
        status: 'Interested',
        bucket: 'Completed',
        assignmentStatus: 'Completed',
        notes: 'Agreed for document pickup and KYC verification.',
        calledHoursAgo: 2,
      },
      {
        name: 'Neha Chaturvedi',
        mobile: '9839566778',
        alt: null,
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208005',
        bank: 'Kotak Mahindra Bank',
        branch: 'Mall Road',
        status: 'Connected',
        bucket: 'Completed',
        assignmentStatus: 'Completed',
        notes: 'Shared bank verification portal link; confirmed details.',
        calledHoursAgo: 3,
      },
      {
        name: 'Deepak Malhotra',
        mobile: '9839677889',
        alt: null,
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208014',
        bank: 'Bank of Baroda',
        branch: 'Kidwai Nagar',
        status: 'Not Called',
        bucket: 'Todays Pending',
        assignmentStatus: 'Assigned',
        notes: 'Auto loan balance transfer inquiry.',
        calledHoursAgo: null,
      },
      {
        name: 'Kavita Saxena',
        mobile: '9839788990',
        alt: null,
        city: 'Kanpur',
        state: 'Uttar Pradesh',
        pin: '208002',
        bank: 'Union Bank of India',
        branch: 'Tilak Nagar',
        status: 'Busy',
        bucket: 'Todays Pending',
        assignmentStatus: 'In Progress',
        notes: 'Line was busy during first attempt.',
        calledHoursAgo: 1,
      },
    ];

    const customerIds: Record<string, string> = {};
    for (const c of sampleCustomers) {
      const custRes = await client.query<{ id: string }>(
        `INSERT INTO customers (
           branch_id, customer_name, mobile_number, alternate_mobile,
           city, state, pin_code, bank_name, bank_branch_name,
           latest_call_status, last_called_at, custom_fields
         ) VALUES (
           $1, $2, $3, $4, $5, $6, $7, $8, $9, $10,
           CASE WHEN $11::int IS NULL THEN NULL ELSE NOW() - ($11::int * INTERVAL '1 hour') END,
           $12::jsonb
         )
         ON CONFLICT (branch_id, mobile_number) DO UPDATE SET
           customer_name = EXCLUDED.customer_name
         RETURNING id`,
        [
          branchId,
          c.name,
          c.mobile,
          c.alt,
          c.city,
          c.state,
          c.pin,
          c.bank,
          c.branch,
          c.status,
          c.calledHoursAgo,
          JSON.stringify({ notes: c.notes }),
        ]
      );
      const custId = custRes.rows[0].id;
      customerIds[c.mobile] = custId;

      const existingAssign = await client.query<{ id: string }>(
        `SELECT id FROM contact_assignments WHERE branch_id = $1 AND customer_id = $2 AND is_active = TRUE`,
        [branchId, custId]
      );
      if (!existingAssign.rows[0]) {
        const completedAt = c.bucket === 'Completed' ? new Date().toISOString() : null;
        const assignRes = await client.query<{ id: string }>(
          `INSERT INTO contact_assignments (
             branch_id, customer_id, caller_id, assigned_by, assigned_date,
             assignment_status, priority_bucket, is_active,
             completed_at
           ) VALUES (
             $1, $2, $3, $4, CURRENT_DATE,
             $5, $6, TRUE,
             $7::timestamptz
           ) RETURNING id`,
          [branchId, custId, mansiCallerId, branchAdminId, c.assignmentStatus, c.bucket, completedAt]
        );
        await client.query(
          `INSERT INTO assignment_history (branch_id, customer_id, assignment_id, to_caller_id, action_type, performed_by, remarks)
           VALUES ($1, $2, $3, $4, 'AUTO_ASSIGN', $5, 'Initial seeded assignment')`,
          [branchId, custId, assignRes.rows[0].id, mansiCallerId, branchAdminId]
        );
      }
    }

    // 9. Sample Calling History (only if Mansi has none yet)
    const callCountRes = await client.query<{ count: string }>(
      `SELECT COUNT(*)::text AS count FROM calling_history WHERE branch_id = $1 AND caller_id = $2`,
      [branchId, mansiCallerId]
    );
    if (Number(callCountRes.rows[0].count) === 0) {
      const sampleCalls = [
        {
          mobile: '9839011223',
          status: 'Follow-up Required',
          hoursAgo: 5,
          duration: 215,
          notes: 'Customer asked to call back with revised interest rate.',
        },
        {
          mobile: '9839455667',
          status: 'Interested',
          hoursAgo: 2,
          duration: 342,
          notes: 'Positive discussion. Ready for KYC submission.',
        },
        {
          mobile: '9839566778',
          status: 'Connected',
          hoursAgo: 3,
          duration: 164,
          notes: 'Verified bank details and shared verification link.',
        },
        {
          mobile: '9839233445',
          status: 'Not Answered',
          hoursAgo: 26,
          duration: 28,
          notes: 'No answer after 4 rings.',
        },
        {
          mobile: '9839788990',
          status: 'Busy',
          hoursAgo: 1,
          duration: 14,
          notes: 'Subscriber busy.',
        },
      ];
      for (const sc of sampleCalls) {
        const custId = customerIds[sc.mobile];
        if (!custId) continue;
        await client.query(
          `INSERT INTO calling_history (
             branch_id, customer_id, caller_id, client_mutation_id, call_status,
             call_started_at, call_ended_at, duration_seconds, duration_source, notes
           ) VALUES (
             $1, $2, $3, gen_random_uuid(), $4,
             NOW() - ($5::int * INTERVAL '1 hour'),
             NOW() - ($5::int * INTERVAL '1 hour') + ($6::int * INTERVAL '1 second'),
             $6, 'SYSTEM_STATE', $7
           )`,
          [branchId, custId, mansiCallerId, sc.status, sc.hoursAgo, sc.duration, sc.notes]
        );
      }
    }

    // 10. Sample Follow-Ups
    const fuCountRes = await client.query<{ count: string }>(
      `SELECT COUNT(*)::text AS count FROM follow_ups WHERE branch_id = $1 AND caller_id = $2`,
      [branchId, mansiCallerId]
    );
    if (Number(fuCountRes.rows[0].count) === 0) {
      await client.query(
        `INSERT INTO follow_ups (branch_id, customer_id, caller_id, scheduled_at, preset_label, notes, status)
         VALUES
           ($1, $2, $3, NOW() - INTERVAL '30 minutes', '30 Minutes', 'Overdue callback: share SBI vs HDFC EMI chart', 'Due'),
           ($1, $4, $3, NOW() + INTERVAL '2 hours', '2 Hours', 'Retry Vikramaditya after afternoon break', 'Scheduled')`,
        [branchId, customerIds['9839011223'], mansiCallerId, customerIds['9839233445']]
      );
    }

    // 11. Sample Leave Requests in current month + upcoming request for admin testing
    const leaveCountRes = await client.query<{ count: string }>(
      `SELECT COUNT(*)::text AS count FROM leave_requests WHERE branch_id = $1`,
      [branchId]
    );
    if (Number(leaveCountRes.rows[0].count) === 0) {
      await client.query(
        `INSERT INTO leave_requests (
           branch_id, caller_id, leave_type, start_date, end_date, reason, status, reviewed_by, reviewed_at, reviewer_remarks
         ) VALUES
           (
             $1, $2, 'Casual Leave',
             date_trunc('month', CURRENT_DATE)::date + 1,
             date_trunc('month', CURRENT_DATE)::date + 1,
             'Family personal errand',
             'Approved', $4, NOW() - INTERVAL '2 days', 'Approved by Branch Admin'
           ),
           (
             $1, $2, 'Medical Leave',
             CURRENT_DATE + 4,
             CURRENT_DATE + 5,
             'Scheduled dental follow-up',
             'Pending', NULL, NULL, NULL
           ),
           (
             $1, $3, 'Casual Leave',
             CURRENT_DATE + 2,
             CURRENT_DATE + 2,
             'Outstation family function',
             'Pending', NULL, NULL, NULL
           )`,
        [branchId, mansiCallerId, aaravCallerId, branchAdminId]
      );
    }

    // 12. Sample Pending Attendance for Aarav so Admins have daily approval item immediately
    await client.query(
      `INSERT INTO attendance_records (
         branch_id, caller_id, attendance_date, submitted_at, submitted_lat, submitted_lng,
         calculated_distance_m, gps_verified, internet_verified, late_duration_minutes, status
       ) VALUES (
         $1, $2, CURRENT_DATE, NOW() - INTERVAL '1 hour', 26.47910, 80.30025,
         12.4, TRUE, TRUE, 18, 'Pending'
       )
       ON CONFLICT (branch_id, caller_id, attendance_date) DO NOTHING`,
      [branchId, aaravCallerId]
    );

    // 13. Sample Bank Verification Links & Directory
    const linkCountRes = await client.query<{ count: string }>(
      `SELECT COUNT(*)::text AS count FROM bank_verification_links`
    );
    if (Number(linkCountRes.rows[0].count) === 0) {
      await client.query(
        `INSERT INTO bank_verification_links (branch_id, bank_name, verification_url, description, is_active, created_by)
         VALUES
           (NULL, 'RBI / CKYC Verification Portal', 'https://www.ckycindia.in', 'Central KYC verification portal', TRUE, $1),
           ($2, 'SBI Home Loan Portal', 'https://homeloans.sbi', 'Verify SBI applicant eligibility & rates', TRUE, $1)`,
        [superAdminId, branchId]
      );
    }

    // 14. Sample Notification
    const notifCountRes = await client.query<{ count: string }>(
      `SELECT COUNT(*)::text AS count FROM notifications WHERE branch_id = $1`,
      [branchId]
    );
    if (Number(notifCountRes.rows[0].count) === 0) {
      const notifRes = await client.query<{ id: string }>(
        `INSERT INTO notifications (branch_id, title, message, notification_type, target_scope, target_branch_ids, created_by)
         VALUES ($1, 'Morning Shift & Geofence Active', 'Attendance is enabled only inside Kanpur Branch Office geofence (200m).', 'ANNOUNCEMENT', 'SELECTED_BRANCHES', ARRAY[$1]::uuid[], $2)
         RETURNING id`,
        [branchId, branchAdminId]
      );
      await client.query(
        `INSERT INTO notification_recipients_logs (branch_id, notification_id, caller_id, delivery_status, sent_at)
         VALUES ($1, $2, $3, 'Sent', NOW())`,
        [branchId, notifRes.rows[0].id, mansiCallerId]
      );
    }
  });

  console.log('Seed complete. Mansi (EMP-101 / Caller@123), Branch Admin (BA-101 / Admin@1234), Super Admin (SA-001 / Admin@1234)');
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
