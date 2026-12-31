package zw.ac.uz.emhare.notifications;

import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import zw.ac.uz.emhare.notifications.api.model.TemplatePreview;
import zw.ac.uz.emhare.notifications.domain.model.NotificationRequest;
import zw.ac.uz.emhare.notifications.domain.model.NotificationRequestAttachment;
import zw.ac.uz.emhare.notifications.infrastructure.persistence.NotificationRequestAttachmentRepository;

/** SMTP delivery with checksum-validated S3 attachments. @author Tinashe K */
@Component
@ConditionalOnProperty(name = "emhare.notifications.provider", havingValue = "smtp")
public class SmtpNotificationDeliveryProvider implements NotificationDeliveryProvider {
  private final JavaMailSender mailSender;
  private final NotificationRequestAttachmentRepository attachmentRepository;
  private final S3Client s3Client;
  private final String fromAddress;
  private final String fromName;
  private final NotificationEmail email;

  public SmtpNotificationDeliveryProvider(
      JavaMailSender mailSender,
      NotificationRequestAttachmentRepository attachmentRepository,
      S3Client s3Client,
      @Value("${emhare.notifications.smtp.from-address}") String fromAddress,
      @Value("${emhare.notifications.smtp.from-name}") String fromName,
      NotificationEmail email) {
    this.email = email;
    this.mailSender = mailSender;
    this.attachmentRepository = attachmentRepository;
    this.s3Client = s3Client;
    this.fromAddress = fromAddress;
    this.fromName = fromName;
  }

  @Override
  public String code() {
    return "SMTP";
  }

  @Override
  public DeliveryResult deliver(NotificationRequest request) {
    return send(
        request.getRecipientAddress(),
        request.getSubject(),
        request.getBody(),
        request.getTemplateCode(),
        request.getId(),
        !NotificationWording.isOffer(request.getEventType(), request.getTemplateCode()));
  }

  void checkConnection() throws jakarta.mail.MessagingException {
    ((org.springframework.mail.javamail.JavaMailSenderImpl) mailSender).testConnection();
  }

  DeliveryResult sendTest(String recipient) {
    return send(
        recipient,
        "eMhare email test",
        "Your eMhare email settings are working.\n\nThis was a delivery test. No reply is needed.",
        "TEST",
        null,
        false);
  }

  private DeliveryResult send(
      String recipient,
      String subject,
      String body,
      String code,
      UUID id,
      boolean includeAttachments) {
    String title = subject == null ? "eMhare notification" : subject;
    return sendContent(recipient, title, email.render(code, title, body), id, includeAttachments);
  }

  DeliveryResult sendExample(String recipient, TemplatePreview example) {
    return sendContent(
        recipient,
        "[TEST] " + example.subject(),
        new NotificationEmail.Message(example.body(), example.html()),
        null,
        false);
  }

  private DeliveryResult sendContent(
      String recipient,
      String title,
      NotificationEmail.Message content,
      UUID id,
      boolean includeAttachments) {
    try {
      MimeMessage message = mailSender.createMimeMessage();
      MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
      helper.setFrom(fromAddress, fromName);
      helper.setTo(recipient);
      helper.setSubject(title);
      helper.setText(content.text(), content.html());
      helper.addInline("uz-crest", new ClassPathResource("mail/uz-crest.png"), "image/png");
      helper.addInline(
          "emhare-wordmark", new ClassPathResource("mail/emhare-wordmark.png"), "image/png");
      var attachments =
          includeAttachments
              ? attachmentRepository.findAllByNotificationRequestIdOrderByAttachmentSequenceAsc(id)
              : List.<NotificationRequestAttachment>of();
      for (var attachment : attachments) {
        URI uri = URI.create(attachment.getStorageUri());
        String bucket = uri.getHost();
        String key = uri.getPath().substring(1);
        byte[] bytes =
            s3Client
                .getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build())
                .asByteArray();
        String actualChecksum =
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!actualChecksum.equalsIgnoreCase(attachment.getChecksumSha256())) {
          return DeliveryResult.failed(
              false,
              "ATTACHMENT_CHECKSUM_MISMATCH",
              "Stored attachment checksum does not match its immutable reference.",
              Map.of("documentId", attachment.getSourceDocumentId().toString()));
        }
        helper.addAttachment(
            attachment.getFileName(), new ByteArrayResource(bytes), attachment.getContentType());
      }
      mailSender.send(message);
      return DeliveryResult.sent(
          "smtp-" + UUID.randomUUID(), Map.of("attachmentCount", attachments.size()));
    } catch (Exception exception) {
      String detail = "Email delivery failed. Check SMTP credentials, TLS and attachment storage.";
      return DeliveryResult.failed(true, "SMTP_DELIVERY_FAILED", detail, Map.of());
    }
  }
}
