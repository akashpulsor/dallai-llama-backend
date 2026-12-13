package com.dalai.llama.preprod.invitation.dto;

/** Error body for every invitation endpoint: a stable machine code plus a human sentence. */
public record ApiError(String code, String message) {}
