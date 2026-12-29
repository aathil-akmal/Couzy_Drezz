package com.couzydrezz.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IdempotencyHasherTest {

    @Test
    void hash_covers_method_path_and_body_keys_sorted_deterministically() {
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("b", 2);
        first.put("a", "one");
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("a", "one");
        second.put("b", 2);
        assertThat(IdempotencyHasher.hash("post", "/api/v1/account/orders", first))
                .isEqualTo(IdempotencyHasher.hash("POST", "/api/v1/account/orders", second))
                .hasSize(64);
        assertThat(IdempotencyHasher.hash("POST", "/api/v1/account/orders", first))
                .isNotEqualTo(IdempotencyHasher.hash("POST", "/api/v1/account/orders", Map.of("a", "two", "b", 2)));
        assertThat(IdempotencyHasher.hash("POST", "/api/v1/account/orders", first))
                .isNotEqualTo(IdempotencyHasher.hash("POST", "/api/v1/other", first));
    }
}
