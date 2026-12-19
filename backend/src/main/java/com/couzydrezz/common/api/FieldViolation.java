package com.couzydrezz.common.api;

/** A single field-level validation failure carried in a problem response. */
public record FieldViolation(String field, String message) {
}
