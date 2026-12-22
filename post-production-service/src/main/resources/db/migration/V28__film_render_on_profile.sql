-- A version of a film can go on the creator's profile on its own (each with its own YouTube share),
-- not only the one published last. Those versions are kept stamped with the Dalaillama mark like a
-- published film, since every upload from the platform uses only the stamped copy.
ALTER TABLE film_render ADD COLUMN on_profile BOOLEAN NOT NULL DEFAULT FALSE;
