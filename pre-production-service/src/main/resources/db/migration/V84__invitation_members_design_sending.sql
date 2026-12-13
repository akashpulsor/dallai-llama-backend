-- Invitation studio, round 2.
-- 1. A creator can make a card for a couple (or a couple can invite a creator): the couple owns
--    and pays (inv_invitation.account_id), creators are editors.
CREATE TABLE inv_invitation_member (
    id            UUID PRIMARY KEY,
    invitation_id UUID        NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    account_id    UUID        NOT NULL REFERENCES inv_account (id) ON DELETE CASCADE,
    role          VARCHAR(20) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    UNIQUE (invitation_id, account_id)
);
CREATE INDEX idx_inv_member_account ON inv_invitation_member (account_id);

-- An account can be created for someone by email (a couple a creator hands a card to) before
-- they ever sign in, so the phone is only known later.
ALTER TABLE inv_account ALTER COLUMN phone DROP NOT NULL;

-- 2. The composed look on top of the chosen design: section order and visibility, headings,
--    fonts and colours (JSON, read by the page renderer).
ALTER TABLE inv_invitation ADD COLUMN design TEXT;

-- 3. Sending personal cards: when the couple sent each guest their link, and when it was opened.
ALTER TABLE inv_guest ADD COLUMN sent_at TIMESTAMPTZ;
ALTER TABLE inv_guest ADD COLUMN opened_at TIMESTAMPTZ;
