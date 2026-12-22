package com.couzydrezz.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.env.MockEnvironment;

class AdminBootstrapRunnerTest {

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void runner_only_runs_with_the_bootstrap_flag_and_never_logs_credentials(CapturedOutput output) {
        AdminBootstrapService service = mock(AdminBootstrapService.class);
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        MockEnvironment environment = new MockEnvironment()
                .withProperty("BOOTSTRAP_ADMIN_EMAIL", "admin@example.com")
                .withProperty("BOOTSTRAP_ADMIN_PASSWORD", "SecretAdminPass123");
        AdminBootstrapRunner runner = new AdminBootstrapRunner(environment, service, context);
        ApplicationArguments args = new DefaultApplicationArguments("--bootstrap-admin");

        runner.run(args);

        verify(service).bootstrap("admin@example.com", "SecretAdminPass123");
        verify(context).close();
        assertThat(output.getOut()).doesNotContain("SecretAdminPass123");
        assertThat(output.getErr()).doesNotContain("SecretAdminPass123");
    }

    @Test
    void runner_is_a_no_op_without_the_bootstrap_flag() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);
        ApplicationContext context = mock(ApplicationContext.class);
        MockEnvironment environment = new MockEnvironment()
                .withProperty("BOOTSTRAP_ADMIN_EMAIL", "admin@example.com")
                .withProperty("BOOTSTRAP_ADMIN_PASSWORD", "SecretAdminPass123");
        AdminBootstrapRunner runner = new AdminBootstrapRunner(environment, service, context);

        runner.run(new DefaultApplicationArguments());

        verifyNoInteractions(service);
        verifyNoInteractions(context);
    }

    @Test
    void runner_requires_email_password_and_a_policy_compliant_password() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);
        ApplicationContext context = mock(ApplicationContext.class);
        ApplicationArguments args = new DefaultApplicationArguments("--bootstrap-admin");

        AdminBootstrapRunner missingEmail =
                new AdminBootstrapRunner(new MockEnvironment(), service, context);
        assertThatThrownBy(() -> missingEmail.run(args))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BOOTSTRAP_ADMIN_EMAIL");

        AdminBootstrapRunner missingPassword = new AdminBootstrapRunner(
                new MockEnvironment().withProperty("BOOTSTRAP_ADMIN_EMAIL", "admin@example.com"),
                service,
                context);
        assertThatThrownBy(() -> missingPassword.run(args))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BOOTSTRAP_ADMIN_PASSWORD");

        AdminBootstrapRunner weakPassword = new AdminBootstrapRunner(
                new MockEnvironment()
                        .withProperty("BOOTSTRAP_ADMIN_EMAIL", "admin@example.com")
                        .withProperty("BOOTSTRAP_ADMIN_PASSWORD", "short1"),
                service,
                context);
        assertThatThrownBy(() -> weakPassword.run(args))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("password policy");

        verifyNoInteractions(service);
        verifyNoInteractions(context);
    }

    @Test
    void bootstrap_service_rejects_a_malformed_email_before_hashing() {
        AdminBootstrapService service = new AdminBootstrapService(null, null);
        assertThatThrownBy(() -> service.bootstrap("not-an-email", "SecretAdminPass123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("BOOTSTRAP_ADMIN_EMAIL");
    }
}
