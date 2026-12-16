-- How each screenplay scene must look: one row per person in the scene (what they wear) and one row
-- with no person (the details the moment needs). PLANNED rows come from llm-gateway's
-- PRE_PROD_SCENE_LOOK, re-planned when input_hash (story, people, scenes) changes; CREATOR rows are
-- what a creator wrote and are never replaced by a re-plan.
CREATE TABLE scene_look (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID        NOT NULL,
    project_id          UUID        NOT NULL,
    screenplay_scene_id UUID        NOT NULL REFERENCES screenplay_scene (id) ON DELETE CASCADE,
    script_character_id UUID        NULL REFERENCES script_character (id) ON DELETE CASCADE,
    value               TEXT        NOT NULL,
    source              VARCHAR(16) NOT NULL,
    input_hash          VARCHAR(64) NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One PLANNED and at most one CREATOR row per scene and person: the creator's sits beside the plan.
CREATE UNIQUE INDEX ux_scene_look_scene_person_source
    ON scene_look (screenplay_scene_id, COALESCE(script_character_id, '00000000-0000-0000-0000-000000000000'::uuid), source);
CREATE INDEX ix_scene_look_project ON scene_look (project_id);
