package zw.ac.uz.emhare.academicsetup.application;

import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.domain.model.Intake;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;

/**
 * Resolve intake eligibility without constructing curriculum or version graphs. @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class OpenIntakeLookup {
  private final EntityManager manager;
  private final Clock clock;
  private final RegisterReader reader;

  public OpenIntakeLookup(EntityManager manager, Clock clock, RegisterReader reader) {
    this.manager = manager;
    this.clock = clock;
    this.reader = reader;
  }

  public record OfferDates(
      LocalDate registrationDate,
      LocalDate orientationDate,
      LocalDate commencementDate,
      zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates exception) {}

  public OfferDates offerDates(UUID intakeId, UUID programmeId) {
    var intake = manager.find(Intake.class, intakeId);
    if (intake == null) throw new IllegalArgumentException("Intake not found.");
    var exception =
        programmeId == null
            ? null
            : manager
                .createQuery(
                    "from IntakeProgrammeOfferDates d where d.intakeId=:intake and"
                        + " d.programmeId=:programme",
                    zw.ac.uz.emhare.academicsetup.domain.model.IntakeProgrammeOfferDates.class)
                .setParameter("intake", intakeId)
                .setParameter("programme", programmeId)
                .getResultList()
                .stream()
                .findFirst()
                .map(row -> row.summary())
                .orElse(null);
    return new OfferDates(
        intake.getRegistrationDate(),
        intake.getOrientationDate(),
        intake.getCommencementDate(),
        exception);
  }

  public record RouteSelection(
      @NotNull @Size(max = 5000) Set<@NotNull UUID> programmeLevelIds,
      @NotNull @Size(max = 5000) Set<@NotNull UUID> programmeTypeIds,
      @NotNull @Size(max = 5000) Set<@NotNull UUID> academicUnitIds,
      @NotNull @Size(max = 30000) Set<@NotNull UUID> includedProgrammeIds,
      @NotNull @Size(max = 5000) Set<@NotNull UUID> excludedProgrammeIds) {}

  public record Matches(List<UUID> programmeIds, Set<UUID> programmeLevelIds) {}

  public Matches routeProgrammes(RouteSelection selection) {
    var rows =
        manager
            .createQuery(
                """
with Branch as (
  select root.id as unitId from AcademicUnit root where root.id in :units
  union
  select child.id as unitId from AcademicUnit child join Branch b on child.parent.id = b.unitId
)
select p.id, p.programmeLevel.id from Programme p
where p.status=ACTIVE and p.id not in :excluded and
  (p.id in :included or p.programmeLevel.id in :levels or p.programmeType.id in :types
  or p.owningAcademicUnit.id in (select b.unitId from Branch b))
order by p.code, p.id
""",
                Object[].class)
            .setParameter("units", selection.academicUnitIds())
            .setParameter("levels", selection.programmeLevelIds())
            .setParameter("types", selection.programmeTypeIds())
            .setParameter("included", selection.includedProgrammeIds())
            .setParameter("excluded", selection.excludedProgrammeIds())
            .setMaxResults(30001)
            .getResultList();
    if (rows.size() > 30000)
      throw new IllegalArgumentException("Select at most 30000 active programmes.");
    var programmes = new ArrayList<UUID>();
    var levels = new LinkedHashSet<UUID>();
    for (var row : rows) {
      programmes.add((UUID) row[0]);
      levels.add((UUID) row[1]);
    }
    return new Matches(programmes, levels);
  }

  public record Selection(
      @NotEmpty @Size(max = 30000) List<@NotNull UUID> programmeIds,
      @NotNull Map<String, String> params) {}

  public record Option(
      UUID id, String code, String name, LocalDate endsOn, int maximumProgrammeChoices) {}

  public record Results(List<Option> items, long totalElements) {}

  private static final String OPEN =
      """
      from Intake r where r.status=OPEN and r.academicYear.status=OPEN
      and :today between r.startsOn and r.endsOn
      and exists(select 1 from IntakeProgrammeLevelTarget t where t.intake=r)
      """;
  static final String ELIGIBLE =
      """
p.status=ACTIVE
and (exists(select 1 from IntakeProgrammeTarget t where t.intake=r and t.programme=p)
or (not exists(select 1 from IntakeProgrammeTarget t where t.intake=r)
and exists(select 1 from IntakeProgrammeLevelTarget t where t.intake=r and t.programmeLevel=p.programmeLevel)))
""";

  // Only service-to-service join keys cross the boundary. No names or programme graphs.
  public List<UUID> programmeIds(int page) {
    return manager
        .createQuery(
            "select p.id from Programme p where exists (select 1 "
                + OPEN
                + " and "
                + ELIGIBLE
                + ") order by p.id",
            UUID.class)
        .setParameter("today", LocalDate.now(clock))
        .setFirstResult(Math.toIntExact(RegisterQuery.page(page, 100).getOffset()))
        .setMaxResults(100)
        .getResultList();
  }

  public Results intakes(Selection selection) {
    var params = selection.params();
    var args = new HashMap<String, Object>();
    args.put("today", LocalDate.now(clock));
    args.put("programmes", selection.programmeIds());
    String scope =
        OPEN
            + " and exists(select 1 from Programme p where p.id in :programmes and "
            + ELIGIBLE
            + ")";
    if (params.containsKey("excludeIds")) {
      scope += " and r.id not in :excludeIds";
      args.put(
          "excludeIds",
          Arrays.stream(params.get("excludeIds").split(",")).map(UUID::fromString).toList());
    }
    if (params.containsKey("ids")) {
      scope += " and r.id in :ids";
      args.put("ids", Arrays.stream(params.get("ids").split(",")).map(UUID::fromString).toList());
    }
    var page =
        reader.read(
            Intake.class,
            scope,
            args,
            Map.of(
                "code",
                List.of("r.code"),
                "name",
                List.of("r.name"),
                "endsOn",
                List.of("r.endsOn")),
            "r.endsOn,r.name",
            params,
            RegisterQuery.page(
                Integer.parseInt(params.getOrDefault("page", "0")),
                Integer.parseInt(params.getOrDefault("size", "25"))));
    return new Results(
        page.stream()
            .map(
                row ->
                    new Option(
                        row.getId(),
                        row.getCode(),
                        row.getName(),
                        row.getEndsOn(),
                        row.getMaximumProgrammeChoices()))
            .toList(),
        page.getTotalElements());
  }
}
