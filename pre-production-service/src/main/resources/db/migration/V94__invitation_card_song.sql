-- A song made with AI for a card on the VIDEO_MUSIC plan: the latest request and how many were made.
-- The song itself is the card's MUSIC media, like one the couple uploads.
CREATE TABLE inv_card_song (
    invitation_id   UUID         PRIMARY KEY REFERENCES inv_invitation (id) ON DELETE CASCADE,
    status          VARCHAR(16)  NOT NULL DEFAULT 'IDLE', -- IDLE, MAKING, DONE, FAILED
    prompt          VARCHAR(400),
    songs_made      INT          NOT NULL DEFAULT 0,
    error           TEXT,
    requested_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);
