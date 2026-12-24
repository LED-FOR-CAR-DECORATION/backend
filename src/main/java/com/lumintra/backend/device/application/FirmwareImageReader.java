package com.lumintra.backend.device.application;

import com.lumintra.backend.shared.exception.device.InvalidFirmwareBinaryException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Reads an uploaded firmware file, rejects anything that is not an ESP32 image, and hashes it. */
@Component
public class FirmwareImageReader {

    static final byte ESP_IMAGE_MAGIC = (byte) 0xE9;
    /** The device firmware rejects images smaller than this (OtaManager: {@code size < 288}). */
    static final int MIN_IMAGE_BYTES = 288;

    private final long maxSizeBytes;

    public FirmwareImageReader(@Value("${app.firmware.max-size-bytes:1966080}") long maxSizeBytes) {
        this.maxSizeBytes = maxSizeBytes;
    }

    /** @throws InvalidFirmwareBinaryException when the file is empty, unreadable, the wrong size or not an ESP32 image */
    public FirmwareImage read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidFirmwareBinaryException("Firmware file is empty.");
        }
        if (file.getSize() > maxSizeBytes) {
            throw new InvalidFirmwareBinaryException(
                    "Firmware file exceeds the maximum size of " + maxSizeBytes + " bytes.");
        }
        byte[] binary;
        try {
            binary = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidFirmwareBinaryException("Firmware file could not be read.");
        }
        if (binary.length > maxSizeBytes) {
            throw new InvalidFirmwareBinaryException(
                    "Firmware file exceeds the maximum size of " + maxSizeBytes + " bytes.");
        }
        if (binary.length < MIN_IMAGE_BYTES) {
            throw new InvalidFirmwareBinaryException(
                    "Firmware file is too small to be an ESP32 image (minimum " + MIN_IMAGE_BYTES + " bytes).");
        }
        if (binary[0] != ESP_IMAGE_MAGIC) {
            throw new InvalidFirmwareBinaryException("Firmware file is not an ESP32 image (missing 0xE9 magic byte).");
        }
        return new FirmwareImage(binary, sha256Hex(binary));
    }

    static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    /** A validated firmware image and its SHA-256 in lowercase hex. */
    public record FirmwareImage(byte[] content, String sha256) {
    }
}
