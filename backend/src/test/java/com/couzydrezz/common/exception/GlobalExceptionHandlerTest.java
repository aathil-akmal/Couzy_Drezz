package com.couzydrezz.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void api_exception_becomes_a_problem_json_response_with_a_stable_code() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/orders/42");
        ApiException exception = new ApiException(
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key reused",
                "Use a new idempotency key.");

        ResponseEntity<ProblemDetail> response = handler.handleApiException(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getType()).hasToString("https://couzydrezz.example/problems/idempotency-key-reused");
        assertThat(problem.getTitle()).isEqualTo("Idempotency key reused");
        assertThat(problem.getDetail()).isEqualTo("Use a new idempotency key.");
        assertThat(problem.getInstance()).hasToString("/api/v1/orders/42");
        assertThat(problem.getProperties()).containsEntry("code", "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void unexpected_exceptions_return_a_generic_internal_error() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/orders");
        IllegalStateException exception = new IllegalStateException("sensitive internal detail");

        ResponseEntity<ProblemDetail> response = handler.handleUnexpected(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getDetail()).isEqualTo("An unexpected error occurred.");
        assertThat(problem.getProperties()).containsEntry("code", "INTERNAL_ERROR");
        assertThat(problem.getDetail()).doesNotContain("sensitive internal detail");
    }
}
