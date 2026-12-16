-- A creator's outfit photo for one person in one scene (CREATOR rows only). The production still is
-- drawn wearing exactly that outfit; the text value becomes optional, since a photo alone is enough.
ALTER TABLE scene_look ADD COLUMN outfit_bucket     VARCHAR(255) NULL;
ALTER TABLE scene_look ADD COLUMN outfit_object_key VARCHAR(1024) NULL;
ALTER TABLE scene_look ALTER COLUMN value DROP NOT NULL;
