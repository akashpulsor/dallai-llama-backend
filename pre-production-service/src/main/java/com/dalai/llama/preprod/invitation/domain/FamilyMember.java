package com.dalai.llama.preprod.invitation.domain;

/** One line of the family block on a card, e.g. {"relation": "Grandparents", "name": "Smt. & Shri R.K. Sharma"}. */
public record FamilyMember(String relation, String name) {}
