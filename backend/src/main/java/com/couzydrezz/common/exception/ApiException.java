package com.couzydrezz.common.exception;

import com.couzydrezz.common.api.FieldViolation;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for failures that map to an RFC 7807 problem response
 * with a stable machine-readable {@code code}.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;
    private final List<FieldViolation> fieldErrors;

    public ApiException(HttpStatus status, String code, String title, String detail) {
        this(status, code, title, detail, List.of());
    }

    public ApiException(
            HttpStatus status,
            String code,
            String title,
            String detail,
            List<FieldViolation> fieldErrors) {
        super(detail);
        this.status = status;
        this.code = code;
        this.title = title;
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public List<FieldViolation> getFieldErrors() {
        return fieldErrors;
    }
}
