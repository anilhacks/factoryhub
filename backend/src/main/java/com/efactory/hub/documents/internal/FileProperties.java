package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.iam.Audience;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Upload and download rules (D-27, NFR-03, NFR-06). */
@ConfigurationProperties("factoryhub.files")
record FileProperties(DataSize partSize, Duration uploadTtl, Duration partUrlTtl, Duration downloadUrlTtl,
        Map<FilePurpose, PurposeRule> purposes) {

    /**
     * @param bucket           logical bucket
     * @param audience         whose company the file belongs to; the uploader must be a user of it
     * @param uploadPermission permission the uploader needs
     * @param readPermissions  staff permissions that may download any company's file of this purpose
     */
    record PurposeRule(String bucket, Audience audience, String uploadPermission, List<String> readPermissions,
            DataSize maxSize, List<String> types) {

        PurposeRule {
            readPermissions = readPermissions == null ? List.of() : List.copyOf(readPermissions);
            types = types == null ? List.of() : List.copyOf(types);
        }
    }
}
