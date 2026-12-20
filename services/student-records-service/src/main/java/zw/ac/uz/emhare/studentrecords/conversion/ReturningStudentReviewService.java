package zw.ac.uz.emhare.studentrecords.conversion;

import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.*;

/**
 * @author Tinashe K
 */
@Service
public class ReturningStudentReviewService {
  public record View(
      UUID id,
      String applicationNumber,
      String applicantName,
      String programmeName,
      String declaredStudentNumber,
      boolean resolved) {}

  private final ReturningStudentReviewRepository reviews;
  private final StudentProfileRepository students;
  private final StudentConversionService conversions;
  private final Clock clock;
  private final RegisterReader reader;

  public ReturningStudentReviewService(
      ReturningStudentReviewRepository reviews,
      StudentProfileRepository students,
      StudentConversionService conversions,
      Clock clock,
      RegisterReader reader) {
    this.reader = reader;
    this.reviews = reviews;
    this.students = students;
    this.conversions = conversions;
    this.clock = clock;
  }

  @Transactional
  public void receive(AcceptedOfferReadyForConversionEvent event) {
    StudentConversionService.validate(event);
    if (reviews.existsByOfferId(event.offerId()) || conversions.converted(event.offerId())) return;
    if (event.previousStudyDeclared()
        || students.findByUserIdAndDeletedAtIsNull(event.applicantUserId()).isPresent())
      reviews.save(new ReturningStudentReview(event));
    else conversions.startConversion(event);
  }

  @Transactional(readOnly = true)
  public record ReviewPage(List<View> items, long totalElements) {}

  public ReviewPage pending(int page, int size, Map<String, String> params) {
    var rows =
        reader.read(
            ReturningStudentReview.class,
            "from ReturningStudentReview r where r.verifiedAt is null and r.deletedAt is null",
            Map.of(),
            Map.of(
                "applicationNumber", List.of(field("applicationNumber")),
                "applicantName",
                    List.of("concat(" + field("firstName") + ",' '," + field("lastName") + ")"),
                "programmeName", List.of(field("programmeName")),
                "declaredStudentNumber", List.of(field("previousRegistrationNumber"))),
            "r.createdAt",
            params,
            RegisterQuery.page(page, size));
    return new ReviewPage(rows.map(this::view).getContent(), rows.getTotalElements());
  }

  private static String field(String key) {
    return "function(jsonb_extract_path_text as String,r.acceptedOffer,'" + key + "')";
  }

  @Transactional
  public View verify(UUID id, String permanentNumber, String evidence, UUID actor) {
    if (permanentNumber == null
        || permanentNumber.isBlank()
        || evidence == null
        || evidence.strip().length() < 10
        || evidence.length() > 1000
        || actor == null)
      throw new IllegalArgumentException(
          "Enter the verified permanent number and the Registry evidence checked.");
    String number = permanentNumber.strip().toUpperCase(Locale.ROOT);
    var row =
        reviews
            .lockById(id)
            .orElseThrow(() -> new IllegalArgumentException("Registry review not found."));
    if (row.resolved()) {
      if (!number.equals(row.verifiedNumber()))
        throw new IllegalStateException(
            "This offer is already linked to a different permanent number.");
      return view(row);
    }
    var profile =
        students
            .lockByStudentNumber(number)
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "Historical student number not found. The offer remains pending."));
    if (!profile.getUserId().equals(row.event().applicantUserId()))
      throw new IllegalStateException(
          "The historical identity and the applicant account differ. Resolve the identity before"
              + " linking.");
    row.resolve(number, evidence.strip(), actor, clock.instant());
    reviews.saveAndFlush(row);
    conversions.startForVerifiedStudent(row.event(), profile);
    return view(row);
  }

  private View view(ReturningStudentReview review) {
    var event = review.event();
    return new View(
        review.getId(),
        event.applicationNumber(),
        event.firstName() + " " + event.lastName(),
        event.programmeName(),
        event.previousRegistrationNumber(),
        review.resolved());
  }
}
