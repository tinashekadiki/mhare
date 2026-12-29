package zw.ac.uz.emhare.finance.payment.provider;

/**
 * Sanitised result of a status enquiry. Never include raw replies or request parameters.
 *
 * @author Tinashe K
 */
public record PaymentConnectionResult(
    String operation, boolean passed, Integer httpStatus, String response) {}
