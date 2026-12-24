package com.efactory.hub.documents;

import java.util.UUID;

/**
 * The bytes of an accepted file, for server-side processing such as anonymising a drawing (FR-OR-04).
 * Reads the whole file into memory: files above {@link #MAX_BYTES} are refused with FILE_TOO_LARGE_TO_PROCESS.
 */
public interface FileContents {

    long MAX_BYTES = 100L * 1024 * 1024;

    /** The file's content; FILE_NOT_FOUND (404) if it is missing or not finished uploading. */
    byte[] read(UUID fileId);
}
