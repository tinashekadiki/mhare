package zw.ac.uz.emhare.notifications;

import java.net.*;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.notifications.api.model.ChannelSettings.*;
import zw.ac.uz.emhare.notifications.domain.model.*;
import zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.*;
import zw.ac.uz.emhare.notifications.infrastructure.persistence.*;

/** Resolves each queued item against the current defaults, including retries. @author Tinashe K */
@Service
public class ChannelDeliveryService {
  private final NotificationChannelDefaultsRepository repository;
  private final NotificationCredentials credentials;
  private final NotificationDeliveryProvider deployment;
  private final NotificationRequestAttachmentRepository attachments;
  private final S3Client storage;
  private final ObjectMapper mapper;
  private final NotificationEmail emailTemplate;
  private final HttpClient client =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(6))
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  public ChannelDeliveryService(
      NotificationChannelDefaultsRepository repository,
      NotificationCredentials credentials,
      NotificationDeliveryProvider deployment,
      NotificationRequestAttachmentRepository attachments,
      S3Client storage,
      ObjectMapper mapper,
      NotificationEmail emailTemplate) {
    this.emailTemplate = emailTemplate;
    this.repository = repository;
    this.credentials = credentials;
    this.deployment = deployment;
    this.attachments = attachments;
    this.storage = storage;
    this.mapper = mapper;
  }

  private NotificationChannelDefaults find(Channel channel) {
    return repository
        .findByChannel(channel)
        .orElseGet(() -> new NotificationChannelDefaults(channel));
  }

  @Transactional(readOnly = true)
  public Summary read(Channel channel) {
    return summary(find(channel));
  }

  private Summary summary(NotificationChannelDefaults row) {
    String provider =
        row.mode() == Mode.CUSTOM
            ? (row.channel() == Channel.EMAIL ? "SMTP" : "SMS_HTTPS")
            : fallback(row).code();
    return new Summary(
        row.channel(),
        row.mode(),
        row.endpoint(),
        row.port(),
        row.security(),
        row.sender(),
        row.displayName(),
        row.username(),
        row.protectedCredential() != null,
        credentials.available(),
        provider,
        row.revision());
  }

  private NotificationDeliveryProvider fallback(NotificationChannelDefaults row) {
    if (row.mode() == Mode.DISABLED
        || row.channel() == Channel.SMS && !(deployment instanceof LogNotificationDeliveryProvider))
      return new DisabledNotificationDeliveryProvider();
    return deployment;
  }

  private static String context(
      Channel channel, String endpoint, Integer port, Security security, String username) {
    return String.join(
        "|", channel.name(), endpoint, String.valueOf(port), String.valueOf(security), username);
  }

  private static String binding(NotificationChannelDefaults row) {
    return context(row.channel(), row.endpoint(), row.port(), row.security(), row.username());
  }

  @Transactional
  public Summary save(Channel channel, Update update) {
    var row = find(channel);
    NotificationValues.version(row.revision(), update.expectedVersion(), "Channel defaults");
    if (update.mode() != Mode.CUSTOM) {
      row.configure(update.mode(), null, null, null, null, null, null, null);
    } else {
      boolean mail = channel == Channel.EMAIL;
      String endpoint = NotificationValues.required(update.endpoint(), "Server");
      String sender = NotificationValues.required(update.sender(), "Sender");
      String username =
          mail ? NotificationValues.required(update.username(), "SMTP username") : null;
      String name = mail ? NotificationValues.required(update.displayName(), "Sender name") : null;
      Integer port = mail ? update.port() : null;
      Security security = mail ? update.security() : null;
      validateEndpoint(channel, endpoint);
      if (mail) {
        if (!Set.of(465, 587, 2525).contains(Objects.requireNonNullElse(port, 0))
            || security == null)
          throw new IllegalArgumentException("Select a secure SMTP port and encryption.");
        validateEmail(sender);
        if (name.matches("(?s).*\\p{Cntrl}.*") || username.matches("(?s).*\\p{Cntrl}.*"))
          throw new IllegalArgumentException("Invalid sender name or username.");
      } else if (!sender.matches("[a-zA-Z0-9]{1,11}|\\+[1-9][0-9]{7,14}"))
        throw new IllegalArgumentException(
            "Use a sender ID of up to 11 letters or digits, or an international number.");
      String target = context(channel, endpoint, port, security, username);
      String secret = row.protectedCredential();
      if (update.credential() != null && !update.credential().isBlank()) {
        if (!mail && !update.credential().matches("[!-~]+"))
          throw new IllegalArgumentException("Invalid bearer token.");
        secret = credentials.protect(target, update.credential());
      } else if (secret == null || !target.equals(binding(row)))
        throw new IllegalArgumentException("Enter a credential for this server and account.");
      row.configure(Mode.CUSTOM, endpoint, port, security, sender, name, username, secret);
    }
    return summary(repository.saveAndFlush(row));
  }

  private static void validateEmail(String address) {
    if (!address.matches("[A-Za-z0-9_+.%'-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}"))
      throw new IllegalArgumentException("Use one valid email address.");
  }

  static String validateEndpoint(Channel channel, String endpoint) {
    if (channel == Channel.EMAIL) {
      if (!endpoint.matches("(?i)[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}"))
        throw new IllegalArgumentException("Use an SMTP hostname.");
      return endpoint;
    }
    URI uri;
    try {
      uri = URI.create(endpoint);
    } catch (IllegalArgumentException invalid) {
      throw new IllegalArgumentException("Invalid SMS URL.");
    }
    if (!"https".equals(uri.getScheme())
        || uri.getHost() == null
        || uri.getUserInfo() != null
        || uri.getQuery() != null
        || uri.getFragment() != null
        || uri.getPort() != -1 && uri.getPort() != 443)
      throw new IllegalArgumentException(
          "Use an HTTPS gateway URL without credentials, query or fragment.");
    return uri.getHost();
  }

  static void publicHost(String host) {
    try {
      for (InetAddress address : InetAddress.getAllByName(host)) {
        if (address.isAnyLocalAddress()
            || address.isSiteLocalAddress()
            || address.isLoopbackAddress()
            || address.isLinkLocalAddress()
            || address.isMulticastAddress()
            || (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc))
          throw new IllegalArgumentException("The gateway must use a public host.");
      }
    } catch (UnknownHostException e) {
      throw new IllegalStateException("The gateway hostname could not be resolved.");
    }
  }

  NotificationDeliveryProvider resolve(NotificationTemplate.Channel channel) {
    return resolve(find(Channel.valueOf(channel.name())));
  }

  private NotificationDeliveryProvider resolve(NotificationChannelDefaults row) {
    if (row.mode() != Mode.CUSTOM) return fallback(row);
    publicHost(validateEndpoint(row.channel(), row.endpoint()));
    String secret = credentials.reveal(binding(row), row.protectedCredential());
    if (row.channel() == Channel.SMS)
      return new SmsGateway(client, mapper, URI.create(row.endpoint()), row.sender(), secret);
    return new SmtpNotificationDeliveryProvider(
        mailSender(row, secret),
        attachments,
        storage,
        row.sender(),
        row.displayName(),
        emailTemplate);
  }

  static JavaMailSenderImpl mailSender(NotificationChannelDefaults row, String secret) {
    var mail = new JavaMailSenderImpl();
    mail.setHost(row.endpoint());
    mail.setPort(row.port());
    mail.setUsername(row.username());
    mail.setPassword(secret);
    var properties = mail.getJavaMailProperties();
    properties.setProperty("mail.smtp.auth", "true");
    properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
    properties.setProperty("mail.smtp.ssl.enable", String.valueOf(row.security() == Security.TLS));
    properties.setProperty(
        "mail.smtp.starttls.enable", String.valueOf(row.security() == Security.STARTTLS));
    properties.setProperty(
        "mail.smtp.starttls.required", String.valueOf(row.security() == Security.STARTTLS));
    for (String timeout : List.of("connectiontimeout", "timeout", "writetimeout"))
      properties.setProperty("mail.smtp." + timeout, "10000");
    return mail;
  }

  @Transactional(readOnly = true)
  public Result test(Channel channel, Probe probe) {
    var row = find(channel);
    NotificationValues.version(row.revision(), probe.expectedVersion(), "Channel defaults");
    String recipient = NotificationValues.optional(probe.recipient());
    if (channel == Channel.EMAIL && recipient != null) validateEmail(recipient);
    try {
      var provider = resolve(row);
      NotificationDeliveryProvider.DeliveryResult delivery;
      if (provider instanceof SmtpNotificationDeliveryProvider email) {
        if (recipient == null) {
          email.checkConnection();
          return new Result(true, "SMTP connection succeeded. No email was sent.");
        }
        delivery = email.sendTest(recipient);
      } else if (provider instanceof SmsGateway sms && recipient != null) {
        delivery =
            sms.send(
                recipient,
                "University of Zimbabwe | eMhare SMS test received. No action is required.",
                UUID.randomUUID());
      } else
        return new Result(
            false, "Configure an active delivery provider and supply a test recipient.");
      return new Result(
          delivery.sent(),
          delivery.sent()
              ? "Provider accepted the test message. Check the recipient inbox."
              : delivery.errorMessage());
    } catch (Exception e) {
      return new Result(false, "Connection failed. Check the server, encryption and credentials.");
    }
  }
}
