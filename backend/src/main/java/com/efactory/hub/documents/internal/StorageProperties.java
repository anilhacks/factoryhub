package com.efactory.hub.documents.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Connection to object storage (D-23). With no endpoint the S3 adapter uses Amazon S3; with no keys it
 * uses the default AWS credential chain (the task role in production).
 *
 * @param buckets logical bucket (originals, anonymised, evidence, documents) to real bucket name
 */
@ConfigurationProperties("factoryhub.storage")
record StorageProperties(String endpoint, String region, String accessKey, String secretKey, boolean pathStyle,
        boolean createBuckets, Map<String, String> buckets) {

    String bucket(String logical) {
        String name = buckets == null ? null : buckets.get(logical);
        if (name == null || name.isBlank()) {
            throw new IllegalStateException("factoryhub.storage.buckets." + logical + " is not configured");
        }
        return name;
    }
}
