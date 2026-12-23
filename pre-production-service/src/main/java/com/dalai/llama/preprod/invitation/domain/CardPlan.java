package com.dalai.llama.preprod.invitation.domain;

/** The card's plan, cheapest first (upgrades only go up the list).
 * <ul>
 *   <li>FREE: the e-card and its link, published by a signed-up couple at no charge, with our logo
 *       and our promotions on it; a guest list of up to {@link #FREE_GUEST_LIMIT} (names and
 *       WhatsApp numbers), each sent the shared card.</li>
 *   <li>LINK: an earlier paid plan (the card without our marks, no guest tool); no longer sold.</li>
 *   <li>GUESTS: card + guest management: any number of guests, each opening a card with their own name.</li>
 *   <li>VIDEO: GUESTS plus the card as a video, with a song the couple uploads.</li>
 *   <li>VIDEO_MUSIC: VIDEO plus a song made for them with AI.</li>
 * </ul> */
public enum CardPlan {
    FREE, LINK, GUESTS, VIDEO, VIDEO_MUSIC;

    /** How many guests a card on the free plan can list. */
    public static final int FREE_GUEST_LIMIT = 100;

    public boolean paid() {
        return this != FREE;
    }

    /** Each guest opens a card with their own name and only their functions. */
    public boolean personalCards() {
        return this == GUESTS || this == VIDEO || this == VIDEO_MUSIC;
    }

    /** The card as a video comes with the plan. */
    public boolean video() {
        return this == VIDEO || this == VIDEO_MUSIC;
    }

    /** A song made with AI comes with the plan. */
    public boolean aiMusic() {
        return this == VIDEO_MUSIC;
    }

    /** Plans a couple can buy now (LINK is kept only for cards already on it). */
    public boolean onSale() {
        return this == GUESTS || this == VIDEO || this == VIDEO_MUSIC;
    }

    /** The guest list's size limit: {@link #FREE_GUEST_LIMIT} on a free card. A draft has none yet
     * (a couple building a long list before paying is not stopped); publishing it free checks it. */
    public static int guestLimit(CardPlan plan) {
        return plan == FREE ? FREE_GUEST_LIMIT : Integer.MAX_VALUE;
    }
}
