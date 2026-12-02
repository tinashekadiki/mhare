package zw.ac.uz.emhare.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.mail.autoconfigure.MailHealthContributorAutoConfiguration;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * @author Tinashe K
 */
class NotificationMailConfigurationTest {
  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withConfiguration(
              AutoConfigurations.of(
                  MailSenderAutoConfiguration.class, MailHealthContributorAutoConfiguration.class))
          .withPropertyValues("SMTP_HOST=mail.example.test", "SMTP_PORT=2525");

  @ParameterizedTest
  @ValueSource(strings = {"disabled", "local-log"})
  void nonSmtpDeliveryDoesNotProbeAMailServer(String provider) {
    context
        .withPropertyValues("NOTIFICATIONS_DELIVERY_PROVIDER=" + provider)
        .run(
            application -> {
              assertThat(application).doesNotHaveBean(JavaMailSenderImpl.class);
              assertThat(application).doesNotHaveBean("mailHealthContributor");
            });
  }

  @Test
  void smtpDeliveryUsesConfiguredServerAndChecksItsHealth() {
    context
        .withPropertyValues("NOTIFICATIONS_DELIVERY_PROVIDER=smtp")
        .run(
            application -> {
              assertThat(application)
                  .hasSingleBean(JavaMailSenderImpl.class)
                  .hasBean("mailHealthContributor");
              JavaMailSenderImpl sender = application.getBean(JavaMailSenderImpl.class);
              assertThat(sender.getHost()).isEqualTo("mail.example.test");
              assertThat(sender.getPort()).isEqualTo(2525);
            });
  }
}
