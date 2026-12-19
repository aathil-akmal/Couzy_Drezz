package com.couzydrezz.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class PageResponseTest {

    @Test
    void of_builds_the_public_envelope_and_derives_total_pages() {
        PageResponse<String> response = PageResponse.of(List.of("a", "b"), 1, 2, 7);

        assertThat(response.items()).containsExactly("a", "b");
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(2);
        assertThat(response.totalItems()).isEqualTo(7);
        assertThat(response.totalPages()).isEqualTo(4);
    }

    @Test
    void of_returns_zero_pages_for_an_empty_result() {
        PageResponse<String> response = PageResponse.of(List.of(), 1, 20, 0);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalPages()).isZero();
    }

    @Test
    void from_converts_spring_data_zero_based_page_numbers() {
        PageImpl<String> springPage = new PageImpl<>(List.of("c", "d"), PageRequest.of(1, 2), 5);

        PageResponse<String> response = PageResponse.from(springPage);

        assertThat(response.items()).containsExactly("c", "d");
        assertThat(response.page()).isEqualTo(2);
        assertThat(response.pageSize()).isEqualTo(2);
        assertThat(response.totalItems()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void rejects_invalid_paging_arguments() {
        assertThatIllegalArgumentException().isThrownBy(() -> PageResponse.of(List.of(), 0, 20, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> PageResponse.of(List.of(), 1, 0, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> PageResponse.of(List.of(), 1, 20, -1));
    }
}
