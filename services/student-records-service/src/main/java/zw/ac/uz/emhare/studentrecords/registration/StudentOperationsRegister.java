package zw.ac.uz.emhare.studentrecords.registration;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionSummary;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionStatus;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;

/** Bounded queues and scope-wide status totals. @author Tinashe K */
@Service
@Transactional(readOnly = true)
public class StudentOperationsRegister {
  private final EntityManager manager;
  private final RegisterReader reader;

  public StudentOperationsRegister(EntityManager manager, RegisterReader reader) {
    this.manager = manager;
    this.reader = reader;
  }

  public record QueuePage<T>(List<T> items, long totalElements, Map<String, Long> counts) {}

  public QueuePage<RegistrationSummary> registrations(
      UUID periodId, String status, int page, int size, Map<String, String> params) {
    return scopedRegistrations(null, periodId, status, page, size, params);
  }

  public record Period(
      UUID programmeEnrolmentId,
      UUID academicPeriodId,
      int programmePeriodNumber,
      RegistrationStatus status) {}

  public record RegistrationContext(
      BigDecimal confirmedCredits, RegistrationSummary latestConfirmed, List<Period> periods) {}

  public record OwnPage(
      List<RegistrationSummary> items,
      long totalElements,
      Map<String, Long> counts,
      RegistrationContext context) {}

  public OwnPage myRegistrations(UUID studentId, int page, int size, Map<String, String> params) {
    if (studentId == null)
      throw new IllegalArgumentException("Linked student identity is required.");
    var result = scopedRegistrations(studentId, null, "ALL", page, size, params);
    var context =
        Boolean.parseBoolean(params.get("includeContext")) ? registrationContext(studentId) : null;
    return new OwnPage(result.items(), result.totalElements(), result.counts(), context);
  }

  private RegistrationContext registrationContext(UUID studentId) {
    BigDecimal credits =
        manager
            .createQuery(
                """
                select sum(m.creditValue) from RegistrationModule m join m.registrationSession r
                where r.student.id=:student and r.deletedAt is null and r.status=CONFIRMED
                """,
                BigDecimal.class)
            .setParameter("student", studentId)
            .getSingleResult();
    var latest =
        manager
            .createQuery(
                """
                select r from RegistrationSession r where r.student.id=:student
                and r.deletedAt is null and r.status=CONFIRMED order by r.initiatedAt desc,r.id
                """,
                RegistrationSession.class)
            .setParameter("student", studentId)
            .setMaxResults(1)
            .getResultList();
    var periods =
        manager
            .createQuery(
                """
                select e.id,r.academicPeriodId,r.programmePeriodNumber,r.status
                from RegistrationSession r join r.programmeEnrolment e where r.student.id=:student
                and r.deletedAt is null and r.status<>CANCELLED and e.status=ACTIVE
                order by r.initiatedAt desc,r.id
                """,
                Period.class)
            .setParameter("student", studentId)
            .setMaxResults(100)
            .getResultList();
    return new RegistrationContext(
        credits == null ? BigDecimal.ZERO : credits,
        latest.isEmpty() ? null : summaries(latest).getFirst(),
        periods);
  }

  private QueuePage<RegistrationSummary> scopedRegistrations(
      UUID studentId,
      UUID periodId,
      String status,
      int page,
      int size,
      Map<String, String> params) {
    var bounds = RegisterQuery.page(page, size);
    String scope =
        "from RegistrationSession r join r.student s join r.programmeEnrolment e where r.deletedAt"
            + " is null";
    Map<String, Object> bindings = new HashMap<>();
    if (studentId != null) {
      scope += " and s.id=:student";
      bindings.put("student", studentId);
    }
    if (periodId != null) {
      scope += " and r.academicPeriodId=:periodId";
      bindings.put("periodId", periodId);
    }
    if (params.containsKey("id")) {
      scope += " and r.id=:id";
      bindings.put("id", UUID.fromString(params.get("id")));
    }
    var counts = counts(scope, bindings);
    if (!"ALL".equals(status)) {
      scope += " and r.status=:status";
      bindings.put("status", RegistrationStatus.valueOf(status));
    }
    var result =
        reader.read(
            RegistrationSession.class,
            scope,
            bindings,
            Map.of(
                "studentNumber",
                    List.of(
                        "s.studentNumber",
                        "concat(s.firstName,' ',s.lastName)",
                        "r.registrationNumber",
                        "r.academicPeriodCode",
                        "e.programmeCode",
                        "e.programmeName",
                        "r.statusReason"),
                "academicPeriodName", List.of("r.academicPeriodName", "r.academicPeriodCode"),
                "programmeCode", List.of("e.programmeCode", "e.programmeName"),
                "programmePeriodNumber", List.of("r.programmePeriodNumber"),
                "totalCredits",
                    List.of(
                        "(select sum(m.creditValue) from RegistrationModule m where"
                            + " m.registrationSession=r)"),
                "status", List.of("r.status"),
                "initiatedAt", List.of("r.initiatedAt")),
            "r.initiatedAt desc",
            params,
            bounds);
    return new QueuePage<>(summaries(result.getContent()), result.getTotalElements(), counts);
  }

