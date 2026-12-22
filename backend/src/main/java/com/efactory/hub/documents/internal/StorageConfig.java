package com.efactory.hub.documents.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/** Wires the storage port to the S3 adapter and, locally, creates the buckets (D-23). */
@Configuration(proxyBeanMethods = false)
class StorageConfig {

    @Bean(destroyMethod = "close")
    S3ObjectStorage objectStorage(StorageProperties properties) {
        return new S3ObjectStorage(properties);
    }

    @Bean
    BucketSetUp bucketSetUp(ObjectStorage storage, StorageProperties properties,
            @Value("${factoryhub.iam.policy.app-base-url:}") String appBaseUrl) {
        return new BucketSetUp(storage, properties, appBaseUrl);
    }

    /** Local development only ({@code create-buckets: true}); elsewhere buckets come from infrastructure code. */
    static class BucketSetUp {

        private final ObjectStorage storage;
        private final StorageProperties properties;
        private final String appBaseUrl;

        BucketSetUp(ObjectStorage storage, StorageProperties properties, String appBaseUrl) {
            this.storage = storage;
            this.properties = properties;
            this.appBaseUrl = appBaseUrl;
        }

        @EventListener(ApplicationReadyEvent.class)
        void createBuckets() {
            if (properties.createBuckets()) {
                properties.buckets().values().forEach(bucket -> storage.ensureBucket(bucket, appBaseUrl));
            }
        }
    }
}
