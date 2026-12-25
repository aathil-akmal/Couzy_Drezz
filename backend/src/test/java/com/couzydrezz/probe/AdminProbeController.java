package com.couzydrezz.probe;

import com.couzydrezz.security.AuthenticatedUser;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint under the production {@code /api/v1/admin/**} path rule.
 * It proves that an ADMIN reaches a method-secured admin route and that
 * customers are rejected before any controller runs. No public admin API is
 * invented in Phase 1.
 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminProbeController {

    @GetMapping("/probe")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> probe(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Map.of("userId", principal.userId(), "roles", principal.roles());
    }
}
