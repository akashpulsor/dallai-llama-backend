-- Self-serve wedding invitation studio. Additive only: every table is new and prefixed inv_,
-- nothing existing is altered. Owned entirely by the com.dalai.llama.preprod.invitation package.

CREATE TABLE inv_account (
    id            UUID PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,
    phone         VARCHAR(20)  NOT NULL,
    name          VARCHAR(120),
    created_at    TIMESTAMPTZ  NOT NULL,
    last_login_at TIMESTAMPTZ
);

CREATE TABLE inv_otp (
    id          UUID PRIMARY KEY,
    email       VARCHAR(254) NOT NULL,
    code_hash   VARCHAR(64)  NOT NULL,
    attempts    INT          NOT NULL DEFAULT 0,
    expires_at  TIMESTAMPTZ  NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_otp_email ON inv_otp (email, created_at DESC);

CREATE TABLE inv_session (
    token_hash VARCHAR(64) PRIMARY KEY,
    account_id UUID        NOT NULL REFERENCES inv_account (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE inv_template (
    id                UUID PRIMARY KEY,
    code              VARCHAR(60)  NOT NULL UNIQUE,
    kind              VARCHAR(20)  NOT NULL,          -- INVITATION | PORTRAIT | VIDEO
    name              VARCHAR(80)  NOT NULL,
    mood              VARCHAR(80),
    description       TEXT,
    price_paise       BIGINT       NOT NULL DEFAULT 0, -- extra charge on top of the action price
    creator_tenant_id UUID,                            -- null = Dalai Llama's own template
    status            VARCHAR(20)  NOT NULL,          -- DRAFT | IN_REVIEW | LIVE | REJECTED
    spec              TEXT         NOT NULL,          -- JSON: palettes, fonts, motifs, prompt ...
    sort_order        INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_template_kind ON inv_template (kind, status, sort_order);

CREATE TABLE inv_invitation (
    id             UUID PRIMARY KEY,
    account_id     UUID         NOT NULL REFERENCES inv_account (id),
    template_code  VARCHAR(60)  NOT NULL,
    palette        VARCHAR(30),
    languages      VARCHAR(100) NOT NULL DEFAULT 'en',
    status         VARCHAR(20)  NOT NULL,             -- DRAFT | PUBLISHED | ENDED | TAKEN_DOWN
    handle         VARCHAR(48) UNIQUE,
    bride_name     VARCHAR(80),
    groom_name     VARCHAR(80),
    bride_family   TEXT,                              -- JSON list of {relation, name}
    groom_family   TEXT,
    story          TEXT,
    hashtag        VARCHAR(60),
    wedding_city   VARCHAR(60),
    cover_media_id UUID,
    published_at   TIMESTAMPTZ,
    expires_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_invitation_account ON inv_invitation (account_id);

CREATE TABLE inv_event (
    id            UUID PRIMARY KEY,
    invitation_id UUID         NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    type          VARCHAR(20)  NOT NULL,              -- HALDI | MEHNDI | SANGEET | WEDDING | RECEPTION | OTHER
    title         VARCHAR(80)  NOT NULL,
    starts_at     TIMESTAMPTZ  NOT NULL,
    ends_at       TIMESTAMPTZ,
    venue_name    VARCHAR(120),
    venue_address VARCHAR(300),
    map_url       VARCHAR(500),
    dress_code    VARCHAR(120),
    note          VARCHAR(500),
    sort_order    INT          NOT NULL DEFAULT 0
);
CREATE INDEX idx_inv_event_invitation ON inv_event (invitation_id, starts_at);

CREATE TABLE inv_guest_group (
    id            UUID PRIMARY KEY,
    invitation_id UUID        NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    name          VARCHAR(60) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL
);

CREATE TABLE inv_guest_group_event (
    group_id UUID NOT NULL REFERENCES inv_guest_group (id) ON DELETE CASCADE,
    event_id UUID NOT NULL REFERENCES inv_event (id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, event_id)
);

CREATE TABLE inv_guest (
    id            UUID PRIMARY KEY,
    invitation_id UUID         NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    group_id      UUID         REFERENCES inv_guest_group (id) ON DELETE SET NULL,
    name          VARCHAR(120) NOT NULL,
    phone         VARCHAR(20),
    email         VARCHAR(254),
    party_size    INT          NOT NULL DEFAULT 1,
    token         VARCHAR(16)  NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_guest_invitation ON inv_guest (invitation_id);

CREATE TABLE inv_rsvp (
    id         UUID PRIMARY KEY,
    guest_id   UUID        NOT NULL REFERENCES inv_guest (id) ON DELETE CASCADE,
    event_id   UUID        NOT NULL REFERENCES inv_event (id) ON DELETE CASCADE,
    answer     VARCHAR(10) NOT NULL,                  -- YES | NO | MAYBE
    headcount  INT         NOT NULL DEFAULT 1,
    food       VARCHAR(20),
    note       VARCHAR(300),
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (guest_id, event_id)
);

CREATE TABLE inv_media (
    id            UUID PRIMARY KEY,
    invitation_id UUID         NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    kind          VARCHAR(20)  NOT NULL,              -- COUPLE | MEMORY | PORTRAIT | VIDEO
    bucket        VARCHAR(80)  NOT NULL,
    object_key    VARCHAR(300) NOT NULL,
    content_type  VARCHAR(60)  NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    caption       VARCHAR(200),
    sort_order    INT          NOT NULL DEFAULT 0,
    consent_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_inv_media_invitation ON inv_media (invitation_id, kind, sort_order);

CREATE TABLE inv_wallet_entry (
    id              UUID PRIMARY KEY,
    account_id      UUID        NOT NULL REFERENCES inv_account (id),
    type            VARCHAR(20) NOT NULL,             -- RECHARGE | CHARGE | REFUND
    status          VARCHAR(20) NOT NULL,             -- PENDING | POSTED | REJECTED
    action          VARCHAR(30),                      -- PUBLISH | PORTRAIT_PACK | VIDEO | EXTEND | HD_DOWNLOAD
    amount_paise    BIGINT      NOT NULL,             -- + credit, - debit
    invitation_id   UUID,
    idempotency_key VARCHAR(100) UNIQUE,
    reference       VARCHAR(100),                     -- UPI ref for a recharge
    note            VARCHAR(300),
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_inv_wallet_account ON inv_wallet_entry (account_id, created_at DESC);

CREATE TABLE inv_portrait_job (
    id               UUID PRIMARY KEY,
    invitation_id    UUID         NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    style_code       VARCHAR(60)  NOT NULL,
    status           VARCHAR(20)  NOT NULL,           -- QUEUED | RUNNING | DONE | FAILED
    source_media_ids TEXT         NOT NULL,
    output_media_ids TEXT,
    error            VARCHAR(500),
    cost_paise       BIGINT       NOT NULL,
    charge_entry_id  UUID,                            -- wallet charge to refund if the job fails
    created_at       TIMESTAMPTZ  NOT NULL,
    finished_at      TIMESTAMPTZ
);

CREATE TABLE inv_video_job (
    id              UUID PRIMARY KEY,
    invitation_id   UUID        NOT NULL REFERENCES inv_invitation (id) ON DELETE CASCADE,
    template_code   VARCHAR(60) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    output_media_id UUID,
    error           VARCHAR(500),
    cost_paise      BIGINT      NOT NULL,
    charge_entry_id UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    finished_at     TIMESTAMPTZ
);

-- ---------------------------------------------------------------------------------------------
-- Seed: Dalai Llama's own templates. spec is read by the public page renderer (landing site).
-- ---------------------------------------------------------------------------------------------
INSERT INTO inv_template (id, code, kind, name, mood, description, price_paise, status, spec, sort_order, created_at, updated_at) VALUES
(gen_random_uuid(), 'shubh-aarambh',      'INVITATION', 'Shubh Aarambh',      'Traditional Hindu', 'Ganesha line art, marigold torans that drop in, haldi yellow and maroon.', 0, 'LIVE',
 '{"motif":"ganesha","motion":"toran-drop","fonts":["Yatra One","Cormorant Garamond"],"palettes":{"haldi":["#7a1020","#f6b81a","#fff6e0"],"kesar":["#8a2c02","#ff9933","#fffaf0"],"sindoor":["#5c0a14","#d4202c","#fff3e6"]}}', 1, now(), now()),
(gen_random_uuid(), 'royal-rajputana',    'INVITATION', 'Royal Rajputana',    'Palace, regal', 'Jharokha arch frames your photo, gold shimmer, elephants walk past the events.', 0, 'LIVE',
 '{"motif":"jharokha","motion":"gold-shimmer","fonts":["Cinzel Decorative","Lora"],"palettes":{"emerald":["#0b3d2e","#d4af37","#fbf5e6"],"ruby":["#5a0f1f","#d4af37","#fff7ec"],"indigo":["#1b1f4b","#d4af37","#f7f3ea"]}}', 2, now(), now()),
(gen_random_uuid(), 'mughal-garden',      'INVITATION', 'Mughal Garden',      'Romantic, ornate', 'Symmetrical garden arches, rose and ivory, falling petals as you scroll.', 0, 'LIVE',
 '{"motif":"arch-garden","motion":"petal-fall","fonts":["Playfair Display","Lato"],"palettes":{"rose":["#7d2a45","#e8a0b4","#fffaf5"],"ivory":["#4a3b2a","#c9a96e","#fffdf7"],"mint":["#245446","#a8d5c2","#fbfffd"]}}', 3, now(), now()),
(gen_random_uuid(), 'kerala-kasavu',      'INVITATION', 'Kerala Kasavu',      'South, minimal', 'Off-white with a gold kasavu border and a glowing brass lamp.', 0, 'LIVE',
 '{"motif":"nilavilakku","motion":"lamp-glow","fonts":["Manjari","Cormorant Garamond"],"palettes":{"kasavu":["#3b2f1e","#c9a227","#fbf7ec"],"jasmine":["#2f3b2a","#d8c26a","#ffffff"],"temple":["#4a1c0c","#b8860b","#fff8e7"]}}', 4, now(), now()),
(gen_random_uuid(), 'tamil-kolam',        'INVITATION', 'Tamil Kolam',        'South, festive', 'A kolam draws itself line by line on banana-leaf green and turmeric.', 0, 'LIVE',
 '{"motif":"kolam","motion":"line-draw","fonts":["Catamaran","Lora"],"palettes":{"banana-leaf":["#1f4d2b","#f2c230","#fffbea"],"kumkum":["#7a0c1c","#f2c230","#fff7ea"],"silk":["#3d1155","#e0a526","#fdf7ff"]}}', 5, now(), now()),
(gen_random_uuid(), 'bengali-alpona',     'INVITATION', 'Bengali Alpona',     'East, classic', 'White alpona on red, shankha-pola motif.', 0, 'LIVE',
 '{"motif":"alpona","motion":"paint-in","fonts":["Hind Siliguri","Cormorant Garamond"],"palettes":{"laal-paar":["#a3101a","#ffffff","#fff4ef"],"shiuli":["#c2410c","#ffffff","#fff8f0"],"ganga":["#123c5a","#f5f0e6","#f8fbff"]}}', 6, now(), now()),
(gen_random_uuid(), 'gujarati-kankotri',  'INVITATION', 'Gujarati Kankotri',  'Western, festive', 'Bandhani dots, mirror-work sparkle, family names up front, Gujarati first.', 0, 'LIVE',
 '{"motif":"bandhani","motion":"mirror-sparkle","fonts":["Hind Vadodara","Lora"],"palettes":{"bandhani":["#9b1b30","#f4c430","#fff7ea"],"lehriya":["#0f5e5e","#f28c28","#fffaf0"],"kesudo":["#a8430a","#ffb000","#fffaf2"]}}', 7, now(), now()),
(gen_random_uuid(), 'punjabi-phulkari',   'INVITATION', 'Punjabi Phulkari',   'Loud, joyful', 'Phulkari embroidery fills in, mustard and magenta, dhol on tap.', 0, 'LIVE',
 '{"motif":"phulkari","motion":"stitch-fill","fonts":["Baloo Paaji 2","Lato"],"palettes":{"sarson":["#8a1c5c","#f4b400","#fff9e8"],"pink-city":["#c2185b","#ff9800","#fff5f8"],"peacock":["#0d4d6b","#e5a000","#f3fbff"]}}', 8, now(), now()),
(gen_random_uuid(), 'marathi-paithani',   'INVITATION', 'Marathi Paithani',   'Western, elegant', 'Peacock pallu border in purple and gold, Lagna Patrika header.', 0, 'LIVE',
 '{"motif":"peacock-pallu","motion":"weave-in","fonts":["Mukta","Cormorant Garamond"],"palettes":{"paithani":["#4b145e","#d4af37","#fbf6ff"],"nauvari":["#7a0c3a","#e6b422","#fff6f9"],"tulsi":["#24522e","#d4af37","#f8fff6"]}}', 9, now(), now()),
(gen_random_uuid(), 'nikah-noor',         'INVITATION', 'Nikah Noor',         'Muslim wedding', 'Crescent and jaali lattice, midnight blue and silver, soft lantern glow.', 0, 'LIVE',
 '{"motif":"jaali-crescent","motion":"lantern-glow","fonts":["Amiri","Lora"],"palettes":{"midnight":["#0f1a3d","#c0c7d6","#f4f6fb"],"emerald":["#0b3b2c","#d9c27a","#f6fbf8"],"rose-gold":["#3d1f2b","#e0a899","#fff8f6"]}}', 10, now(), now()),
(gen_random_uuid(), 'anand-karaj',        'INVITATION', 'Anand Karaj',        'Sikh wedding', 'Saffron and white, Gurmukhi greeting, lavaan timings as the event list.', 0, 'LIVE',
 '{"motif":"saffron-border","motion":"fade-rise","fonts":["Mukta Mahee","Lora"],"palettes":{"kesri":["#b34700","#ff9933","#fffaf2"],"chitta":["#3a3a3a","#e0b04a","#ffffff"],"neela":["#102a5c","#f0b429","#f6f9ff"]}}', 11, now(), now()),
(gen_random_uuid(), 'christian-garden',   'INVITATION', 'Christian Garden',   'Church wedding', 'White florals and sage watercolour, church and reception.', 0, 'LIVE',
 '{"motif":"white-florals","motion":"bloom","fonts":["Great Vibes","Lora"],"palettes":{"sage":["#3f5a46","#b7c9a8","#fdfdf9"],"blush":["#6b3a44","#f2c4c9","#fffafa"],"navy":["#1d2b4a","#c9b27c","#fbfbfd"]}}', 12, now(), now()),
(gen_random_uuid(), 'modern-minimal',     'INVITATION', 'Modern Minimal',     'Urban, clean', 'Big serif names, lots of white space, one photo, black and champagne.', 0, 'LIVE',
 '{"motif":"none","motion":"slide","fonts":["Playfair Display","Inter"],"palettes":{"champagne":["#111111","#c8a97e","#ffffff"],"sand":["#2b2b2b","#d6c2a1","#faf8f4"],"olive":["#1f2a1d","#9aa77b","#fbfcf8"]}}', 13, now(), now()),
(gen_random_uuid(), 'pastel-watercolour', 'INVITATION', 'Pastel Watercolour', 'Soft, young', 'Painted florals bloom as you scroll, blush and lilac, handwritten names.', 0, 'LIVE',
 '{"motif":"watercolour-florals","motion":"bloom","fonts":["Dancing Script","Quicksand"],"palettes":{"blush":["#8a4a5f","#f6c6d0","#fffafc"],"lilac":["#5b4a8a","#d8ccf2","#fcfaff"],"peach":["#9a4f2e","#ffd3b8","#fffaf6"]}}', 14, now(), now()),
(gen_random_uuid(), 'bollywood-poster',   'INVITATION', 'Bollywood Poster',   'Fun, cinematic', 'You are the leads of the film: "In theatres 12 Feb", family names roll as credits.', 0, 'LIVE',
 '{"motif":"film-poster","motion":"credits-roll","fonts":["Rozha One","Oswald"],"palettes":{"technicolor":["#1a0a2e","#ff3d6e","#ffe066"],"retro":["#2b1810","#e85d04","#ffd60a"],"noir":["#0b0b0b","#e5c07b","#f5f5f5"]}}', 15, now(), now()),
(gen_random_uuid(), 'comic-strip',        'INVITATION', 'Comic Strip',        'Jibbly, playful', 'Comic panels of how you met, speech bubbles, halftone pop colours.', 0, 'LIVE',
 '{"motif":"comic-panels","motion":"panel-pop","fonts":["Bangers","Comic Neue"],"palettes":{"pop":["#111111","#ff2e63","#ffe600"],"sky":["#0b2545","#00b4d8","#fff3b0"],"mint":["#1b1b1b","#2ec4b6","#ffbf69"]}}', 16, now(), now()),
(gen_random_uuid(), 'travel-ticket',      'INVITATION', 'Travel Ticket',      'Destination wedding', 'A boarding pass to your wedding city, flight-board flip for each event.', 0, 'LIVE',
 '{"motif":"boarding-pass","motion":"flip-board","fonts":["Space Grotesk","Inter"],"palettes":{"udaipur":["#0e3a5c","#f2a541","#f7fbff"],"goa":["#00575d","#ff7f50","#f3fffd"],"jaipur":["#7b2d26","#f4a259","#fff8f0"]}}', 17, now(), now()),
(gen_random_uuid(), 'retro-doordarshan',  'INVITATION', 'Retro Doordarshan',  'Nostalgic, funny', 'TV static intro, "Aaj ka vishesh karyakram", VHS colours.', 0, 'LIVE',
 '{"motif":"tv-test-card","motion":"vhs-static","fonts":["VT323","Rozha One"],"palettes":{"vhs":["#1b1b2f","#e43f5a","#f9f871"],"sepia":["#3b2a1a","#d9a05b","#fbf1e1"],"teal":["#0f3d3e","#f0a04b","#f6fff8"]}}', 18, now(), now()),
(gen_random_uuid(), 'starry-night',       'INVITATION', 'Starry Night',       'Night, sangeet', 'Dark sky where constellations draw your initials, gold stars.', 0, 'LIVE',
 '{"motif":"constellation","motion":"star-draw","fonts":["Cormorant Garamond","Josefin Sans"],"palettes":{"midnight":["#0a0f2c","#f5d061","#e8ecff"],"aurora":["#0b1d2e","#7ee8c9","#eafff9"],"wine":["#1f0a1a","#f2b880","#fff1f6"]}}', 19, now(), now()),
(gen_random_uuid(), 'temple-gold',        'INVITATION', 'Temple Gold',        'Ultra premium', 'Black and 24k gold line art, slow parallax, embossed feel.', 20000, 'LIVE',
 '{"motif":"temple-relief","motion":"parallax","fonts":["Cinzel","Cormorant Garamond"],"palettes":{"gold":["#0b0b0b","#d4af37","#f6eccf"],"bronze":["#140d08","#cd7f32","#f5e6d3"],"silver":["#0d0f12","#c0c0c0","#eef1f5"]}}', 20, now(), now());

INSERT INTO inv_template (id, code, kind, name, mood, description, price_paise, status, spec, sort_order, created_at, updated_at) VALUES
(gen_random_uuid(), 'royal-rajput-couple',  'PORTRAIT', 'Royal Rajput Couple',  'Regal', 'In royal Rajput wedding attire in a palace courtyard.', 0, 'LIVE', '{"prompt":"the same couple dressed as Rajput royalty, ornate safa and lehenga, palace courtyard with jharokhas, warm golden hour, editorial wedding photograph"}', 1, now(), now()),
(gen_random_uuid(), 'mughal-miniature',     'PORTRAIT', 'Mughal Miniature',     'Painting', 'As a Mughal miniature painting.', 0, 'LIVE', '{"prompt":"the same couple as a Mughal miniature painting, flat perspective, fine brushwork, gold borders, garden pavilion"}', 2, now(), now()),
(gen_random_uuid(), 'kerala-backwaters',    'PORTRAIT', 'Kerala Backwaters',    'Serene', 'On a houseboat in the backwaters.', 0, 'LIVE', '{"prompt":"the same couple on a Kerala houseboat in the backwaters, kasavu attire, coconut palms, soft morning light"}', 3, now(), now()),
(gen_random_uuid(), 'taj-sunset',           'PORTRAIT', 'Taj Mahal Sunset',     'Romantic', 'In front of the Taj Mahal at sunset.', 0, 'LIVE', '{"prompt":"the same couple in elegant Indian wedding wear in front of the Taj Mahal at sunset, reflecting pool, cinematic"}', 4, now(), now()),
(gen_random_uuid(), 'bollywood-90s',        'PORTRAIT', 'Bollywood 90s Poster', 'Filmy', 'As leads of a 90s Bollywood poster.', 0, 'LIVE', '{"prompt":"the same couple as the lead pair on a 1990s Bollywood film poster, dramatic pose, painted poster style, Swiss Alps background"}', 5, now(), now()),
(gen_random_uuid(), 'watercolour-dream',    'PORTRAIT', 'Watercolour Dream',    'Soft', 'Soft watercolour illustration.', 0, 'LIVE', '{"prompt":"the same couple as a soft hand-painted watercolour illustration, pastel florals, dreamy, storybook style"}', 6, now(), now()),
(gen_random_uuid(), 'paris-street',         'PORTRAIT', 'Paris Street',         'Pre-wedding', 'Pre-wedding shoot on a Paris street.', 0, 'LIVE', '{"prompt":"the same couple on a Paris street pre-wedding shoot, Eiffel tower in the distance, stylish outfits, film photography"}', 7, now(), now()),
(gen_random_uuid(), 'santorini',            'PORTRAIT', 'Santorini',            'Destination', 'White and blue Santorini.', 0, 'LIVE', '{"prompt":"the same couple in Santorini, white walls and blue domes, flowing outfits, bright Mediterranean light"}', 8, now(), now()),
(gen_random_uuid(), 'desert-camel',         'PORTRAIT', 'Rajasthan Desert',     'Adventure', 'Camel ride in the Thar desert.', 0, 'LIVE', '{"prompt":"the same couple on a camel in the Thar desert at dusk, colourful Rajasthani outfits, sand dunes, warm light"}', 9, now(), now()),
(gen_random_uuid(), 'varanasi-ghats',       'PORTRAIT', 'Varanasi Ghats',       'Spiritual', 'Diyas on the ghats of Varanasi.', 0, 'LIVE', '{"prompt":"the same couple on the ghats of Varanasi holding diyas during evening aarti, glowing lamps, river Ganga"}', 10, now(), now()),
(gen_random_uuid(), 'monsoon-umbrella',     'PORTRAIT', 'Monsoon Romance',      'Playful', 'Sharing an umbrella in the rain.', 0, 'LIVE', '{"prompt":"the same couple sharing a red umbrella in monsoon rain on a Mumbai street, wet reflections, cinematic"}', 11, now(), now()),
(gen_random_uuid(), 'palace-durbar',        'PORTRAIT', 'Palace Durbar',        'Painting', 'Royal durbar oil painting.', 0, 'LIVE', '{"prompt":"the same couple as a royal Indian durbar oil painting, Raja Ravi Varma style, rich colours, ornate frame"}', 12, now(), now()),
(gen_random_uuid(), 'vintage-sepia',        'PORTRAIT', 'Vintage Studio',       'Nostalgic', 'Sepia studio portrait from the 1950s.', 0, 'LIVE', '{"prompt":"the same couple in a 1950s Indian photo studio portrait, sepia tones, painted backdrop, formal pose"}', 13, now(), now()),
(gen_random_uuid(), 'pop-art',              'PORTRAIT', 'Pop Art',              'Bold', 'Bold pop-art print.', 0, 'LIVE', '{"prompt":"the same couple as a bold pop art print, halftone dots, bright flat colours, comic outlines"}', 14, now(), now()),
(gen_random_uuid(), 'comic-book',           'PORTRAIT', 'Comic Book',           'Fun', 'Comic-book heroes.', 0, 'LIVE', '{"prompt":"the same couple as comic book heroes in wedding outfits, dynamic panel, ink lines, vivid colours"}', 15, now(), now()),
(gen_random_uuid(), 'kashmir-shikara',      'PORTRAIT', 'Kashmir Shikara',      'Snowy', 'On a shikara in snowy Kashmir.', 0, 'LIVE', '{"prompt":"the same couple on a shikara on Dal Lake in snowy Kashmir, pheran shawls, misty mountains"}', 16, now(), now()),
(gen_random_uuid(), 'goa-beach',            'PORTRAIT', 'Goa Beach Sunset',     'Breezy', 'Barefoot on a Goa beach.', 0, 'LIVE', '{"prompt":"the same couple barefoot on a Goa beach at sunset, linen outfits, waves, golden backlight"}', 17, now(), now()),
(gen_random_uuid(), 'floral-fantasy',       'PORTRAIT', 'Floral Fantasy',       'Dreamy', 'Floral crowns in a fantasy garden.', 0, 'LIVE', '{"prompt":"the same couple with floral crowns in a fantasy garden of marigolds and roses, soft glow, ethereal"}', 18, now(), now()),
(gen_random_uuid(), 'garba-night',          'PORTRAIT', 'Garba Night',          'Festive', 'Dancing garba in chaniya choli.', 0, 'LIVE', '{"prompt":"the same couple dancing garba at Navratri night, chaniya choli and kediyu, dandiya sticks, festive lights"}', 19, now(), now()),
(gen_random_uuid(), 'temple-gold-relief',   'PORTRAIT', 'Temple Gold Relief',   'Ultra premium', 'As a gold temple relief carving.', 0, 'LIVE', '{"prompt":"the same couple as a golden South Indian temple relief carving, embossed metal, intricate ornament, black background"}', 20, now(), now());

INSERT INTO inv_template (id, code, kind, name, mood, description, price_paise, status, spec, sort_order, created_at, updated_at) VALUES
(gen_random_uuid(), 'cover-reveal',      'VIDEO', 'Cover Reveal',      '15 seconds', 'Your names and date revealed with motion, made for WhatsApp status.', 0, 'LIVE', '{"seconds":15,"aspect":"9:16","scenes":["cover","names","date"]}', 1, now(), now()),
(gen_random_uuid(), 'story-of-us',       'VIDEO', 'Story of Us',       '30 seconds', 'Your photos with captions, how you met to the wedding.', 0, 'LIVE', '{"seconds":30,"aspect":"9:16","scenes":["cover","memories","names","events"]}', 2, now(), now()),
(gen_random_uuid(), 'event-countdown',   'VIDEO', 'Event Countdown',   '20 seconds', 'Each function counts down to the wedding day.', 0, 'LIVE', '{"seconds":20,"aspect":"9:16","scenes":["cover","events","venue"]}', 3, now(), now()),
(gen_random_uuid(), 'family-intro',      'VIDEO', 'Family Introduction','30 seconds', 'Both families introduced, kankotri style.', 0, 'LIVE', '{"seconds":30,"aspect":"9:16","scenes":["cover","families","events"]}', 4, now(), now()),
(gen_random_uuid(), 'save-the-date',     'VIDEO', 'Save the Date',     '10 seconds', 'A quick save-the-date.', 0, 'LIVE', '{"seconds":10,"aspect":"9:16","scenes":["names","date"]}', 5, now(), now());
