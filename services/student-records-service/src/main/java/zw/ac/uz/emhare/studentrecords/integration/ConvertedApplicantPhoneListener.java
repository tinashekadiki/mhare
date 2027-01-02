package zw.ac.uz.emhare.studentrecords.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.contact.PhoneNumbers;
import zw.ac.uz.emhare.common.messaging.ConvertedApplicantPhoneEvent;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;

/**
 * @author Tinashe K
 */
@Component
public class ConvertedApplicantPhoneListener {
  private final StudentRecordsIntegrationInbox inbox;
  private final StudentProfileRepository profiles;
  private final ObjectMapper mapper;
  private final Clock clock;

  public ConvertedApplicantPhoneListener(
      StudentRecordsIntegrationInbox inbox,
      StudentProfileRepository profiles,
      ObjectMapper mapper,
      Clock clock) {
    this.inbox = inbox;
    this.profiles = profiles;
    this.mapper = mapper;
    this.clock = clock;
  }

  @RabbitListener(queues = ConvertedApplicantPhoneEvent.QUEUE)
  @Transactional
  public void receive(Message message) {
    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
    var event = mapper.readValue(payload, ConvertedApplicantPhoneEvent.class);
    if (event.schemaVersion() != 1)
      throw new IllegalArgumentException("Unsupported applicant phone event.");
    if (!inbox.claim(
        event.eventId(),
        ConvertedApplicantPhoneEvent.EVENT,
        "admissions-service",
        payload,
        clock.instant())) return;
    profiles
        .lockByUserId(event.userId())
        .filter(student -> student.getId().equals(event.studentId()))
        .filter(student -> student.getSourceOfferId().equals(event.offerId()))
        .filter(student -> student.getPrimaryPhone() == null)
        .ifPresent(
            student -> {
              try {
                student.inheritApplicantPhone(PhoneNumbers.required(event.primaryPhone()));
              } catch (IllegalArgumentException invalidLegacyPhone) {
                // Retain unparseable historical contacts in Admissions only.
              }
            });
    inbox.markProcessed(event.eventId(), clock.instant());
  }
}
