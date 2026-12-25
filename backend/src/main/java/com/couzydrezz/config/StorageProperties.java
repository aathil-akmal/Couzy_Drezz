package com.couzydrezz.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Storage configuration (Section 13.4). Local disk is the Phase 2 adapter; the
 * S3-compatible adapter is deferred and recorded in the Phase 2 notes.
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(String provider, String localDir, String cdnBaseUrl) {

    public StorageProperties {
        provider = provider == null || provider.isBlank() ? "local" : provider.trim();
        localDir = localDir == null || localDir.isBlank() ? "uploads" : localDir.trim();
        cdnBaseUrl = cdnBaseUrl == null ? "" : cdnBaseUrl.trim();
    }
}
