package zw.ac.uz.emhare.finance.integration;

import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.messaging.*;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.FinanceReceiptRepository;

/**
 * @author Tinashe K
 */
@Component
public class ApplicationFeeReceiptStoredListener {
  private final FinanceIntegrationInbox inbox;
  private final FinanceReceiptRepository receipts;
  private final ObjectMapper mapper;

  public ApplicationFeeReceiptStoredListener(
      FinanceIntegrationInbox inbox, FinanceReceiptRepository receipts, ObjectMapper mapper) {
    this.inbox = inbox;
    this.receipts = receipts;
    this.mapper = mapper;
  }

  @RabbitListener(queues = EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_FINANCE_QUEUE)
  @Transactional
  public void receive(Message message) {
    var payload = new String(message.getBody(), StandardCharsets.UTF_8);
    var event = mapper.readValue(payload, ApplicationFeeReceiptStored.class);
    if (!inbox.claim(
        event.eventId(),
        EmhareMessagingTopology.APPLICATION_FEE_RECEIPT_STORED_EVENT,
        "documents-reporting-service",
        payload,
        event.storedAt())) return;
    receipts
        .findById(event.receiptId())
        .orElseThrow()
        .issue(event.receiptNumber(), event.documentId(), event.storedAt());
    inbox.markProcessed(event.eventId(), event.storedAt());
  }
}
