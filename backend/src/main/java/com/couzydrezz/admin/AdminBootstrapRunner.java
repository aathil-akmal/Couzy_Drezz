package com.couzydrezz.admin;

import com.couzydrezz.security.PasswordPolicy;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * CLI entry point:
 *
 * <pre>
 * BOOTSTRAP_ADMIN_EMAIL=... BOOTSTRAP_ADMIN_PASSWORD=... java -jar app.jar \
 *   --spring.main.web-application-type=none --bootstrap-admin
 * </pre>
 *
 * Only runs when {@code --bootstrap-admin} is supplied, so normal application
 * startup never requires bootstrap variables. Credentials are read from the
 * environment and never printed or written to logs.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private final Environment environment;
    private final AdminBootstrapService adminBootstrapService;
    private final ApplicationContext applicationContext;

    public AdminBootstrapRunner(
            Environment environment,
            AdminBootstrapService adminBootstrapService,
            ApplicationContext applicationContext) {
        this.environment = environment;
        this.adminBootstrapService = adminBootstrapService;
        this.applicationContext = applicationContext;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption("bootstrap-admin")) {
            return;
        }
        String email = environment.getProperty("BOOTSTRAP_ADMIN_EMAIL");
        String password = environment.getProperty("BOOTSTRAP_ADMIN_PASSWORD");
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_EMAIL is required with --bootstrap-admin.");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD is required with --bootstrap-admin.");
        }
        String violation = PasswordPolicy.violationMessage(password);
        if (violation != null) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD does not meet the password policy.");
        }
        adminBootstrapService.bootstrap(email, password);
        // Close the context so a CLI invocation (--spring.main.web-application-type=none)
        // returns and the JVM exits without calling System.exit, which keeps the runner testable.
        SpringApplication.exit(applicationContext, () -> 0);
    }
}
