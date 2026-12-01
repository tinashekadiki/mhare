package zw.ac.uz.emhare.admissions.integration;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.application.DirectAdmissionOfferService;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;
import zw.ac.uz.emhare.common.messaging.OfferLetterGenerationFailedEvent;

/** Marks an offer document version failed once Documents and Reporting stops retrying. @author Tinashe K */
@Component
public class OfferLetterGenerationFailedEventListener {
    private final AdmissionsIntegrationInbox inbox;
    private final DirectAdmissionOfferService offerService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OfferLetterGenerationFailedEventListener(AdmissionsIntegrationInbox inbox,
            DirectAdmissionOfferService offerService, ObjectMapper objectMapper, Clock clock) {
        this.inbox = inbox;
        this.offerService = offerService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @RabbitListener(queues = EmhareMessagingTopology.OFFER_LETTER_GENERATION_FAILED_ADMISSIONS_QUEUE)
    @Transactional
    public void receive(Message message) {
        String payload = new String(message.getBody(), StandardCharsets.UTF_8);
        OfferLetterGenerationFailedEvent event;
        try {
            event = objectMapper.readValue(payload, OfferLetterGenerationFailedEvent.class);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Offer-letter generation failure event is invalid.", exception);
        }
        if (event.schemaVersion() != OfferLetterGenerationFailedEvent.CURRENT_SCHEMA_VERSION
                || event.eventId() == null || event.offerId() == null || event.documentVersion() < 1) {
            throw new IllegalArgumentException("Offer-letter generation failure event is invalid or unsupported.");
        }
        if (!inbox.claim(event.eventId(), EmhareMessagingTopology.OFFER_LETTER_GENERATION_FAILED_EVENT,
                "documents-reporting-service", payload, clock.instant())) return;
        offerService.markDocumentGenerationFailed(event.offerId(), event.documentVersion(),
                event.failureReason());
        inbox.markProcessed(event.eventId(), clock.instant());
    }
}
