-- Language versions of a film. A dub re-assembles the project's film with its dialogue in another
-- language -- the creator's checked translations voiced by the same voices, or their own recording
-- -- then lip-syncs the spoken parts (or the whole film) and keeps the result as a film_render that
-- carries a language. The original films have no language; every "latest film" read skips dubs.

ALTER TABLE film_render ADD COLUMN language VARCHAR(16);
ALTER TABLE film_render ADD COLUMN dub_id UUID;
CREATE INDEX idx_film_render_project_language ON film_render (project_id, language, created_at DESC);

-- One dialogue line (a DIALOGUE sound_layer) in another language: the LLM's translation, edited by
-- the creator, and once voiced, its audio. source_text is the line as it read when translated, so a
-- line changed since then shows as out of date; voiced_* say what the audio was made from.
CREATE TABLE dialogue_translation (
    translation_id   UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    project_id       UUID          NOT NULL,
    layer_id         UUID          NOT NULL,
    language         VARCHAR(16)   NOT NULL,
    text             TEXT          NOT NULL,
    source_text      TEXT          NOT NULL,
    bucket           VARCHAR(128),
    object_key       VARCHAR(1024),
    voiced_text      TEXT,
    voiced_voice_id  VARCHAR(128),
    duration_seconds NUMERIC(10,3),
    created_at       TIMESTAMPTZ   NOT NULL,
    updated_at       TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_dialogue_translation_layer_language UNIQUE (layer_id, language)
);
CREATE INDEX idx_dialogue_translation_project ON dialogue_translation (project_id, language);

CREATE TABLE film_dub (
    dub_id           UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    project_id       UUID          NOT NULL,
    created_by       UUID,
    language         VARCHAR(16)   NOT NULL,
    -- TRANSLATED: the translated lines voiced. OWN_VOICE: the creator's recording.
    mode             VARCHAR(16)   NOT NULL,
    -- SPOKEN: lip-sync only where someone talks. WHOLE: the full film.
    scope            VARCHAR(16)   NOT NULL,
    lipsync_model    VARCHAR(128)  NOT NULL,
    status           VARCHAR(32)   NOT NULL,
    stage            VARCHAR(64),
    render_id        UUID,
    anchor_shot_id   UUID,
    voice_bucket     VARCHAR(128),
    voice_object_key VARCHAR(1024),
    voice_seconds    NUMERIC(10,3),
    lipsync_seconds  NUMERIC(10,3),
    notes            TEXT,
    last_error       TEXT,
    created_at       TIMESTAMPTZ   NOT NULL,
    completed_at     TIMESTAMPTZ
);
CREATE INDEX idx_film_dub_project_created ON film_dub (project_id, created_at DESC);
