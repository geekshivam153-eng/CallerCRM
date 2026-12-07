-- =============================================================================
-- Caller CRM Multi-Tenant Branch-Isolated PostgreSQL Schema (23 Core Tables)
-- =============================================================================
-- Uses built-in PostgreSQL 13+ gen_random_uuid() (no extension required).

-- Shared updated_at trigger function
CREATE OR REPLACE FUNCTION set_updated_at_timestamp()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- -----------------------------------------------------------------------------
-- 1. branches (Central Branch Registry)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS branches (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_code         VARCHAR(32) NOT NULL UNIQUE,
    branch_name         VARCHAR(150) NOT NULL,
    address             TEXT NOT NULL,
    city                VARCHAR(100) NOT NULL,
    state               VARCHAR(100) NOT NULL,
    pin_code            VARCHAR(12),
    phone               VARCHAR(20),
    email               VARCHAR(150),
    timezone            VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    tenant_schema_name  VARCHAR(64) UNIQUE,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_branches_active ON branches(is_active);

-- -----------------------------------------------------------------------------
-- 2. branch_settings
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS branch_settings (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id                   UUID NOT NULL UNIQUE REFERENCES branches(id) ON DELETE CASCADE,
    daily_reset_hour            SMALLINT NOT NULL DEFAULT 6 CHECK (daily_reset_hour BETWEEN 0 AND 23),
    daily_reset_minute          SMALLINT NOT NULL DEFAULT 0 CHECK (daily_reset_minute BETWEEN 0 AND 59),
    allow_multi_device_login    BOOLEAN NOT NULL DEFAULT FALSE,
    max_devices_per_caller      SMALLINT NOT NULL DEFAULT 1 CHECK (max_devices_per_caller >= 1),
    auto_distribute_on_import   BOOLEAN NOT NULL DEFAULT FALSE,
    require_approved_attendance BOOLEAN NOT NULL DEFAULT TRUE,
    dnc_override_roles          TEXT[] NOT NULL DEFAULT ARRAY['SUPER_ADMIN', 'BRANCH_ADMIN'],
    working_days                SMALLINT[] NOT NULL DEFAULT ARRAY[1, 2, 3, 4, 5, 6],
    shift_start_time            TIME NOT NULL DEFAULT '09:30:00',
    regular_closing_time        TIME NOT NULL DEFAULT '10:00:00',
    late_closing_time           TIME NOT NULL DEFAULT '11:30:00',
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 3. users_and_roles
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users_and_roles (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id       UUID REFERENCES branches(id) ON DELETE RESTRICT,
    branch_code     VARCHAR(32),
    role            VARCHAR(20) NOT NULL CHECK (role IN ('SUPER_ADMIN', 'BRANCH_ADMIN', 'CALLER')),
    employee_id     VARCHAR(64) UNIQUE,
    email           VARCHAR(150) UNIQUE,
    mobile          VARCHAR(20) UNIQUE,
    full_name       VARCHAR(150) NOT NULL,
    password_hash   TEXT NOT NULL,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at   TIMESTAMPTZ,
    session_revoked_after TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_user_branch_required CHECK (
        (role = 'SUPER_ADMIN') OR (branch_id IS NOT NULL AND branch_code IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_users_branch_role ON users_and_roles(branch_id, role, is_active);

-- -----------------------------------------------------------------------------
-- 4. caller_profiles
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS caller_profiles (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 UUID NOT NULL UNIQUE REFERENCES users_and_roles(id) ON DELETE CASCADE,
    branch_id               UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    branch_code             VARCHAR(32) NOT NULL,
    employee_id             VARCHAR(64) NOT NULL,
    address                 TEXT,
    pin_code                VARCHAR(12),
    joining_date            DATE,
    photo_url               TEXT,
    emergency_contact_name  VARCHAR(150),
    emergency_contact_phone VARCHAR(20),
    daily_call_target       INTEGER NOT NULL DEFAULT 50 CHECK (daily_call_target >= 0),
    is_assignment_eligible  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, employee_id)
);

CREATE INDEX IF NOT EXISTS idx_caller_profiles_branch ON caller_profiles(branch_id, is_assignment_eligible);

-- -----------------------------------------------------------------------------
-- 5. caller_devices
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS caller_devices (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id       UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    caller_id       UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE CASCADE,
    device_id       VARCHAR(128) NOT NULL,
    device_name     VARCHAR(150),
    device_model    VARCHAR(120),
    os_version      VARCHAR(80),
    app_version     VARCHAR(40),
    fcm_token       TEXT,
    is_authorized   BOOLEAN NOT NULL DEFAULT TRUE,
    is_revoked      BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_reason  TEXT,
    revoked_by      UUID REFERENCES users_and_roles(id),
    last_login_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_sync_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (caller_id, device_id)
);

CREATE INDEX IF NOT EXISTS idx_caller_devices_branch_caller ON caller_devices(branch_id, caller_id, is_revoked);

-- -----------------------------------------------------------------------------
-- 6. attendance_locations
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS attendance_locations (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id               UUID NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
    location_name           VARCHAR(150) NOT NULL,
    address                 TEXT NOT NULL,
    maps_link               TEXT,
    latitude                DOUBLE PRECISION NOT NULL,
    longitude               DOUBLE PRECISION NOT NULL,
    allowed_radius_meters   INTEGER NOT NULL DEFAULT 150 CHECK (allowed_radius_meters > 0),
    applicable_working_days SMALLINT[] NOT NULL DEFAULT ARRAY[1, 2, 3, 4, 5, 6],
    start_time              TIME NOT NULL DEFAULT '09:30:00',
    regular_closing_time    TIME NOT NULL DEFAULT '10:00:00',
    late_closing_time       TIME NOT NULL DEFAULT '11:30:00',
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_att_loc_branch ON attendance_locations(branch_id, is_active);

-- -----------------------------------------------------------------------------
-- 7. attendance_records
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS attendance_records (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id               UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    caller_id               UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    location_id             UUID REFERENCES attendance_locations(id),
    attendance_date         DATE NOT NULL,
    submitted_at            TIMESTAMPTZ,
    submitted_lat           DOUBLE PRECISION,
    submitted_lng           DOUBLE PRECISION,
    calculated_distance_m   DOUBLE PRECISION,
    gps_verified            BOOLEAN NOT NULL DEFAULT FALSE,
    internet_verified       BOOLEAN NOT NULL DEFAULT FALSE,
    late_duration_minutes   INTEGER NOT NULL DEFAULT 0 CHECK (late_duration_minutes >= 0),
    exception_granted       BOOLEAN NOT NULL DEFAULT FALSE,
    status                  VARCHAR(32) NOT NULL DEFAULT 'Pending'
        CHECK (status IN ('Pending', 'Present', 'Late Present', 'Rejected / Partially Absent', 'Absent', 'Leave')),
    approved_by             UUID REFERENCES users_and_roles(id),
    approved_at             TIMESTAMPTZ,
    admin_remarks           TEXT,
    device_info             JSONB,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, caller_id, attendance_date)
);

CREATE INDEX IF NOT EXISTS idx_attendance_branch_date ON attendance_records(branch_id, attendance_date, status);

-- -----------------------------------------------------------------------------
-- 8. attendance_approval_history
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS attendance_approval_history (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    attendance_id       UUID NOT NULL REFERENCES attendance_records(id) ON DELETE CASCADE,
    previous_status     VARCHAR(32),
    new_status          VARCHAR(32) NOT NULL,
    changed_by          UUID NOT NULL REFERENCES users_and_roles(id),
    remarks             TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_att_approval_branch ON attendance_approval_history(branch_id, attendance_id);

-- -----------------------------------------------------------------------------
-- 9. leave_requests
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS leave_requests (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    caller_id           UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    leave_type          VARCHAR(40) NOT NULL,
    start_date          DATE NOT NULL,
    end_date            DATE NOT NULL,
    reason              TEXT NOT NULL,
    attachment_url      TEXT,
    status              VARCHAR(20) NOT NULL DEFAULT 'Pending'
        CHECK (status IN ('Pending', 'Approved', 'Rejected', 'Cancelled')),
    reviewed_by         UUID REFERENCES users_and_roles(id),
    reviewed_at         TIMESTAMPTZ,
    reviewer_remarks    TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (end_date >= start_date)
);

CREATE INDEX IF NOT EXISTS idx_leave_branch_caller ON leave_requests(branch_id, caller_id, status);

-- -----------------------------------------------------------------------------
-- 10. customer_import_batches (placed before customers for FK reference)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customer_import_batches (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    uploaded_by         UUID NOT NULL REFERENCES users_and_roles(id),
    original_filename   VARCHAR(255) NOT NULL,
    total_rows          INTEGER NOT NULL DEFAULT 0,
    valid_rows          INTEGER NOT NULL DEFAULT 0,
    duplicate_rows      INTEGER NOT NULL DEFAULT 0,
    invalid_rows        INTEGER NOT NULL DEFAULT 0,
    column_mapping      JSONB NOT NULL DEFAULT '{}'::jsonb,
    status              VARCHAR(24) NOT NULL DEFAULT 'Previewed'
        CHECK (status IN ('Previewed', 'Committed', 'Failed')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 11. customers
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customers (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    import_batch_id     UUID REFERENCES customer_import_batches(id) ON DELETE SET NULL,
    customer_name       VARCHAR(180) NOT NULL,
    mobile_number       VARCHAR(20) NOT NULL,
    alternate_mobile    VARCHAR(20),
    address             TEXT,
    city                VARCHAR(100),
    state               VARCHAR(100),
    pin_code            VARCHAR(12),
    bank_name           VARCHAR(150),
    bank_branch_name    VARCHAR(150),
    custom_fields       JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_dnc              BOOLEAN NOT NULL DEFAULT FALSE,
    dnc_marked_at       TIMESTAMPTZ,
    dnc_overridden_by   UUID REFERENCES users_and_roles(id),
    dnc_overridden_at   TIMESTAMPTZ,
    latest_call_status  VARCHAR(32) NOT NULL DEFAULT 'Not Called'
        CHECK (latest_call_status IN (
            'Not Called', 'Called', 'Connected', 'Not Answered', 'Busy',
            'Switched Off', 'Invalid Number', 'Interested', 'Not Interested',
            'Follow-up Required', 'Wrong Number', 'Do Not Call'
        )),
    last_called_at      TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, mobile_number)
);

CREATE INDEX IF NOT EXISTS idx_customers_branch_status ON customers(branch_id, latest_call_status, is_dnc);

-- -----------------------------------------------------------------------------
-- 12. contact_assignments
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contact_assignments (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    customer_id         UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    caller_id           UUID REFERENCES caller_profiles(id) ON DELETE SET NULL,
    assigned_by         UUID REFERENCES users_and_roles(id),
    assigned_date       DATE NOT NULL DEFAULT CURRENT_DATE,
    assignment_status   VARCHAR(24) NOT NULL DEFAULT 'Assigned'
        CHECK (assignment_status IN ('Unassigned', 'Assigned', 'In Progress', 'Completed', 'Overdue', 'Reassigned')),
    priority_bucket     VARCHAR(24) NOT NULL DEFAULT 'Todays Pending'
        CHECK (priority_bucket IN ('Todays Pending', 'Yesterdays Missed', 'Older Pending', 'Overdue Follow-up', 'Completed')),
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    completed_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_assignments_branch_caller ON contact_assignments(branch_id, caller_id, is_active, assigned_date);
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_assignment_per_customer ON contact_assignments(branch_id, customer_id) WHERE is_active = TRUE;

-- -----------------------------------------------------------------------------
-- 13. assignment_history
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS assignment_history (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    customer_id         UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    assignment_id       UUID REFERENCES contact_assignments(id) ON DELETE SET NULL,
    from_caller_id      UUID REFERENCES caller_profiles(id),
    to_caller_id        UUID REFERENCES caller_profiles(id),
    action_type         VARCHAR(32) NOT NULL CHECK (action_type IN ('AUTO_ASSIGN', 'MANUAL_ASSIGN', 'REASSIGN', 'UNASSIGN', 'CRON_FLAG_OVERDUE')),
    performed_by        UUID REFERENCES users_and_roles(id),
    remarks             TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_assignment_history_branch ON assignment_history(branch_id, customer_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- 14. calling_history (Append-only immutable audit of every call attempt)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS calling_history (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id               UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    customer_id             UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    assignment_id           UUID REFERENCES contact_assignments(id) ON DELETE SET NULL,
    caller_id               UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    client_mutation_id      UUID NOT NULL,
    call_status             VARCHAR(32) NOT NULL CHECK (call_status IN (
        'Not Called', 'Called', 'Connected', 'Not Answered', 'Busy',
        'Switched Off', 'Invalid Number', 'Interested', 'Not Interested',
        'Follow-up Required', 'Wrong Number', 'Do Not Call'
    )),
    call_started_at         TIMESTAMPTZ NOT NULL,
    call_ended_at           TIMESTAMPTZ,
    duration_seconds        INTEGER NOT NULL DEFAULT 0 CHECK (duration_seconds >= 0),
    duration_source         VARCHAR(24) NOT NULL DEFAULT 'SYSTEM_STATE'
        CHECK (duration_source IN ('SYSTEM_STATE', 'MANUAL_FALLBACK')),
    notes                   TEXT,
    created_offline         BOOLEAN NOT NULL DEFAULT FALSE,
    synced_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, caller_id, client_mutation_id)
);

CREATE INDEX IF NOT EXISTS idx_calling_history_branch_caller ON calling_history(branch_id, caller_id, call_started_at DESC);

-- -----------------------------------------------------------------------------
-- 15. customer_feedback
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customer_feedback (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    calling_history_id  UUID NOT NULL REFERENCES calling_history(id) ON DELETE CASCADE,
    customer_id         UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    caller_id           UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    was_picked_up       BOOLEAN NOT NULL,
    customer_response   VARCHAR(48)
        CHECK (customer_response IS NULL OR customer_response IN (
            'Positive / Interested', 'Asked to Call Later', 'Not Interested',
            'Requested More Information', 'Already Associated', 'Other'
        )),
    remarks             TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_feedback_branch_customer ON customer_feedback(branch_id, customer_id);

-- -----------------------------------------------------------------------------
-- 16. follow_ups
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS follow_ups (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    customer_id         UUID NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    caller_id           UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    calling_history_id  UUID REFERENCES calling_history(id) ON DELETE SET NULL,
    scheduled_at        TIMESTAMPTZ NOT NULL,
    preset_label        VARCHAR(32),
    notes               TEXT,
    status              VARCHAR(20) NOT NULL DEFAULT 'Scheduled'
        CHECK (status IN ('Scheduled', 'Due', 'Completed', 'Missed', 'Cancelled', 'Rescheduled')),
    completed_at        TIMESTAMPTZ,
    admin_notified      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_follow_ups_branch_due ON follow_ups(branch_id, caller_id, status, scheduled_at);

-- -----------------------------------------------------------------------------
-- 17. bank_verification_links
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bank_verification_links (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id       UUID REFERENCES branches(id) ON DELETE CASCADE,
    bank_name       VARCHAR(150) NOT NULL,
    verification_url TEXT NOT NULL,
    description     TEXT,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_by      UUID NOT NULL REFERENCES users_and_roles(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_bank_links_branch ON bank_verification_links(branch_id, is_active);

-- -----------------------------------------------------------------------------
-- 18. bank_branch_directory
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bank_branch_directory (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bank_name       VARCHAR(150) NOT NULL,
    branch_name     VARCHAR(150) NOT NULL,
    ifsc_code       VARCHAR(16) NOT NULL UNIQUE,
    address         TEXT NOT NULL,
    city            VARCHAR(100) NOT NULL,
    state           VARCHAR(100) NOT NULL,
    pin_code        VARCHAR(12) NOT NULL,
    contact_phone   VARCHAR(32),
    contact_email   VARCHAR(150),
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_bank_dir_pincode ON bank_branch_directory(pin_code);

-- -----------------------------------------------------------------------------
-- 19. notifications
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notifications (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id       UUID REFERENCES branches(id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    message         TEXT NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    target_scope    VARCHAR(24) NOT NULL CHECK (target_scope IN ('ALL_BRANCHES', 'SELECTED_BRANCHES', 'SELECTED_CALLERS')),
    target_branch_ids UUID[] DEFAULT ARRAY[]::uuid[],
    target_caller_ids UUID[] DEFAULT ARRAY[]::uuid[],
    action_url      TEXT,
    scheduled_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at      TIMESTAMPTZ,
    created_by      UUID REFERENCES users_and_roles(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 20. notification_recipients_logs
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notification_recipients_logs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id           UUID NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
    notification_id     UUID NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
    caller_id           UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE CASCADE,
    delivery_status     VARCHAR(20) NOT NULL DEFAULT 'Pending'
        CHECK (delivery_status IN ('Pending', 'Queued', 'Sent', 'Delivered', 'Opened', 'Failed')),
    fcm_message_id      VARCHAR(200),
    sent_at             TIMESTAMPTZ,
    delivered_at        TIMESTAMPTZ,
    opened_at           TIMESTAMPTZ,
    failure_reason      TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (notification_id, caller_id)
);

CREATE INDEX IF NOT EXISTS idx_notif_logs_branch_caller ON notification_recipients_logs(branch_id, caller_id, delivery_status);

-- -----------------------------------------------------------------------------
-- 21. caller_performance_summaries
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS caller_performance_summaries (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id               UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    caller_id               UUID NOT NULL REFERENCES caller_profiles(id) ON DELETE RESTRICT,
    summary_date            DATE NOT NULL,
    total_assigned          INTEGER NOT NULL DEFAULT 0,
    total_attempted         INTEGER NOT NULL DEFAULT 0,
    total_completed         INTEGER NOT NULL DEFAULT 0,
    total_connected         INTEGER NOT NULL DEFAULT 0,
    total_talk_time_seconds INTEGER NOT NULL DEFAULT 0,
    avg_duration_seconds    INTEGER NOT NULL DEFAULT 0,
    follow_ups_scheduled    INTEGER NOT NULL DEFAULT 0,
    follow_ups_completed    INTEGER NOT NULL DEFAULT 0,
    positive_conversions    INTEGER NOT NULL DEFAULT 0,
    daily_target            INTEGER NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, caller_id, summary_date)
);

CREATE INDEX IF NOT EXISTS idx_perf_branch_date ON caller_performance_summaries(branch_id, summary_date);

-- -----------------------------------------------------------------------------
-- 22. audit_logs
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS audit_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id       UUID REFERENCES branches(id) ON DELETE SET NULL,
    actor_user_id   UUID REFERENCES users_and_roles(id) ON DELETE SET NULL,
    actor_role      VARCHAR(20),
    action          VARCHAR(100) NOT NULL,
    entity_type     VARCHAR(80) NOT NULL,
    entity_id       VARCHAR(80),
    metadata        JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip_address      VARCHAR(64),
    user_agent      TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_branch_created ON audit_logs(branch_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- 23. scheduled_job_execution_logs
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS scheduled_job_execution_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_name        VARCHAR(100) NOT NULL,
    branch_id       UUID REFERENCES branches(id) ON DELETE SET NULL,
    execution_date  DATE NOT NULL,
    status          VARCHAR(24) NOT NULL CHECK (status IN ('STARTED', 'SUCCESS', 'FAILED', 'ROLLED_BACK')),
    records_processed INTEGER NOT NULL DEFAULT 0,
    error_message   TEXT,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at     TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_job_logs_date_branch ON scheduled_job_execution_logs(execution_date, branch_id);

-- Attach updated_at triggers to mutable tables
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'branches', 'branch_settings', 'users_and_roles', 'caller_profiles',
        'caller_devices', 'attendance_locations', 'attendance_records',
        'leave_requests', 'customer_import_batches', 'customers',
        'contact_assignments', 'follow_ups', 'bank_verification_links',
        'bank_branch_directory', 'notifications', 'notification_recipients_logs',
        'caller_performance_summaries'
    ]
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_%I_updated_at ON %I;', tbl, tbl);
        EXECUTE format(
            'CREATE TRIGGER trg_%I_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION set_updated_at_timestamp();',
            tbl, tbl
        );
    END LOOP;
END $$;
