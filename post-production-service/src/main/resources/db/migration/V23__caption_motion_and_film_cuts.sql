-- How captions enter the frame (NULL = each look's own), and where each shot sits in the finished
-- film, so an editor can show the cut points and place a caption on any of them.
ALTER TABLE film_render ADD COLUMN caption_motion VARCHAR(24);
ALTER TABLE film_render ADD COLUMN cuts TEXT;
