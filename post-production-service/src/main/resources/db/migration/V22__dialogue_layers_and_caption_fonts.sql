-- Spoken dialogue on the film's timeline, and a choice of lettering for captions.
--
-- A DIALOGUE sound layer is a line read by a chosen voice (voice_id) with an emotion, or the
-- creator's own recording; its words (prompt) can be burned in while it is spoken (captioned), in
-- its own caption look and face. NULL caption_style / caption_font = the film's.
ALTER TABLE sound_layer ADD COLUMN voice_id      VARCHAR(128);
ALTER TABLE sound_layer ADD COLUMN emotion       VARCHAR(32);
ALTER TABLE sound_layer ADD COLUMN captioned     BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sound_layer ADD COLUMN caption_style VARCHAR(24);
ALTER TABLE sound_layer ADD COLUMN caption_font  VARCHAR(32);

-- The face a film's captions are set in. NULL = each look's own face.
ALTER TABLE film_render ADD COLUMN caption_font VARCHAR(32);
