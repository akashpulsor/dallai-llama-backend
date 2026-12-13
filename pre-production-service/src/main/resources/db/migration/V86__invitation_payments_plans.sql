-- Couples pay for the card directly (Razorpay), no wallet needed: LINK (₹1,999, they share the
-- link themselves) or GUESTS (₹2,999, adds the guest list, personal cards and the send tool).
-- The wallet stays for AI portraits and videos, and is topped up through Razorpay too.
ALTER TABLE inv_invitation ADD COLUMN plan VARCHAR(20);

CREATE TABLE inv_payment (
    id                 UUID PRIMARY KEY,
    account_id         UUID         NOT NULL REFERENCES inv_account (id),
    invitation_id      UUID         REFERENCES inv_invitation (id) ON DELETE SET NULL,
    purpose            VARCHAR(20)  NOT NULL,
    plan               VARCHAR(20),
    handle             VARCHAR(48),
    amount_paise       BIGINT       NOT NULL CHECK (amount_paise > 0),
    gateway_order_id   VARCHAR(64)  NOT NULL UNIQUE,
    gateway_payment_id VARCHAR(64),
    status             VARCHAR(20)  NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    paid_at            TIMESTAMPTZ
);
CREATE INDEX idx_inv_payment_status ON inv_payment (status, created_at);
CREATE INDEX idx_inv_payment_invitation ON inv_payment (invitation_id);
