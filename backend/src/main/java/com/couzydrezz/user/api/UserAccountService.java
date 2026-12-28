package com.couzydrezz.user.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Published account operations of the user module. Other modules reach the
 * {@code user} module only through this interface (ArchUnit rule, Section 3).
 */
public interface UserAccountService {

    /** Creates a customer account with the CUSTOMER role in one transaction. */
    UserCredentials registerCustomer(
            String normalizedEmail,
            String passwordHash,
            String firstName,
            String lastName,
            String phone);

    Optional<UserCredentials> findByEmail(String normalizedEmail);

    Optional<UserCredentials> findById(long userId);

    /** Safe summary (no credentials) used by order placement and admin order detail. */
    Optional<AccountSummary> findAccountSummary(long userId);

    /** Batch safe summaries for the admin order queue. */
    Map<Long, AccountSummary> findAccountSummaries(Collection<Long> userIds);

    /** User IDs whose e-mail contains the query, used to search admin orders by customer e-mail. */
    List<Long> findUserIdsByEmailContaining(String query);

    /**
     * Locks the user's row for the current transaction, serialising
     * transactional guards such as the open-COD-order limit. Returns false when
     * the user does not exist or is not active.
     */
    boolean lockActiveUser(long userId);

    /**
     * Applies a PATCH-style profile update; {@code null} leaves a field
     * unchanged, an empty {@code phone} clears it.
     */
    UserCredentials updateProfile(long userId, String firstName, String lastName, String phone);

    /** Replaces the password hash and increments the token version. */
    UserCredentials updatePasswordAndIncrementVersion(long userId, String newPasswordHash);

    /** Increments the token version without changing the password; returns the new version. */
    int incrementTokenVersion(long userId);

    /**
     * One-time idempotent admin bootstrap: creates an ADMIN account when the
     * email is new, grants ADMIN to an existing account, and does nothing when
     * the account already has ADMIN (password is never reset here).
     */
    AdminBootstrapOutcome bootstrapAdmin(String normalizedEmail, String passwordHash);
}
