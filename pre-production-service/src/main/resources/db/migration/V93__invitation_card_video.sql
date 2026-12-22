-- The couple's own card turned into a video: the captions they set in the studio's video editor,
-- whether they paid for it, and its latest render. post-production records the card page
-- (dalaillama.in/w/_render?t=<token>) and writes the MP4 to output_key in this service's bucket.
CREATE TABLE inv_card_video (
    invitation_id        UUID         PRIMARY KEY REFERENCES inv_invitation (id) ON DELETE CASCADE,
    captions             TEXT         NOT NULL DEFAULT '[]',   -- JSON list of {text, at, for}
    payment_id           UUID,
    paid_at              TIMESTAMPTZ,
    status               VARCHAR(16)  NOT NULL DEFAULT 'DRAFT', -- DRAFT, QUEUED, DONE, FAILED
    render_id            UUID,                                  -- the render in flight or last finished
    preview_token_hash   VARCHAR(64),
    render_token_hash    VARCHAR(64),
    tokens_expire_at     TIMESTAMPTZ,
    output_key           VARCHAR(400),
    renders              INT          NOT NULL DEFAULT 0,
    error                TEXT,
    requested_at         TIMESTAMPTZ,
    finished_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_card_video_preview_token ON inv_card_video (preview_token_hash);
CREATE INDEX idx_inv_card_video_render_token ON inv_card_video (render_token_hash);
