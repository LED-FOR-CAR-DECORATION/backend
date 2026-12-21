package com.lumintra.backend.media;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.lumintra.backend.media.domain.service.MediaReferenceParser;
import com.lumintra.backend.media.infrastructure.integration.GcsMediaContentReader;
import com.lumintra.backend.shared.exception.media.InvalidMediaUrlException;
import com.lumintra.backend.shared.exception.media.StorageServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GcsMediaContentReaderTest {

    private static final String PRIVATE_KEY = "commissions/references/42/a.png";

    private final Storage storage = mock(Storage.class);
    private final Blob blob = mock(Blob.class);
    private GcsMediaContentReader reader;

    @BeforeEach
    void setUp() {
        reader = new GcsMediaContentReader(storage,
                new MediaReferenceParser("https://cdn.example.com", "pub", "priv"), "pub", "priv");
        when(blob.getContentType()).thenReturn("image/PNG");
        when(blob.getSize()).thenReturn(3L);
        when(blob.getContent()).thenReturn(new byte[]{1, 2, 3});
    }

    @Test
    @DisplayName("N: Private keys are read from the private bucket and CDN URLs from the public one")
    void readImage_picksBucket() {
        when(storage.get(BlobId.of("priv", PRIVATE_KEY))).thenReturn(blob);
        when(storage.get(BlobId.of("pub", "store/x.png"))).thenReturn(blob);

        assertThat(reader.readImage(PRIVATE_KEY).contentType()).isEqualTo("image/png");
        assertThat(reader.readImage("https://cdn.example.com/store/x.png").bytes()).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("A: URLs outside our media hosts are rejected without any request")
    void readImage_foreignUrl_rejected() {
        assertThatThrownBy(() -> reader.readImage("https://evil.example.org/x.png"))
                .isInstanceOf(InvalidMediaUrlException.class);
        verifyNoInteractions(storage);
    }

    @Test
    @DisplayName("A: Missing, oversized and non-raster files are rejected before the content is downloaded")
    void readImage_unusableFiles_rejected() {
        assertThatThrownBy(() -> reader.readImage(PRIVATE_KEY)).isInstanceOf(InvalidMediaUrlException.class);

        when(storage.get(any(BlobId.class))).thenReturn(blob);
        when(blob.getSize()).thenReturn(10_485_761L);
        assertThatThrownBy(() -> reader.readImage(PRIVATE_KEY)).isInstanceOf(InvalidMediaUrlException.class);
        when(blob.getContentType()).thenReturn("image/svg+xml");
        assertThatThrownBy(() -> reader.readImage(PRIVATE_KEY)).isInstanceOf(InvalidMediaUrlException.class);
        verify(blob, never()).getContent();
    }

    @Test
    @DisplayName("A: Storage failures surface as a storage error")
    void readImage_storageFailure() {
        when(storage.get(any(BlobId.class))).thenThrow(new IllegalStateException("down"));
        assertThatThrownBy(() -> reader.readImage(PRIVATE_KEY)).isInstanceOf(StorageServiceException.class);
    }
}
