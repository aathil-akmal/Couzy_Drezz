package com.couzydrezz.common.health;

/** Public health payload: overall status and the running application version. */
public record HealthResponse(String status, String version) {
}
