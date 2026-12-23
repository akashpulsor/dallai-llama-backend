-- Where to mail "your card video is ready": the signed-in couple's email, or one a guest gives when making it.
ALTER TABLE inv_card_video ADD COLUMN notify_email VARCHAR(254);
