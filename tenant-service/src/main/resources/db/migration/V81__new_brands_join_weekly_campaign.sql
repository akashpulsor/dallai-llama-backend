-- Brands ops add join the weekly brand campaign on their own: the daily run sends each a first mail
-- (the templates ops tick for stage NEW), and the weekly follow-ups take over from there. Only brands
-- added on or after new_brands_since; brands added before it stay with mail sent by hand.
ALTER TABLE ops_mail_follow_up
    ADD COLUMN new_brands_since TIMESTAMPTZ NOT NULL DEFAULT TIMESTAMPTZ '2026-11-30 00:00:00+05:30';

-- The first mail starts as the one the campaign opened with, until ops pick another.
INSERT INTO ops_mail_follow_up_template (stage, template_id, position)
SELECT 'NEW', s.template_id, 0
FROM ops_creator_mail_send s
JOIN ops_creator_mail_template t ON t.id = s.template_id
WHERE s.audience = 'BRANDS' AND t.mail_for = 'BRANDS' AND t.active AND t.idea_videos > 0
ORDER BY s.created_at
LIMIT 1
ON CONFLICT DO NOTHING;
