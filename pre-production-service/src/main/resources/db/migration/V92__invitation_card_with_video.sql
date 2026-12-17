-- A card bought with an invitation video: the video design chosen at checkout. Paying queues a
-- video job (made by our team within 24 hours) that then plays in the card.
ALTER TABLE inv_payment ADD COLUMN video_template VARCHAR(64);
