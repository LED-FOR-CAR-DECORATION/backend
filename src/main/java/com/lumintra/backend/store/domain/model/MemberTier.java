package com.lumintra.backend.store.domain.model;

/** Membership rank shown on customer avatars, lowest first. Also names the built-in frame styles. */
public enum MemberTier {
    BRONZE("ĐỒNG"),
    SILVER("BẠC"),
    GOLD("VÀNG"),
    LEGEND("HUYỀN THOẠI");

    private final String defaultName;

    MemberTier(String defaultName) {
        this.defaultName = defaultName;
    }

    public String defaultName() {
        return defaultName;
    }
}
