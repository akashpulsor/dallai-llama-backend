-- A creator can put several versions of one film on their profile ("Invitation", "Bridal"), each
-- its own item with its own YouTube upload. source_render_id names the version; NULL keeps the
-- old meaning, "the project's film" (the version published last, else the newest finished one).
-- One item per project became one item per project per version.
ALTER TABLE showcase_item ADD COLUMN source_render_id UUID;
ALTER TABLE showcase_item DROP CONSTRAINT showcase_item_project_uk;
CREATE UNIQUE INDEX ux_showcase_item_project_film ON showcase_item (source_project_id) WHERE source_render_id IS NULL;
CREATE UNIQUE INDEX ux_showcase_item_project_version ON showcase_item (source_project_id, source_render_id) WHERE source_render_id IS NOT NULL;

-- Which version an upload to the creator's channel was of; NULL for the project's film.
ALTER TABLE youtube_publish_job ADD COLUMN source_render_id UUID;
