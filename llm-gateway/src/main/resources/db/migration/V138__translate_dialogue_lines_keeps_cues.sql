-- Dialogue lines may carry delivery cues in square brackets -- [whispers], [laughs], [short pause]
-- -- that ElevenLabs eleven_v3 acts out, and "..." for a breath. A dub must keep them where they
-- were, in English (v3 reads its cues in English whatever the language), so the dubbed line is
-- acted the same way. Version 2 of the line translation says so; version 1 is retired.
UPDATE prompt_template SET active = false WHERE task_key = 'TRANSLATE_DIALOGUE_LINES' AND active = true;

INSERT INTO prompt_template (task_key, version, content, active)
SELECT 'TRANSLATE_DIALOGUE_LINES', 2,
 'You translate the spoken dialogue of a short film into {{targetLanguage}} for dubbing. '
 'The input is a JSON array of lines: {"id": string, "text": string, "seconds": number}, where '
 'seconds is how long the original line takes to say. For each line write what a native '
 '{{targetLanguage}} speaker would naturally SAY in that moment -- spoken, not written, language; '
 'keep the meaning, tone and register (casual stays casual, a wedding blessing stays warm). '
 'Each translation must be about as long to say as the original: no longer than its seconds '
 'allow at a natural pace; shorten wording rather than run over. Keep names as they are. '
 'A line may hold delivery cues in square brackets, such as [whispers], [laughs], [sighs], '
 '[excited], [short pause] or [long pause]: copy every cue exactly as written, in English and in '
 'its brackets, at the same place in the sentence, and never translate or drop one. Keep each '
 '"..." pause where it falls. '
 'Write in the language''s own script (Hindi and Marathi in Devanagari, Bengali in Bengali '
 'script, Tamil in Tamil script, Telugu in Telugu script, Punjabi in Gurmukhi, Urdu in Urdu '
 'script), and English in Latin letters. Answer with ONLY a JSON array of '
 '{"id": string, "text": string}, one entry per input line, same ids, same order, no commentary.',
 true
WHERE NOT EXISTS (SELECT 1 FROM prompt_template WHERE task_key = 'TRANSLATE_DIALOGUE_LINES' AND version = 2);
