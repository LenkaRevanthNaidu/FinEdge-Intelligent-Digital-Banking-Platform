-- For the administrator's audit page: newest first, for all records or for one action.
-- V4 already has the indexes for one person and for one record.
CREATE INDEX ix_audit_logs_created ON audit_logs (created_at, id);
CREATE INDEX ix_audit_logs_action ON audit_logs (action, created_at);
