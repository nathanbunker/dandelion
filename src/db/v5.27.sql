-- 5.42.0: Claude account per project. See docs/plans/Agent Accounts.md.
-- Additive only: every new column is nullable, so 5.41.x keeps running on the migrated schema.
-- Must be applied before deploying 5.42.x.

-- The named accounts an agent session can run in. Only a key and a name: never a sign-in, a token
-- or a folder. The PC's own config maps each key to a Claude settings folder.
CREATE TABLE agent_account (
  account_key VARCHAR(30) NOT NULL,
  display_name VARCHAR(60) NOT NULL,
  active CHAR(1) NOT NULL DEFAULT 'Y',
  sort_order INT NOT NULL DEFAULT 0,
  PRIMARY KEY (account_key)
);
INSERT INTO agent_account (account_key, display_name, active, sort_order) VALUES
  ('personal', 'Personal', 'Y', 1),
  ('aira', 'AIRA', 'Y', 2);

-- The default for a bill code's projects, and a project's own choice over it. Null means not set:
-- the project follows its bill code, and a bill code with none uses Personal. Nothing is set here,
-- so every launch stays in Personal until an account is chosen in Agent settings.
ALTER TABLE bill_code ADD COLUMN agent_account_key VARCHAR(30) NULL;
ALTER TABLE project ADD COLUMN agent_account_key VARCHAR(30) NULL;

-- The account each launch, session and unattended run was given, so Resume goes back to it after the
-- project's account changes. Null for Codex, which has one account.
ALTER TABLE action_launch ADD COLUMN agent_account_key VARCHAR(30) NULL;
ALTER TABLE action_session ADD COLUMN agent_account_key VARCHAR(30) NULL;
ALTER TABLE agent_run ADD COLUMN agent_account_key VARCHAR(30) NULL;

-- Every Claude session so far ran in the personal account.
UPDATE action_session SET agent_account_key = 'personal' WHERE agent_key = 'claude-code';
