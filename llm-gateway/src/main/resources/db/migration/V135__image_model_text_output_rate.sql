-- Gemini's image models bill output in two parts: image tokens (1,120 for a 1K image) at the image
-- rate, and text plus thinking tokens at the much lower text rate. We priced every output token at
-- the image rate, so a Nano Banana 2 frame logged about $0.087 against Google's ~$0.067 (checked
-- against AI Studio's Spend page, Dec 2026: 5 frames = Rs 31.62 there, Rs 41.70 here).
-- output_token_cost keeps the image rate; the new column carries the text/thinking rate.
ALTER TABLE rate_card ADD COLUMN text_output_token_cost NUMERIC(18,10);

UPDATE rate_card SET text_output_token_cost = 0.0000030000 WHERE model_id = 'gemini-3.1-flash-image';
UPDATE rate_card SET text_output_token_cost = 0.0000015000 WHERE model_id = 'gemini-3.1-flash-lite-image';
UPDATE rate_card SET text_output_token_cost = 0.0000025000 WHERE model_id = 'gemini-2.5-flash-image';
