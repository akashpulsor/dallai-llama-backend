-- PRE_PROD_SCENE_LOOK: pre-production plans how every scene of a film should look before any still
-- is drawn -- what each person wears in it and the small real-world details the moment needs.
-- One text call per film (all scenes at once, so outfits stay consistent across the arc), cached in
-- pre-production's scene_look table until the script or screenplay changes.
--
-- Why: production stills carried only a shot's one-line action and a face photo, so a wedding film's
-- bride came out in a white shirt at her mehndi, and nothing knew that a haldi calls for simple
-- yellow clothes and no jewellery while the pheras call for full bridal finery.
INSERT INTO prompt_template (task_key, version, content, active) VALUES
('PRE_PROD_SCENE_LOOK', 1, $$You are the costume designer and art director of a short film. Before any frame is shot, decide how each scene must look so every image is true to its moment and the film stays consistent.

STORY
{{story}}

PEOPLE (key, name, how the script describes them)
{{characters}}

SCENES (number, place, time, what happens, who is in it)
{{scenes}}

For every scene:
1. "wardrobe": for each person in that scene, exactly what they wear: garment, colour, fabric, how it is worn, hair adornment, and jewellery or accessories -- or say plainly "no jewellery" when the moment calls for none. Concrete and visual, one sentence, at most 40 words.
2. "details": the small things anyone who knows this occasion would expect to see, and what must NOT appear. State of the people (paste, stains, wet hair, tears, sweat, henna), props, decor, customs. Short phrases, at most 6, each under 15 words.

Rules:
- Dress people for what really happens in the scene and the culture, ritual, place and time it shows, the way it is actually done there. For example, at an Indian haldi the bride and family wear simple old yellow clothes, no jewellery, because the turmeric paste stains; at the pheras the bride wears full bridal finery with her head covered.
- A person wears the same outfit in every scene of the same occasion. Change it only when the story moves to another occasion or a change of clothes would really happen.
- Follow each person's description where it fits the scene; never contradict the story.
- Only people get a wardrobe; skip products and narrators. Use the person keys given above.

Return STRICT JSON only, no markdown fences, no commentary:
{
  "scenes": [
    { "scene": 1,
      "wardrobe": [ { "person": "a person key above", "outfit": "..." } ],
      "details": ["..."] }
  ]
}$$, true)
ON CONFLICT DO NOTHING;
