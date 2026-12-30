package zw.ac.uz.emhare.notifications;

import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Email-safe HTML is generated only at delivery. Stored text stays readable in registers and
 * audits.
 *
 * @author Tinashe K
 */
@Component
final class NotificationEmail {
  private static final Pattern GUIDANCE =
      Pattern.compile("\\n\\n(What to do next|What to expect)\\n");
  private static final Pattern LOCAL_DEADLINE =
      Pattern.compile("\\b[0-9]{1,2} [A-Za-z]+ [0-9]{4} at [0-9]{2}:[0-9]{2} CAT\\b");
  private final String base;

  NotificationEmail(@Value("${emhare.notifications.portal-base:}") String portalBase) {
    this.base = portalBase.replaceFirst("/+$", "");
  }

  record Message(String text, String html) {}

  private record Destination(String label, String url) {}

  private Destination destination(String code, String body) {
    if (base.isBlank()) return null;
    return switch (code) {
      case "REFEREE_REFERENCE_REQUEST_EMAIL" -> {
        String url = body.substring(body.lastIndexOf('\n') + 1);
        String prefix = base + "/applicant/references/";
        yield url.startsWith(prefix) && url.substring(prefix.length()).matches("[A-Za-z0-9_-]{43}")
            ? new Destination("Submit your reference", url)
            : null;
      }
      case "REGISTRATION_ACTION_EMAIL", "STUDENT_CONVERSION_EMAIL" ->
          new Destination("Open student portal", base + "/student/");
      case "WORKFLOW_TASK_EMAIL" -> new Destination("Open staff portal", base + "/staff/");
      case "ADMISSION_OFFER_PUBLISHED_EMAIL",
              "OFFER_DISPATCHED_EMAIL",
              "APPLICATION_SUBMITTED_EMAIL",
              "PAYMENT_CONFIRMED_EMAIL",
              "MISSING_DOCUMENTS_EMAIL",
              "VERIFICATION_DECISION_EMAIL",
              "OFFER_RESPONSE_EMAIL",
              "APPLICATION_WITHDRAWN_EMAIL",
              "ADMISSION_DECISION_CORRECTED_EMAIL",
              "APPLICATION_INTAKE_MOVED_EMAIL",
              "ADMISSION_CORRECTION_RECONCILED_EMAIL" ->
          new Destination("Open applicant portal", base + "/applicant/");
      default -> null;
    };
  }

  Message render(String code, String subject, String body) {
    var target = destination(code, body);
    String plain = body;
    String button = "";
    if (target != null) {
      if (body.endsWith(target.url()))
        body = body.substring(0, body.length() - target.url().length()).stripTrailing();
      else plain += "\n\n" + target.label() + "\n" + target.url();
      button =
          """
<table role="presentation" cellspacing="0" cellpadding="0" style="margin-top:22px">
  <tr><td bgcolor="#123985" style="border-radius:6px;mso-padding-alt:14px 23px">
  <a href="%s" style="display:inline-block;padding:14px 23px;color:#ffffff;text-decoration:none;font:bold 16px Arial,sans-serif">%s</a>
  </td></tr>
</table>
"""
              .formatted(HtmlUtils.htmlEscape(target.url()), target.label());
    }
    String guidance = "";
    var split = GUIDANCE.matcher(body);
    if (split.find()) {
      guidance =
          """
<table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin-top:24px">
  <tr><td bgcolor="#f1f5fc" style="padding:18px 20px;border-left:4px solid #e4b63e;color:#253858;font:16px/25px Arial,sans-serif">
    <strong style="display:block;color:#102d67;margin-bottom:6px">%s</strong>
    %s
  </td></tr>
</table>
"""
              .formatted(split.group(1), lines(body.substring(split.end())));
      body = body.substring(0, split.start());
    }
    String title = HtmlUtils.htmlEscape(subject);
    return new Message(
        plain,
        """
<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>%s</title>
<style>@media only screen and (max-width:520px){.pad{padding:22px 18px!important}.frame{padding:12px 6px!important}.headline{font-size:26px!important;line-height:32px!important}.name{font-size:19px!important}}</style>
</head>
<body style="background:#edf1f7;margin:0;padding:0">
<table role="presentation" width="100%%" cellspacing="0" cellpadding="0" bgcolor="#edf1f7">
<tr><td class="frame" align="center" style="padding:32px 12px">
<!--[if mso]><table role="presentation" width="620" align="center"><tr><td><![endif]-->
<table role="presentation" width="100%%" cellpadding="0" cellspacing="0" bgcolor="#ffffff" style="max-width:620px;table-layout:fixed;border-top:6px solid #102d67;border-radius:10px;overflow:hidden">
  <tr><td class="pad" style="padding:23px 36px;border-bottom:1px solid #dce3ef">
    <table role="presentation" cellspacing="0" cellpadding="0"><tr>
      <td width="80"><img src="cid:uz-crest" alt="UZ" width="66" height="59" style="display:block;border:0"></td>
      <td class="name" style="color:#102d67;font:bold 23px/27px Georgia,serif">University of Zimbabwe</td>
    </tr></table>
  </td></tr>
  <tr><td class="pad" style="padding:32px 36px 36px;color:#263754;font:16px/25px Arial,sans-serif;overflow-wrap:anywhere;word-break:break-word">
    <h1 class="headline" style="font:bold 32px/39px Georgia,serif;text-wrap:balance;margin:0 0 21px;color:#102d67">%s</h1>
    %s
    %s
    %s
  </td></tr>
  <tr><td align="center" bgcolor="#f9fbfe" style="padding:18px;border-top:1px solid #dce3ef">
    <table role="presentation" cellpadding="0" cellspacing="0"><tr>
    <td style="font:13px Arial,sans-serif;color:#50617a;padding-right:8px">Powered by</td>
    <td><img src="cid:emhare-wordmark" width="94" height="34" alt="eMhare" style="display:block;border:0"></td>
    </tr></table>
  </td></tr>
</table>
<!--[if mso]></td></tr></table></body></html>
"""
            .formatted(title, title, lines(body), guidance, button));
  }

  private static String lines(String text) {
    return LOCAL_DEADLINE
        .matcher(HtmlUtils.htmlEscape(text).replace("\n", "<br>"))
        .replaceAll("<strong>$0</strong>");
  }
}
