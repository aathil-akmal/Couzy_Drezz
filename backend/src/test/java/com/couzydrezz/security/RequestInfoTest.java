package com.couzydrezz.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.config.TrustedProxyProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RequestInfoTest {

    @Test
    void defaults_to_remote_address_and_ignores_forwarded_for() {
        RequestInfo requestInfo = new RequestInfo(new TrustedProxyProperties(List.of()));
        MockHttpServletRequest request = request("203.0.113.10");
        request.addHeader("X-Forwarded-For", "198.51.100.7");

        assertThat(requestInfo.ip(request)).isEqualTo("203.0.113.10");
    }

    @Test
    void untrusted_remote_address_cannot_supply_forwarded_for() {
        RequestInfo requestInfo = new RequestInfo(new TrustedProxyProperties(List.of("10.0.0.0/8")));
        MockHttpServletRequest request = request("203.0.113.10");
        request.addHeader("X-Forwarded-For", "198.51.100.7");

        assertThat(requestInfo.ip(request)).isEqualTo("203.0.113.10");
    }

    @Test
    void trusted_proxy_returns_the_rightmost_untrusted_hop() {
        RequestInfo requestInfo = new RequestInfo(new TrustedProxyProperties(List.of("10.0.0.0/8", "192.168.1.5")));
        MockHttpServletRequest request = request("10.0.0.2");
        // A client-supplied left entry must not override the hop appended by the proxy.
        request.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.7, 10.0.0.1");

        assertThat(requestInfo.ip(request)).isEqualTo("198.51.100.7");
    }

    @Test
    void trusted_proxy_accepts_ipv6_and_cidr_entries() {
        RequestInfo requestInfo = new RequestInfo(new TrustedProxyProperties(List.of("2001:db8::/32", "::1")));
        MockHttpServletRequest request = request("2001:db8::1");
        request.addHeader("X-Forwarded-For", "2001:db8::2, 203.0.113.44");

        assertThat(requestInfo.ip(request)).isEqualTo("203.0.113.44");

        MockHttpServletRequest ipv4Mapped = request("::ffff:10.0.0.5");
        RequestInfo ipv4Proxies = new RequestInfo(new TrustedProxyProperties(List.of("10.0.0.0/8")));
        ipv4Mapped.addHeader("X-Forwarded-For", "198.51.100.8");
        assertThat(ipv4Proxies.ip(ipv4Mapped)).isEqualTo("198.51.100.8");
    }

    @Test
    void malformed_forwarded_hop_stays_on_the_last_trusted_address() {
        RequestInfo requestInfo = new RequestInfo(new TrustedProxyProperties(List.of("10.0.0.0/8")));
        MockHttpServletRequest request = request("10.0.0.2");
        request.addHeader("X-Forwarded-For", "198.51.100.7, not-an-ip");

        assertThat(requestInfo.ip(request)).isEqualTo("10.0.0.2");
    }

    @Test
    void invalid_trusted_proxy_configuration_fails_fast() {
        assertThatThrownBy(() -> new RequestInfo(new TrustedProxyProperties(List.of("not-a-proxy"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid trusted proxy entry");
        assertThatThrownBy(() -> new RequestInfo(new TrustedProxyProperties(List.of("10.0.0.0/33"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid trusted proxy entry");
    }

    private static MockHttpServletRequest request(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddress);
        return request;
    }
}
