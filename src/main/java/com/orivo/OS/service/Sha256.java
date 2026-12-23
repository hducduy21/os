package com.orivo.OS.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 of a document.
 *
 * @author Claude Code
 */
public final class Sha256 {

    private Sha256() {
    }

    /**
     * Hashes bytes.
     *
     * @param content the content
     * @return lower-case hex, 64 characters
     */
    public static String hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
