package com.lumintra.backend.media.infrastructure.integration;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.lumintra.backend.media.domain.service.MediaContentReader;
import com.lumintra.backend.media.domain.service.MediaKeyGenerator;
import com.lumintra.backend.media.domain.service.MediaReferenceParser;
import com.lumintra.backend.shared.exception.media.InvalidMediaUrlException;
import com.lumintra.backend.shared.exception.media.StorageServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

@Service
public class GcsMediaContentReader implements MediaContentReader {

    private static final Logger log = LoggerFactory.getLogger(GcsMediaContentReader.class);

    /** Same limit the signed upload URLs enforce. */
    static final long MAX_IMAGE_BYTES = 10_485_760L;
    /** Raster formats only: an SVG served from the API origin could carry scripts. */
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

    private final Storage storage;
    private final MediaReferenceParser mediaReferenceParser;
    private final String publicBucket;
    private final String privateBucket;

    public GcsMediaContentReader(
            Storage storage,
            MediaReferenceParser mediaReferenceParser,
            @Value("${app.firebase.storage-bucket:lumintra-storage-default}") String publicBucket,
            @Value("${app.firebase.private-storage-bucket:}") String privateBucket) {
        this.storage = storage;
        this.mediaReferenceParser = mediaReferenceParser;
        this.publicBucket = publicBucket;
        this.privateBucket = privateBucket != null && !privateBucket.isBlank() ? privateBucket.trim() : publicBucket;
    }

    @Override
    public ImageContent readImage(String storedReference) {
        String objectKey = mediaReferenceParser.extractObjectKey(storedReference)
                .orElseThrow(() -> new InvalidMediaUrlException("This image is not stored on Lumintra media storage."));
        String bucket = MediaKeyGenerator.isPrivateKey(objectKey) ? privateBucket : publicBucket;

        Blob blob;
        byte[] bytes;
        String contentType;
        try {
            blob = storage.get(BlobId.of(bucket, objectKey));
            if (blob == null) {
                log.warn("Image missing from storage [bucket={}] [objectKey={}]", bucket, objectKey);
                throw new InvalidMediaUrlException("This image no longer exists in storage.");
            }
            contentType = normalizeContentType(blob.getContentType());
            if (!IMAGE_TYPES.contains(contentType)) {
                throw new InvalidMediaUrlException("This file is not a supported image (PNG, JPEG, GIF or WebP).");
            }
            if (blob.getSize() == null || blob.getSize() > MAX_IMAGE_BYTES) {
                throw new InvalidMediaUrlException("This image is larger than 10 MB.");
            }
            bytes = blob.getContent();
        } catch (InvalidMediaUrlException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to read image [bucket={}] [objectKey={}]", bucket, objectKey, ex);
            throw new StorageServiceException("Failed to read image: " + ex.getMessage(), ex);
        }
        return new ImageContent(contentType, bytes);
    }

    /** "image/PNG; charset=x" becomes "image/png"; missing types become an empty string. */
    private static String normalizeContentType(String raw) {
        return raw == null ? "" : raw.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }
}
