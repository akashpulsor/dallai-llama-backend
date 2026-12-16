-- How a film is finished when it is joined: the transition at every join and the burned-in
-- captions. NULL transition = a straight cut, NULL caption_style = no captions, so every film
-- joined before this keeps meaning exactly what it did. captions is the creator's lines as JSON.
ALTER TABLE film_render ADD COLUMN transition         VARCHAR(24);
ALTER TABLE film_render ADD COLUMN transition_seconds NUMERIC(4,2);
ALTER TABLE film_render ADD COLUMN caption_style      VARCHAR(24);
ALTER TABLE film_render ADD COLUMN captions           TEXT;
