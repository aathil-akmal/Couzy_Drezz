package com.couzydrezz.storage;

import com.couzydrezz.config.StorageProperties;
import org.springframework.stereotype.Component;

/**
 * Derives a public image URL from a storage key: the CDN base when configured,
 * otherwise the local media route.
 */
@Component
public class MediaUrlResolver {

    private final String cdnBaseUrl;

    public MediaUrlResolver(StorageProperties properties) {
        this.cdnBaseUrl = properties.cdnBaseUrl();
    }

    public String resolve(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return null;
        }
        String key = SafeStorageKey.stripLeadingSlash(storageKey);
        if (cdnBaseUrl.isEmpty()) {
            return "/api/v1/media/" + key;
        }
        String base = cdnBaseUrl.endsWith("/") ? cdnBaseUrl.substring(0, cdnBaseUrl.length() - 1) : cdnBaseUrl;
        return base + "/" + key;
    }
}
