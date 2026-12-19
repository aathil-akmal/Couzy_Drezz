package com.couzydrezz.common.health;

import com.couzydrezz.config.AppProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The single public endpoint for Phase 0 (Section 11, Phase 0). */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final AppProperties properties;

    public HealthController(AppProperties properties) {
        this.properties = properties;
    }

    @GetMapping
    public HealthResponse health() {
        return new HealthResponse("UP", properties.version());
    }
}
