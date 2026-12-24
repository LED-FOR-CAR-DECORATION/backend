package com.lumintra.backend.store;

import com.lumintra.backend.store.domain.model.YoutubeVideoLink;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class YoutubeVideoLinkTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.youtube.com/watch?v=3AVt0jK6KXk",
            "https://www.youtube.com/watch?v=3AVt0jK6KXk&t=12s",
            "https://m.youtube.com/watch?v=3AVt0jK6KXk",
            "https://youtu.be/3AVt0jK6KXk?si=abc",
            "https://www.youtube.com/shorts/3AVt0jK6KXk",
            "https://www.youtube.com/embed/3AVt0jK6KXk"
    })
    void normalizesEveryYoutubeForm(String link) {
        assertThat(link).matches(YoutubeVideoLink.OPTIONAL_LINK_REGEX);
        assertThat(YoutubeVideoLink.normalize(link)).isEqualTo("https://www.youtube.com/watch?v=3AVt0jK6KXk");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://vimeo.com/123456789",
            "https://youtube.com.evil.example/watch?v=3AVt0jK6KXk",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/@lumintra",
            "javascript:alert(1)"
    })
    void rejectsOtherLinks(String link) {
        assertThat(link).doesNotMatch(YoutubeVideoLink.OPTIONAL_LINK_REGEX);
    }

    @Test
    void normalizeIgnoresSurroundingSpaces() {
        assertThat(YoutubeVideoLink.normalize("  https://youtu.be/3AVt0jK6KXk "))
                .isEqualTo("https://www.youtube.com/watch?v=3AVt0jK6KXk");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void blankMeansNoVideo(String link) {
        assertThat(YoutubeVideoLink.normalize(link)).isNull();
    }
}
