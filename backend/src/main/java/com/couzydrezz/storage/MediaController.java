package com.couzydrezz.storage;

import com.couzydrezz.common.exception.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read-only media route backed by the local-disk storage adapter. Keys
 * are allowlisted and resolved inside the storage root; never touches MySQL.
 * Product images are generated as products/{productId}/{random}.{ext}.
 */
@RestController
@RequestMapping("/api/v1/media")
@Tag(name = "Media", description = "Public product image delivery")
public class MediaController {

    private final StoragePort storagePort;

    public MediaController(StoragePort storagePort) {
        this.storagePort = storagePort;
    }

    @GetMapping("/{folder}/{productId}/{filename}")
    @Operation(summary = "Fetch a stored product image by its generated storage key")
    public ResponseEntity<byte[]> media(
            @PathVariable String folder,
            @PathVariable String productId,
            @PathVariable String filename) {
        String key = folder + "/" + productId + "/" + filename;
        if (!SafeStorageKey.isValid(key)) {
            throw notFound();
        }
        Optional<String> contentType = MediaTypes.forKey(key);
        Optional<byte[]> content = storagePort.get(key);
        if (contentType.isEmpty() || content.isEmpty()) {
            throw notFound();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType.get()))
                .cacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable())
                .body(content.get());
    }

    private static ApiException notFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The requested image does not exist.");
    }
}
