package com.dalai.llama.preprod.invitation.domain;

/** Creator templates go DRAFT -> IN_REVIEW -> LIVE (or REJECTED); only LIVE ones are offered. */
public enum TemplateStatus { DRAFT, IN_REVIEW, LIVE, REJECTED }
