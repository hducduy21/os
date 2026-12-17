package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests of {@link MailConfig}, {@link MailDeliveryGate} and {@link MailEnabledCondition} (no database).
 *
 * @author Claude Code
 */
class MailConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MailConfig.class);

    @ParameterizedTest
    @CsvSource({"false,smtp.example.com", "true,''", "true,'   '", "false,''"})
    void disabledOrBlankHost_startsWithoutSenderEvenWithoutFrom(boolean enabled, String host) {
        runner.withPropertyValues("app.mail.enabled=" + enabled, "app.mail.host=" + host).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(JavaMailSender.class);
            assertThat(context.getBean(MailDeliveryGate.class).isEnabled()).isFalse();
        });
    }

    @Test
    void enabled_configuresSenderWithTimeoutsAndLiteralPassword() {
        runner.withPropertyValues("app.mail.enabled=true", "app.mail.host= smtp.example.com ", "app.mail.port=2525",
                "app.mail.username=user", "app.mail.password=${SMTP_PASSWORD}", "SMTP_PASSWORD=pa${ss}word",
                "app.mail.from=noreply@example.com")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(MailDeliveryGate.class).isEnabled()).isTrue();
                    JavaMailSenderImpl sender = (JavaMailSenderImpl) context.getBean(JavaMailSender.class);
                    assertThat(sender.getHost()).isEqualTo("smtp.example.com");
                    assertThat(sender.getPort()).isEqualTo(2525);
                    assertThat(sender.getPassword()).isEqualTo("pa${ss}word");
                    assertThat(sender.getJavaMailProperties())
                            .containsEntry("mail.smtp.connectiontimeout", "10000")
                            .containsEntry("mail.smtp.timeout", "10000")
                            .containsEntry("mail.smtp.writetimeout", "10000")
                            .containsEntry("mail.smtp.auth", "true")
                            .containsEntry("mail.smtp.starttls.enable", "true")
                            .containsEntry("mail.smtp.ssl.enable", "false");
                });
    }

    @Test
    void enabled_passwordVariableUnset_startsWithoutPassword() {
        runner.withPropertyValues("app.mail.enabled=true", "app.mail.host=mailpit", "app.mail.username=user",
                "app.mail.password=${SMTP_PASSWORD}", "app.mail.from=noreply@example.com").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(((JavaMailSenderImpl) context.getBean(JavaMailSender.class)).getPassword()).isNull();
        });
    }

    @Test
    void enabled_withoutUsername_setsNoCredentials() {
        runner.withPropertyValues("app.mail.enabled=true", "app.mail.host=mailpit", "app.mail.password=x",
                "app.mail.from=noreply@example.com").run(context -> {
            JavaMailSenderImpl sender = (JavaMailSenderImpl) context.getBean(JavaMailSender.class);
            assertThat(sender.getUsername()).isNull();
            assertThat(sender.getPassword()).isNull();
        });
    }

    @ParameterizedTest
    @CsvSource({"app.mail.from=,app.mail.from (MAIL_FROM)", "app.mail.from=not-an-address,app.mail.from (MAIL_FROM)",
            "app.mail.reply-to=bad,app.mail.reply-to (MAIL_REPLY_TO)"})
    void enabled_invalidSender_failsStartupNamingThePropertyOnly(String property, String named) {
        runner.withPropertyValues("app.mail.enabled=true", "app.mail.host=mailpit",
                "app.mail.from=noreply@example.com", property).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(named)
                    .hasMessageNotContaining("not-an-address");
        });
    }
}
