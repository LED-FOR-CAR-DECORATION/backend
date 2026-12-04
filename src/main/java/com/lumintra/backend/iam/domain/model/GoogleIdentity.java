package com.lumintra.backend.iam.domain.model;

/** Claims of a verified Google ID token. {@code email} is already trimmed and lower-cased. */
public record GoogleIdentity(String subject, String email, boolean emailVerified, String name, String pictureUrl) {}
