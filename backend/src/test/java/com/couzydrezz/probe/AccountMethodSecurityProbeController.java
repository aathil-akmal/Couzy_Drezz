package com.couzydrezz.probe;

import com.couzydrezz.security.AuthenticatedUser;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint under {@code /api/v1/account/**}, which the HTTP filter
 * chain permits for both CUSTOMER and ADMIN. Reaching it as a customer proves
 * {@code @PreAuthorize} denies the call at the method-security layer (403),
 * independently of the {@code /admin/**} path rule.
 */
@RestController
@RequestMapping("/api/v1/account")
public class AccountMethodSecurityProbeController {

    @GetMapping("/probe/admin-only")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> adminOnly(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Map.of("userId", principal.userId(), "roles", principal.roles());
    }
}
