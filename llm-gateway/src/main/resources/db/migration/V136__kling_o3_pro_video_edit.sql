-- Kling O3 Pro video-to-video edit, for the AI editor's "edit the selected part" (post-production
-- video_edit_job). fal's page (checked 2026-12-19): fal-ai/kling-video/o3/pro/video-to-video/edit,
-- $0.168 for every second of video generated; input 3-15 s, mp4/mov, at least 720x720, 200 MB.
-- Same row shape as the O1 edit model (V94); a longer timeout, since a Pro edit runs for minutes.
INSERT INTO model_master (model_id, provider_id, type, capabilities, context_window,
                          supports_streaming, status, default_rpm, default_tpm, timeout_ms,
                          created_at, updated_at)
SELECT 'fal-ai/kling-video/o3/pro/video-to-video/edit', provider_id, type, capabilities, context_window,
       supports_streaming, 'active', default_rpm, default_tpm, 1300000, now(), now()
FROM model_master WHERE model_id = 'fal-ai/kling-video/o1/video-to-video/edit'
ON CONFLICT (model_id) DO NOTHING;

INSERT INTO rate_card (model_id, input_token_cost, output_token_cost, currency, effective_from, per_second_cost)
SELECT 'fal-ai/kling-video/o3/pro/video-to-video/edit', 0, 0, 'USD', now(), 0.168
WHERE NOT EXISTS (SELECT 1 FROM rate_card WHERE model_id = 'fal-ai/kling-video/o3/pro/video-to-video/edit');
