ALTER TABLE arohi_action_approvals ADD COLUMN target TEXT;
ALTER TABLE arohi_action_approvals ADD COLUMN parameters_json TEXT;
ALTER TABLE arohi_action_approvals ADD COLUMN parameters_hash TEXT;
ALTER TABLE arohi_action_approvals ADD COLUMN expires_at TEXT;
ALTER TABLE arohi_action_approvals ADD COLUMN consumed_at TEXT;

-- Legacy pending approvals were not bound to immutable action parameters.
-- Expire them rather than allowing a decision based on incomplete records.
UPDATE arohi_action_approvals SET status = 'expired' WHERE status = 'pending';
