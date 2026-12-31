package zw.ac.uz.emhare.notifications;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * @author Tinashe K
 */
class NotificationEmailTest {
  private final NotificationEmail email =
      new NotificationEmail("https://portal.example.test/mhare/");

  @Test
  void legacyOfferMessagesNeverPromiseAPdfOnRetry() {
    var message =
        email.render(
            "ADMISSION_OFFER_PUBLISHED_EMAIL",
            "Admission",
            "Your official offer letter is attached. Read the conditions in the letter, then open Admission offers in the applicant portal and select OF-1.");
    assertFalse(message.text().contains("letter"));
    assertFalse(message.html().contains("attached"));
    assertTrue(message.text().contains("OF-1"));
    assertTrue(NotificationWording.isOffer("ADMISSION_OFFER_PUBLISHED", "CUSTOM"));
    assertTrue(NotificationWording.isOffer("OFFER_DISPATCHED", "CUSTOM"));
    assertTrue(NotificationWording.isOffer(null, "OFFER_DISPATCHED_EMAIL"));
    assertFalse(NotificationWording.isOffer("OTHER", "OTHER_EMAIL"));
  }

  @Test
  void usesSpecificActionsAndOmitsUnnecessaryButtons() {
    String offer =
        email
            .render(
                "ADMISSION_OFFER_PUBLISHED_EMAIL",
                "Offer of admission",
                "Dear Tariro,\n\nYour letter is attached.")
            .html();
    assertTrue(offer.contains("Review your offer"));
    assertTrue(offer.contains("</p>"));
    assertFalse(offer.contains("border-left"));
    assertFalse(
        email
            .render("APPLICATION_WITHDRAWN_EMAIL", "Withdrawn", "Contact Admissions")
            .html()
            .contains("href="));
    assertFalse(
        email
            .render("ADMISSION_CORRECTION_RECONCILED_EMAIL", "Review", "Contact Admissions")
            .html()
            .contains("href="));
  }

  @ParameterizedTest
  @CsvSource({
    "WORKFLOW_TASK_EMAIL,staff",
    "STUDENT_CONVERSION_EMAIL,student",
    "REGISTRATION_ACTION_EMAIL,student",
    "OFFER_DISPATCHED_EMAIL,applicant",
    "APPLICATION_SUBMITTED_EMAIL,applicant",
    "ADMISSION_OFFER_PUBLISHED_EMAIL,applicant",
    "PAYMENT_CONFIRMED_EMAIL,applicant",
    "MISSING_DOCUMENTS_EMAIL,applicant",
    "VERIFICATION_DECISION_EMAIL,applicant",
    "OFFER_RESPONSE_EMAIL,applicant",
    "ADMISSION_DECISION_CORRECTED_EMAIL,applicant",
    "APPLICATION_INTAKE_MOVED_EMAIL,applicant"
  })
  void directsRecipientsToTheirOwnPortal(String code, String portal) {
    var message =
        email.render(
            code,
            "Example <update>",
            "Hello <img src=x> & friends\n\nWhat to do next\nCheck your status.");
    assertTrue(
        message.html().contains("href=\"https://portal.example.test/mhare/" + portal + "/\""));
    assertTrue(message.text().contains("https://portal.example.test/mhare/" + portal + "/"));
    assertTrue(message.html().contains("Example &lt;update&gt;"));
    assertTrue(message.html().contains("&lt;img src=x&gt; &amp; friends"));
    assertFalse(message.html().contains("<img src=x>"));
    assertTrue(message.html().contains("cid:uz-crest"));
    assertTrue(message.html().contains("Powered by"));
    assertTrue(message.html().contains("cid:emhare-wordmark"));
  }

  @Test
  void keepsThePrivateLinkInPlainTextAndUsesOnlyARealInvitationAsAButton() {
    String url = "https://portal.example.test/mhare/applicant/references/" + "a".repeat(43);
    String code = "REFEREE_REFERENCE_REQUEST_EMAIL";
    String body = "Hello\n\nWhat to do next\nUse your private link.\n\n";
    var rendered = email.render(code, "Request", body + url);
    assertTrue(rendered.text().endsWith(url));
    assertTrue(rendered.html().contains("href=\"" + url + "\""));
    assertTrue(rendered.html().contains("Submit your reference"));
    assertFalse(email.render(code, "Request", body + url + "?next=bad").html().contains("href="));
    assertFalse(
        email.render(code, "Request", body + "https://unknown.test").html().contains("href="));
    assertFalse(email.render(code, "Request", "No link").html().contains("href="));
  }

  @Test
  void retainsCustomTextWithoutInventingAPortalOrInterpretingMarkup() {
    String body = "First\nSecond\n\n<script>bad()</script> $5";
    var custom = email.render("OTHER", "Title", body);
    assertTrue(custom.html().contains("First<br>Second"));
    assertTrue(custom.html().contains("&lt;script&gt;bad()&lt;/script&gt; $5"));
    assertFalse(custom.html().contains("href="));
    assertEquals(body, custom.text());
    var unconfigured =
        new NotificationEmail("")
            .render("APPLICATION_SUBMITTED_EMAIL", "Received", "Hello\n\nWhat to expect\nWait.");
    assertFalse(unconfigured.html().contains("href="));
    assertTrue(unconfigured.html().contains("What to expect"));
  }

  @Test
  void normalisesWorkflowLabelsAndTimesOnlyWhenRecognisable() {
    var timed =
        email.render(
            "OFFER_DISPATCHED_EMAIL",
            "Offer",
            "What to do\n\nWhat to do next\nRespond by 4 March 2027 at 10:15 CAT.");
    assertTrue(timed.html().contains("<strong>4 March 2027 at 10:15 CAT</strong>"));
    assertEquals("payment pending", NotificationWording.display("decision", "PAYMENT_PENDING"));
    assertEquals("accepted", NotificationWording.display("response", "ACCEPTED"));
    assertEquals("As supplied", NotificationWording.display("decision", "As supplied"));
    assertEquals("before noon", NotificationWording.display("dueAt", "before noon"));
    assertEquals(
        "4 March 2027 at 10:15 CAT",
        NotificationWording.display("expiresAt", "2027-03-04T08:15:00Z"));
    assertEquals("ABC", NotificationWording.display("firstName", "ABC"));
  }
}
