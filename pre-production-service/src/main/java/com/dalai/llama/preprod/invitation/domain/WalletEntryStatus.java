package com.dalai.llama.preprod.invitation.domain;

/** A recharge waits PENDING until ops confirm the UPI payment; charges post at once. */
public enum WalletEntryStatus { PENDING, POSTED, REJECTED }
