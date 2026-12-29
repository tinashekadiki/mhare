package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.*;
import java.util.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;

public interface ApplicantRepository
    extends JpaRepository<Applicant, UUID>, JpaSpecificationExecutor<Applicant> {
  Optional<Applicant> findByUserId(UUID userId);

  @Query(
      value =
          "select exists(select 1 from applicants where id <> :applicantId and"
              + " identification_number = upper(regexp_replace(:number, '[-[:space:]]', '', 'g')))",
      nativeQuery = true)
  boolean identityInUse(@Param("applicantId") UUID applicantId, @Param("number") String number);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select applicant from Applicant applicant where applicant.userId = :userId")
  Optional<Applicant> findByUserIdForApplicationCreation(@Param("userId") UUID userId);

  Optional<Applicant> findByNationalIdNumberIgnoreCaseAndDeletedAtIsNull(String nationalIdNumber);

  Optional<Applicant> findByPassportNumberIgnoreCaseAndDeletedAtIsNull(String passportNumber);

  Optional<Applicant> findByIdAndDeletedAtIsNull(UUID applicantId);

  static Specification<Applicant> registerScope(
      String searchText, String category, ApplicationStatus status) {
    return (root, query, builder) -> {
      var restrictions = new ArrayList<Predicate>();
      restrictions.add(builder.isNull(root.get("deletedAt")));
      if (category != null)
        restrictions.add(builder.equal(root.get("applicantCategoryCode"), category));
      if (status != null) restrictions.add(hasApplication(root, query, builder, status, null));
      if (!searchText.isEmpty()) {
        String term = searchText.toLowerCase(Locale.ROOT);
        var matches = new ArrayList<Predicate>();
        for (String field :
            List.of(
                "applicantNumber",
                "firstName",
                "middleNames",
                "lastName",
                "primaryEmail",
                "nationalIdNumber",
                "passportNumber")) {
          matches.add(builder.gt(builder.locate(builder.lower(root.get(field)), term), 0));
        }
        matches.add(hasApplication(root, query, builder, status, term));
        restrictions.add(builder.or(matches));
      }
      return builder.and(restrictions);
    };
  }

  private static Predicate hasApplication(
      Root<Applicant> applicant,
      CriteriaQuery<?> query,
      CriteriaBuilder builder,
      ApplicationStatus status,
      String number) {
    var subquery = query.subquery(UUID.class);
    var application = subquery.from(Application.class);
    var conditions = new ArrayList<Predicate>();
    conditions.add(builder.equal(application.get("applicant"), applicant));
    conditions.add(builder.isNull(application.get("deletedAt")));
    if (status != null) conditions.add(builder.equal(application.get("status"), status));
    if (number != null)
      conditions.add(
          builder.gt(
              builder.locate(builder.lower(application.get("applicationNumber")), number), 0));
    return builder.exists(subquery.select(application.get("id")).where(builder.and(conditions)));
  }
}
