-- Report and block (App Store guideline 1.2, Google Play user-generated content policy):
-- signed-in users report objectionable content or accounts, admins review the reports, and users
-- block accounts they no longer want to see or hear from.

-- target_id is the reported seek, product, comment, message, manufacturer or user. It is not a
-- foreign key on purpose: the report must outlive the content an admin takes down.
-- reported_user_id is the target's author/owner when the report was made.
-- target_preview is a short snapshot (comment/message text, title or name) so the admin queue
-- still shows what was reported after it is removed.
CREATE TABLE content_reports (
    id               VARCHAR(64)  PRIMARY KEY,
    reporter_id      VARCHAR(64)  NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_type      VARCHAR(16)  NOT NULL
        CHECK (target_type IN ('SEEK', 'PRODUCT', 'COMMENT', 'MESSAGE', 'MANUFACTURER', 'USER')),
    target_id        VARCHAR(64)  NOT NULL,
    reported_user_id VARCHAR(64)  REFERENCES users (id) ON DELETE SET NULL,
    target_preview   VARCHAR(300),
    reason           VARCHAR(16)  NOT NULL
        CHECK (reason IN ('SPAM', 'SCAM', 'OFFENSIVE', 'INAPPROPRIATE', 'IP', 'OTHER')),
    details          VARCHAR(1000),
    status           VARCHAR(16)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    action           VARCHAR(16)  NOT NULL DEFAULT 'NONE' CHECK (action IN ('NONE', 'CONTENT_REMOVED')),
    admin_note       TEXT,
    reviewed_by      VARCHAR(64),
    reviewed_at      TIMESTAMP WITH TIME ZONE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_content_reports_status_created ON content_reports (status, created_at DESC);
CREATE INDEX idx_content_reports_target ON content_reports (target_type, target_id);
-- One open report per reporter and target; a new one may follow once it was handled.
CREATE UNIQUE INDEX uq_content_reports_open
    ON content_reports (reporter_id, target_type, target_id) WHERE status = 'OPEN';

-- One-way: blocker_id no longer sees comments from, or exchanges messages with, blocked_id.
CREATE TABLE user_blocks (
    id         VARCHAR(64) PRIMARY KEY,
    blocker_id VARCHAR(64) NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id VARCHAR(64) NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_blocks_pair UNIQUE (blocker_id, blocked_id),
    CONSTRAINT chk_user_blocks_not_self CHECK (blocker_id <> blocked_id)
);
CREATE INDEX idx_user_blocks_blocked ON user_blocks (blocked_id);

-- Backend-only tables, like V26: no direct client access (see docs/BACKEND_TABLE_ACCESS.md).
DO $migration$
DECLARE
    table_name text;
    role_name text;
BEGIN
    FOREACH table_name IN ARRAY ARRAY['content_reports', 'user_blocks'] LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', table_name);
        EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM PUBLIC', table_name);
        FOREACH role_name IN ARRAY ARRAY['anon', 'authenticated'] LOOP
            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = role_name) THEN
                EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM %I', table_name, role_name);
            END IF;
        END LOOP;
    END LOOP;
END
$migration$;
