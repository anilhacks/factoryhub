package com.efactory.hub.documents.internal;

import java.util.Arrays;
import java.util.Map;

/** Checks a file's first bytes against its declared type (D-27), so a renamed file is refused. */
final class FileTypes {

    private static final Map<String, byte[][]> SIGNATURES = Map.of(
            "application/pdf", new byte[][] {{'%', 'P', 'D', 'F', '-'}},
            "image/png", new byte[][] {{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}},
            "image/jpeg", new byte[][] {{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}});

    static final int BYTES_NEEDED = 16;

    private FileTypes() {
    }

    /** True if the start matches the type; types without a known signature are accepted. */
    static boolean matches(String contentType, byte[] start) {
        byte[][] signatures = SIGNATURES.get(contentType);
        if (signatures == null) {
            return true;
        }
        for (byte[] signature : signatures) {
            if (start.length >= signature.length
                    && Arrays.equals(Arrays.copyOf(start, signature.length), signature)) {
                return true;
            }
        }
        return false;
    }
}
