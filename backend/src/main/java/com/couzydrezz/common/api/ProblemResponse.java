package com.couzydrezz.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.net.URI;
import java.util.List;

/**
 * Documentation-only shape of RFC 9457 problem responses (Section 7.17).
 * Runtime responses are built by {@code GlobalExceptionHandler} and the
 * security handlers; this record keeps the committed OpenAPI document exact.
 */
@Schema(name = "Problem", description = "Problem details response with a stable application error code")
public record ProblemResponse(
        URI type,
        String title,
        int status,
        String detail,
        URI instance,
        String code,
        List<FieldViolation> fieldErrors) {}
