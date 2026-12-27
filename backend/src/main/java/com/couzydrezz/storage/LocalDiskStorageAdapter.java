package com.couzydrezz.storage;

import com.couzydrezz.config.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Local-disk implementation of {@link StoragePort} rooted at a configurable directory. */
@Component
public class LocalDiskStorageAdapter implements StoragePort {

    private final Path root;

    public LocalDiskStorageAdapter(StorageProperties properties) {
        if (!"local".equalsIgnoreCase(properties.provider())) {
            throw new IllegalStateException(
                    "STORAGE_PROVIDER=" + properties.provider()
                            + " is not available in Phase 2; only the local-disk adapter is implemented "
                            + "(S3-compatible adapter deferred, see docs/phase-notes/phase-2.md).");
        }
        this.root = Path.of(properties.localDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not create local storage directory", exception);
        }
    }

    public Path root() {
        return root;
    }

    @Override
    public void put(String key, byte[] content) {
        Path target = resolveSafe(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not store image", exception);
        }
    }

    @Override
    public Optional<byte[]> get(String key) {
        if (!SafeStorageKey.isValid(key)) {
            return Optional.empty();
        }
        Path target = resolveSafe(key);
        if (!Files.isRegularFile(target)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(target));
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not read image", exception);
        }
    }

    @Override
    public void delete(String key) {
        if (!SafeStorageKey.isValid(key)) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafe(key));
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not delete image", exception);
        }
    }

    private Path resolveSafe(String key) {
        if (!SafeStorageKey.isValid(key)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        Path resolved = root.resolve(key).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Storage key escapes the storage root");
        }
        return resolved;
    }
}
