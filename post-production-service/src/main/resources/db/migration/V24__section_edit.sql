-- A part of a clip, edited by a video-to-video model (Kling O3 Pro) from the AI editor: the creator
-- selects a section on the timeline, describes the change, and the edited section comes back to be
-- patched in. Queued like a film upscale: the request records a row, a Kafka consumer does the work.
CREATE TABLE section_edit (
    edit_id              UUID PRIMARY KEY,
    tenant_id            UUID          NOT NULL,
    project_id           UUID,
    created_by           UUID,
    status               VARCHAR(32)   NOT NULL,
    model                VARCHAR(200)  NOT NULL,
    prompt               TEXT          NOT NULL,
    keep_audio           BOOLEAN       NOT NULL DEFAULT TRUE,
    start_seconds        NUMERIC(10,3),
    end_seconds          NUMERIC(10,3),
    bucket               VARCHAR(128)  NOT NULL,
    section_object_key   VARCHAR(1024) NOT NULL,
    -- Comma-separated object keys of the reference images, in @Image1, @Image2 order.
    reference_object_keys TEXT,
    result_object_key    VARCHAR(1024),
    duration_seconds     NUMERIC(10,3),
    last_error           TEXT,
    created_at           TIMESTAMPTZ   NOT NULL,
    completed_at         TIMESTAMPTZ
);

CREATE INDEX idx_section_edit_tenant_created ON section_edit (tenant_id, created_at DESC);
