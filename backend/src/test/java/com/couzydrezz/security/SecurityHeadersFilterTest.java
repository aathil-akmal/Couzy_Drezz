package com.couzydrezz.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SecurityHeadersFilterTest {

    @Test
    void default_csp_allows_own_origin_data_images_and_no_external_cdn() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter("");
        MockHttpServletResponse response = runFilter(filter);

        assertThat(response.getHeader("Strict-Transport-Security"))
                .isEqualTo("max-age=31536000; includeSubDomains");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        String csp = response.getHeader("Content-Security-Policy");
        assertThat(csp)
                .contains("default-src 'self'")
                .contains("script-src 'self'")
                .contains("img-src 'self' data:;")
                .contains("object-src 'none'")
                .contains("frame-ancestors 'none'")
                .doesNotContain("unsafe-eval")
                .doesNotContain("unsafe-inline");
    }

    @Test
    void configured_image_cdn_origin_is_added_to_img_src() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter("https://cdn.example.test");
        MockHttpServletResponse response = runFilter(filter);

        String csp = response.getHeader("Content-Security-Policy");
        assertThat(csp).contains("img-src 'self' data: https://cdn.example.test;");
        assertThat(csp).contains("script-src 'self';");
    }

    private static MockHttpServletResponse runFilter(SecurityHeadersFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continued = new AtomicBoolean(false);
        FilterChain chain = (servletRequest, servletResponse) -> continued.set(true);
        filter.doFilter(request, response, chain);
        assertThat(continued).isTrue();
        return response;
    }
}
