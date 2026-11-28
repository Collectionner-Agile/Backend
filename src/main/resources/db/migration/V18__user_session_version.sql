-- Each session token carries the value this column had when it was issued. A password change or
-- reset raises it, which ends every session of the account.
ALTER TABLE users ADD COLUMN session_version INTEGER NOT NULL DEFAULT 0;
