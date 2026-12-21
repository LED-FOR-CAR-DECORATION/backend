package com.lumintra.backend.media.domain.service;

/**
 * Reads the bytes of an image stored on our own media buckets, for callers that must proxy it instead of handing
 * out a URL (browsers cannot read cross-origin pixels into a canvas). Callers are responsible for authorization.
 */
public interface MediaContentReader {

    /**
     * @param storedReference object key or media URL as persisted; references outside our media hosts are rejected
     *                        and never fetched
     */
    ImageContent readImage(String storedReference);

    record ImageContent(String contentType, byte[] bytes) {
    }
}
