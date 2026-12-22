package com.couzydrezz.admin;

import com.couzydrezz.security.EmailNormalizer;
import com.couzydrezz.security.PasswordHasher;
import com.couzydrezz.security.PasswordPolicy;
import com.couzydrezz.user.api.AdminBootstrapOutcome;
import com.couzydrezz.user.api.UserAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * One-time idempotent admin bootstrap (Sections 10.6 and 11.3). Credentials
 * come from environment variables read by the CLI runner; nothing secret is
 * ever logged. There is no public admin registration endpoint.
 */
@Service
public class AdminBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);

    private final UserAccountService userAccountService;
    private final PasswordHasher passwordHasher;

    public AdminBootstrapService(UserAccountService userAccountService, PasswordHasher passwordHasher) {
        this.userAccountService = userAccountService;
        this.passwordHasher = passwordHasher;
    }

    public AdminBootstrapOutcome bootstrap(String rawEmail, String rawPassword) {
        String email = EmailNormalizer.normalize(rawEmail);
        if (!EmailNormalizer.isValid(email)) {
            throw new IllegalArgumentException("BOOTSTRAP_ADMIN_EMAIL must be a valid e-mail address.");
        }
        PasswordPolicy.validate(rawPassword, "BOOTSTRAP_ADMIN_PASSWORD");
        String passwordHash = passwordHasher.hash(rawPassword);
        AdminBootstrapOutcome outcome = userAccountService.bootstrapAdmin(email, passwordHash);
        log.info("Admin bootstrap finished with outcome={}", outcome);
        return outcome;
    }
}
