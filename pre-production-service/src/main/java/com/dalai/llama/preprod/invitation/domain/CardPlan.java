package com.dalai.llama.preprod.invitation.domain;

/** The card's plan. FREE: the card and its link, published by a signed-up couple at no charge,
 * with our stamp and our own promotions on it. LINK: paid, the same without them. GUESTS: paid,
 * also the guest list, a personal card per guest and the send tool. */
public enum CardPlan {
    FREE, LINK, GUESTS;

    public boolean paid() {
        return this != FREE;
    }
}
