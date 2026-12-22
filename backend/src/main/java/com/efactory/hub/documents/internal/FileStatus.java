package com.efactory.hub.documents.internal;

enum FileStatus {
    /** Parts are being uploaded. */
    UPLOADING,
    /** Complete and checked; may be attached to records and downloaded. */
    AVAILABLE,
    /** Content did not match the declared type; the object was deleted. */
    REJECTED,
    /** Cancelled by the uploader or expired unfinished. */
    ABORTED
}
