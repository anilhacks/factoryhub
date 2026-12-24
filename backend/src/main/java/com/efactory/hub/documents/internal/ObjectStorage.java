package com.efactory.hub.documents.internal;

import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Storage port (D-23). The S3 adapter serves Amazon S3 and S3-compatible servers; an Azure Blob adapter
 * would implement the same operations with SAS URLs if O-18 chooses Azure. Buckets here are real names.
 */
public interface ObjectStorage {

    /** Starts a multipart upload whose parts are each checked with SHA-256; returns the upload ID. */
    String startMultipartUpload(String bucket, String key, String contentType);

    /** A URL the browser can PUT one part to, and the headers it must send with it. */
    PresignedRequest presignPart(String bucket, String key, String uploadId, int partNumber, long length,
            String sha256Base64, Duration validFor);

    List<UploadedPart> listParts(String bucket, String key, String uploadId);

    void completeMultipartUpload(String bucket, String key, String uploadId, List<UploadedPart> parts);

    void abortMultipartUpload(String bucket, String key, String uploadId);

    /** A whole object, for example a photo placed in a generated report. Use for small objects only. */
    byte[] read(String bucket, String key);

    /** The first bytes of an object, to check its type. */
    byte[] readStart(String bucket, String key, int length);

    void delete(String bucket, String key);

    /** Stores a whole object the server made itself, such as a generated PDF. */
    void put(String bucket, String key, byte[] bytes, String contentType);

    /** A URL that downloads the object with the given name: as an attachment, or {@code inline} for viewing. */
    URL presignDownload(String bucket, String key, String fileName, String contentType, Duration validFor,
            boolean inline);

    /** Creates the bucket if missing and lets the web app upload to it from {@code allowedOrigin}. */
    void ensureBucket(String bucket, String allowedOrigin);

    record PresignedRequest(URL url, Map<String, String> headers) {
    }

    record UploadedPart(int partNumber, long size, String eTag, String sha256Base64) {
    }
}
