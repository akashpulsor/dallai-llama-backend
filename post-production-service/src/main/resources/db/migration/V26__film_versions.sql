-- Every join of a film is a version of it, told apart by its id; this adds a name to tell them apart
-- at a glance ("Invitation", "Bridal"). Any version can be published, and the published one is what
-- the profile plays and shares -- so making a new version never changes what people already see.
ALTER TABLE film_render ADD COLUMN version_name VARCHAR(80);
