-- The CEO explicitly selected the one-time permanent authorization policy.
-- Seed only bounded text-task and employee-delegation grants. External app actions
-- and access to another tenant's private data are never included in these grants.
INSERT INTO arohi_permission_grants (grant_id, permission_key, scope, limits_json, created_by)
SELECT 'grant_ceo_default_ai_text_tasks',
       'ai_text_tasks',
       'all_tenants_private_data_isolated',
       '{"daily_task_limit":50,"max_task_chars":4160,"external_actions":false,"data_access":"tenant_scoped_only"}',
       'primary-owner'
WHERE NOT EXISTS (
  SELECT 1 FROM arohi_permission_grants
  WHERE permission_key = 'ai_text_tasks'
    AND revoked_at IS NULL
    AND (expires_at IS NULL OR expires_at > strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

INSERT INTO arohi_permission_grants (grant_id, permission_key, scope, limits_json, created_by)
SELECT 'grant_ceo_default_employee_delegation',
       'employee_delegation',
       'all_tenants_private_data_isolated',
       '{"daily_task_limit":50,"max_task_chars":4160,"external_actions":false,"data_access":"tenant_scoped_only"}',
       'primary-owner'
WHERE NOT EXISTS (
  SELECT 1 FROM arohi_permission_grants
  WHERE permission_key = 'employee_delegation'
    AND revoked_at IS NULL
    AND (expires_at IS NULL OR expires_at > strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

-- The CEO approved the bounded AI Employee workspace for invited accounts.
-- Keep app_control disabled: external app actions are not enabled by this grant.
INSERT INTO arohi_feature_flags (feature_key, enabled, updated_by)
VALUES ('employee_beta', 1, 'primary-owner')
ON CONFLICT(feature_key) DO UPDATE SET
  enabled = 1,
  updated_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now'),
  updated_by = 'primary-owner';
