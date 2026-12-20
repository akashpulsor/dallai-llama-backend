-- A spoken line's caption may sit anywhere, be bigger or smaller, and take its own colour, as a
-- typed caption can (V26 era: FilmFinishRequest.CaptionLine). Nulls keep the look's own.
ALTER TABLE sound_layer ADD COLUMN caption_position VARCHAR(16);
ALTER TABLE sound_layer ADD COLUMN caption_size VARCHAR(8);
ALTER TABLE sound_layer ADD COLUMN caption_colour VARCHAR(7);
