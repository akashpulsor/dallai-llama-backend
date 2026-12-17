-- A guest tries the studio, pays and publishes before signing in. Their account has a
-- placeholder email until they sign in with their own, when their cards move to that account.
ALTER TABLE inv_account ADD COLUMN guest BOOLEAN NOT NULL DEFAULT FALSE;
