-- Couples sign in with Keycloak (the same realm as creators). Their studio account is tied to the
-- Keycloak user id (the verified token subject). creator_user_id stays for the creator app's
-- embedded studio, so one person can be a creator there and a couple here.
ALTER TABLE inv_account ADD COLUMN keycloak_user_id UUID;
CREATE UNIQUE INDEX uq_inv_account_keycloak_user ON inv_account (keycloak_user_id) WHERE keycloak_user_id IS NOT NULL;
