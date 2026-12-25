package com.couzydrezz.storage;

import java.util.Optional;

/**
 * Port for storing image binaries (Sections 4.3, 13.2). The local-disk adapter
 * backs development; an S3-compatible adapter is deferred to a later phase.
 */
public interface StoragePort {

    void put(String key, byte[] content);

    Optional<byte[]> get(String key);

    void delete(String key);
}
