package zw.ac.uz.emhare.finance.payment.application.command;

import java.math.BigDecimal;
import java.util.UUID;
import zw.ac.uz.emhare.finance.payment.*;

public record CreateApplicationPaymentReferenceCommand(
    UUID sourceApplicationId,
    UUID applicantUserId,
    UUID applicantKeycloakUserId,
    BigDecimal amountDue,
    String currencyCode,
    boolean requiredForSubmission,
    String applicationNumber) {}
