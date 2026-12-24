package com.lumintra.backend.store.domain.model;

import java.util.regex.Pattern;

/** Accepts the usual ways of copying a YouTube link and reduces them to one stored form. */
public final class YoutubeVideoLink {
    /** Also matches an empty string, which callers use to say "no video". */
    public static final String OPTIONAL_LINK_REGEX =
            "^$|^https?://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?(?:[^\\s#]*&)?v=|shorts/|embed/|live/)"
                    + "|youtu\\.be/)([A-Za-z0-9_-]{11})(?:[?&#/]\\S*)?$";

    private static final Pattern OPTIONAL_LINK = Pattern.compile(OPTIONAL_LINK_REGEX);

    private YoutubeVideoLink() {}

    /** @return {@code https://www.youtube.com/watch?v=...}, or null when the link is null or blank */
    public static String normalize(String link) {
        if (link == null || link.isBlank()) {
            return null;
        }
        var matcher = OPTIONAL_LINK.matcher(link.strip());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a YouTube video link");
        }
        return "https://www.youtube.com/watch?v=" + matcher.group(1);
    }
}
