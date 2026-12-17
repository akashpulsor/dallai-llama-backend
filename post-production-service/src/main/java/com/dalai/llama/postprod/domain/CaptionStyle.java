package com.dalai.llama.postprod.domain;

/** How burned-in captions look and move. Each has its own CaptionLook; the lettering is a separate
 * choice ({@link CaptionFont}), so any look can be set in any face. */
public enum CaptionStyle {
    NONE,
    /** Instagram Reels / Shorts: big bold capitals, three words at a time, the spoken word popped. */
    REEL,
    /** The whole line on screen, filling with colour word by word as it is spoken. */
    KARAOKE,
    /** White words on a dark rounded box, the TikTok look; readable over any picture. */
    BOXED,
    /** Plain film subtitles: small, white, thin outline, bottom of the frame. */
    CLASSIC,
    /** Soft gold lettering that fades in and out, for weddings and invitations. */
    ELEGANT,
    /** Words appear one after another, as if typed. */
    TYPEWRITER,
    /** White words with a glowing coloured outline, a few at a time. */
    NEON,
    /** Like REEL, but the spoken word sits on a coloured marker instead of turning yellow. */
    HIGHLIGHT
}
