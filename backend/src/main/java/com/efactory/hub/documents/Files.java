package com.efactory.hub.documents;

import java.util.Optional;
import java.util.UUID;

/** Uploaded files, for other modules: they keep only the file ID and ask here before using one. */
public interface Files {

    /**
     * The file, if it finished uploading, passed its checks, has this purpose and belongs to this
     * company; otherwise FILE_NOT_USABLE (400). Call it before attaching a file to a record.
     */
    FileInfo requireUsable(UUID fileId, FilePurpose purpose, UUID tenantId);

    Optional<FileInfo> find(UUID fileId);
}
