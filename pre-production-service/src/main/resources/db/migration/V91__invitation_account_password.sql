-- A guest who has paid registers on the spot with an email and a password, instead of waiting
-- for a mailed code. BCrypt hash; null for accounts that sign in with a code or Keycloak.
ALTER TABLE inv_account ADD COLUMN password_hash VARCHAR(100);