  private List<RegistrationSummary> summaries(List<RegistrationSession> result) {
    Map<UUID, List<RegistrationModule>> modules = new HashMap<>();
    if (!result.isEmpty()) {
      var ids = result.stream().map(RegistrationSession::getId).toList();
      manager
          .createQuery(
              """
              select m.registrationSession.id,m from RegistrationModule m
              where m.registrationSession.id in :ids order by m.sortOrder,m.id
              """,
              Object[].class)
          .setParameter("ids", ids)
          .getResultList()
          .forEach(
              row ->
                  modules
                      .computeIfAbsent((UUID) row[0], key -> new ArrayList<>())
                      .add((RegistrationModule) row[1]));
    }
    return result.stream()
        .map(
            row ->
                StudentRegistrationService.summary(
                    row, modules.getOrDefault(row.getId(), List.of())))
        .toList();
  }

  public QueuePage<StudentConversionSummary> conversions(
      String status, int page, int size, Map<String, String> params) {
    var bounds = RegisterQuery.page(page, size);
    String scope =
        "from StudentConversionRequest r join r.student s join r.programmeEnrolment e where"
            + " r.deletedAt is null";
    Map<String, Object> bindings = new HashMap<>();
    var counts = counts(scope, bindings);
    if (!"ALL".equals(status)) {
      scope += " and r.status=:status";
      bindings.put("status", StudentConversionStatus.valueOf(status));
    }
    var result =
        reader.read(
            StudentConversionRequest.class,
            scope,
            bindings,
            Map.of(
                "studentNumber",
                    List.of(
                        "s.studentNumber",
                        "e.programmeCode",
                        "e.programmeName",
                        "r.failureReason",
                        "r.financeProvisioningStatus",
                        "r.portalProvisioningStatus"),
                "status", List.of("r.status"),
                "requestedAt", List.of("r.requestedAt")),
            "r.requestedAt desc",
            params,
            bounds);
    return new QueuePage<>(
        result.map(StudentConversionSummary::from).getContent(), result.getTotalElements(), counts);
  }

  private Map<String, Long> counts(String scope, Map<String, Object> bindings) {
    var query =
        manager.createQuery(
            "select r.status,count(r) " + scope + " group by r.status", Object[].class);
    bindings.forEach(query::setParameter);
    Map<String, Long> counts = new HashMap<>();
    query.getResultList().forEach(row -> counts.put(row[0].toString(), (Long) row[1]));
    return counts;
  }

  public record MonthlyRegistrations(int year, int month, long value) {}

  public record Dashboard(
      Map<String, Long> conversions,
      Map<String, Long> registrations,
      long confirmedModules,
      List<MonthlyRegistrations> months) {}

  public Dashboard overview(UUID periodId) {
    var conversionCounts =
        counts(
            "from StudentConversionRequest r join r.student s join r.programmeEnrolment e where"
                + " r.deletedAt is null",
            Map.of());
    String period = periodId == null ? "" : " and r.academicPeriodId=:period";
    Map<String, Object> scope = periodId == null ? Map.of() : Map.of("period", periodId);
    String sessions =
        " from RegistrationSession r join r.student s join r.programmeEnrolment e where r.deletedAt"
            + " is null"
            + period;
    var registrations = counts(sessions, scope);
    var modules =
        manager.createQuery(
            "select count(m) from RegistrationModule m join m.registrationSession r join r.student"
                + " s join r.programmeEnrolment e where r.status=CONFIRMED and r.deletedAt is null"
                + period,
            Long.class);
    scope.forEach(modules::setParameter);
    var months =
        manager.createQuery(
            "select year(r.initiatedAt), month(r.initiatedAt), count(r)"
                + sessions
                + " group by 1,2 order by 1 desc,2 desc",
            MonthlyRegistrations.class);
    scope.forEach(months::setParameter);
    return new Dashboard(
        conversionCounts,
        registrations,
        modules.getSingleResult(),
        months.setMaxResults(6).getResultList().reversed());
  }
}
