package com.couzydrezz.user.api;

/** Result of the one-time idempotent admin bootstrap. */
public enum AdminBootstrapOutcome {
    CREATED,
    ALREADY_ADMIN,
    PROMOTED_EXISTING
}
