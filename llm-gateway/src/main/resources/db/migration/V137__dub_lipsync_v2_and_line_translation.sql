-- Language versions of a film (post-production film_dub): lip-sync and translating dialogue lines.
--
-- Sync Lipsync 2 and 2 Pro on fal (checked 2026-12-20): audio-driven, so any spoken language works;
-- $3 and $5 a minute of video ($0.05 and ~$0.0833 a second). Same row shape as the first sync
-- lipsync model (fal-ai/sync-lipsync); long timeouts, since a whole film is minutes of work.
INSERT INTO model_master (model_id, provider_id, type, capabilities, context_window,
                          supports_streaming, status, default_rpm, default_tpm, timeout_ms,
                          created_at, updated_at)
SELECT 'fal-ai/sync-lipsync/v2', provider_id, type, capabilities, context_window,
       supports_streaming, 'active', default_rpm, default_tpm, 1800000, now(), now()
FROM model_master WHERE model_id = 'fal-ai/sync-lipsync'
ON CONFLICT (model_id) DO NOTHING;

INSERT INTO model_master (model_id, provider_id, type, capabilities, context_window,
                          supports_streaming, status, default_rpm, default_tpm, timeout_ms,
                          created_at, updated_at)
SELECT 'fal-ai/sync-lipsync/v2/pro', provider_id, type, capabilities, context_window,
       supports_streaming, 'active', default_rpm, default_tpm, 1800000, now(), now()
FROM model_master WHERE model_id = 'fal-ai/sync-lipsync'
ON CONFLICT (model_id) DO NOTHING;

INSERT INTO rate_card (model_id, input_token_cost, output_token_cost, currency, effective_from, per_second_cost)
SELECT 'fal-ai/sync-lipsync/v2', 0, 0, 'USD', now(), 0.05
WHERE NOT EXISTS (SELECT 1 FROM rate_card WHERE model_id = 'fal-ai/sync-lipsync/v2');

INSERT INTO rate_card (model_id, input_token_cost, output_token_cost, currency, effective_from, per_second_cost)
SELECT 'fal-ai/sync-lipsync/v2/pro', 0, 0, 'USD', now(), 0.0833
WHERE NOT EXISTS (SELECT 1 FROM rate_card WHERE model_id = 'fal-ai/sync-lipsync/v2/pro');

-- Translating a film's dialogue line by line, each kept about as long to say as the original so
-- it still fits its place in the film. The lines come as JSON; the answer must be JSON too.
INSERT INTO prompt_template (task_key, version, content, active)
SELECT 'TRANSLATE_DIALOGUE_LINES', 1,
 'You translate the spoken dialogue of a short film into {{targetLanguage}} for dubbing. '
 'The input is a JSON array of lines: {"id": string, "text": string, "seconds": number}, where '
 'seconds is how long the original line takes to say. For each line write what a native '
 '{{targetLanguage}} speaker would naturally SAY in that moment -- spoken, not written, language; '
 'keep the meaning, tone and register (casual stays casual, a wedding blessing stays warm). '
 'Each translation must be about as long to say as the original: no longer than its seconds '
 'allow at a natural pace; shorten wording rather than run over. Keep names as they are. '
 'Write in the language''s own script (Hindi and Marathi in Devanagari, Bengali in Bengali '
 'script, Tamil in Tamil script, Telugu in Telugu script, Punjabi in Gurmukhi, Urdu in Urdu '
 'script), and English in Latin letters. Answer with ONLY a JSON array of '
 '{"id": string, "text": string}, one entry per input line, same ids, same order, no commentary.',
 true
WHERE NOT EXISTS (SELECT 1 FROM prompt_template WHERE task_key = 'TRANSLATE_DIALOGUE_LINES');
