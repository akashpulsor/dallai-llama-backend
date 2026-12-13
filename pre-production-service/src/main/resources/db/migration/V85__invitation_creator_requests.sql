-- Creators work on cards from the creator app: their creator login (the verified JWT subject,
-- never the client-sent X-Tenant-ID) maps to one studio account, so every studio rule (owner
-- pays, editors edit) applies to them unchanged.
ALTER TABLE inv_account ADD COLUMN creator_user_id UUID;
CREATE UNIQUE INDEX uq_inv_account_creator_user ON inv_account (creator_user_id) WHERE creator_user_id IS NOT NULL;

-- A couple asks for a creator to make their card; any creator can take an open request.
CREATE TABLE inv_creator_request (
    id                  UUID PRIMARY KEY,
    invitation_id       UUID         NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    note                VARCHAR(1000),
    status              VARCHAR(20)  NOT NULL,
    taken_by_account_id UUID         REFERENCES inv_account (id) ON DELETE SET NULL,
    created_at          TIMESTAMPTZ  NOT NULL,
    taken_at            TIMESTAMPTZ
);
CREATE INDEX idx_inv_creator_request_status ON inv_creator_request (status, created_at);
CREATE UNIQUE INDEX uq_inv_creator_request_open ON inv_creator_request (invitation_id) WHERE status = 'OPEN';
