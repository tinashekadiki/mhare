package zw.ac.uz.emhare.assessmentresults.result;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.assessmentresults.assessment.api.controller.AssessmentOperationsController;
import zw.ac.uz.emhare.assessmentresults.result.api.controller.ResultPublicationController;
import zw.ac.uz.emhare.common.web.EmhareApiExceptionHandler;

/** Validates the scoped result registers against PostgreSQL. @author Tinashe K */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "emhare.assessment.worker.initial-delay=3600000",
      "eureka.client.enabled=false"
    })
class PublishedResultRegisterPostgresqlTest {
  @Container
  static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry p) {
    org.flywaydb.core.Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .load()
        .migrate();
    p.add("spring.datasource.url", postgres::getJdbcUrl);
    p.add("spring.datasource.username", postgres::getUsername);
    p.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired ResultPublicationService service;
  @Autowired AssessmentOperationsController operations;

  @Test
  void taskHistoryUsesCalculationReadPermissionAndResolvesTheLiteralHistoryRoute()
      throws Exception {
    var mvc =
        MockMvcBuilders.standaloneSetup(operations)
            .setControllerAdvice(new EmhareApiExceptionHandler())
            .build();
    var jwt =
        Jwt.withTokenValue("test")
            .header("alg", "test")
            .subject(UUID.randomUUID().toString())
            .build();
    String path = "/api/assessment-results/calculation-jobs/history";
    try {
      var denied =
          new JwtAuthenticationToken(
              jwt,
              List.of(new SimpleGrantedAuthority("PERM_ASSESSMENT_RESULTS_OPERATION_CALCULATE")));
      SecurityContextHolder.getContext().setAuthentication(denied);
      mvc.perform(get(path).principal(denied)).andExpect(status().isForbidden());
      var reader =
          new JwtAuthenticationToken(
              jwt, List.of(new SimpleGrantedAuthority("PERM_ASSESSMENT_RESULTS_CALCULATION_READ")));
      SecurityContextHolder.getContext().setAuthentication(reader);
      mvc.perform(get(path).principal(reader))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.activeCount").value(0))
          .andExpect(header().string("Cache-Control", "no-store"));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void appliesCurrentVersionPeriodAndColumnCriteriaInPostgresql() {
    UUID periodId = UUID.randomUUID();
    var query =
        Map.of(
            "sort",
            "moduleCode",
            "direction",
            "desc",
            "search",
            "CSC",
            "filter.studentNumber",
            "R1");
    var controller = new ResultPublicationController(service, null);
    assertThat(controller.publishedResults("R", 1, 25, periodId, query).content()).isEmpty();
    assertThat(controller.publishedResults("", 0, 25, null, Map.of()).totalElements()).isZero();
    var queue = controller.amendments(periodId, 0, 25, query);
    assertThat(queue.content()).isEmpty();
    assertThat(queue.counts()).isEmpty();
    assertThat(service.amendments(null, 0, 25, Map.of()).totalElements()).isZero();
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.assessment.AssessmentRegister assessmentRegister;

  @Test
  void assessmentQueuesSupportScopeAndSearch() {
    var assessment =
        new zw.ac.uz.emhare.assessmentresults.assessment.api.controller
            .AssessmentRegisterController(assessmentRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    assessment.offerings(params);
    assessment.approvedOfferings(params);
    assessment.components(params);
    assessment.schemeComponents(params);
    assertThatIllegalArgumentException().isThrownBy(() -> assessment.schemeComponents(Map.of()));
    assessment.schemes(params);
    assertThatIllegalArgumentException().isThrownBy(() -> assessment.schemes(Map.of()));
    assessment.sources(params);
    assessment.roster(params);
    assessment.componentRoster(UUID.randomUUID(), params);
    assessment.amendments(params);
    assessment.calculations(params);
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.result.PublicationRegister resultRegister;

  @Test
  void resultQueuesSupportScopeAndSearch() {
    var result =
        new zw.ac.uz.emhare.assessmentresults.result.api.controller.PublicationRegisterController(
            resultRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    assertThat(result.correctionSources(UUID.randomUUID(), params).items()).isEmpty();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> result.correctionSources(UUID.randomUUID(), Map.of("sort", "bogus")));
    result.grading(params);
    result.gradingBands(params);
    assertThatIllegalArgumentException().isThrownBy(() -> result.gradingBands(Map.of()));
    result.approvedGrading(params);
    result.batches(params);
    result.batchResults(params);
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.progression.ProgressionRegister progressionRegister;

  @Test
  void progressionQueuesSupportScopeAndSearch() {
    var progression =
        new zw.ac.uz.emhare.assessmentresults.progression.api.controller
            .ProgressionRegisterController(progressionRegister);
    var id = UUID.randomUUID().toString();
    var params =
        Map.of(
            "academicPeriodId",
            id,
            "parentId",
            id,
            "rosterId",
            id,
            "search",
            "U",
            "size",
            "10",
            "page",
            "1");
    progression.rules(params);
    progression.ruleOutcomes(params);
    assertThatIllegalArgumentException().isThrownBy(() -> progression.ruleOutcomes(Map.of()));
    progression.approvedRules(params);
    progression.scopes(params);
    progression.rosters(params);
    progression.decisions(params);
    progression.decisionResults(params);
  }

  @Autowired zw.ac.uz.emhare.assessmentresults.assessment.AssessmentCalculationJobs jobs;
  @Autowired zw.ac.uz.emhare.assessmentresults.assessment.AssessmentCalculationWorker worker;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Test
  void queuesAndCalculatesMultipleBatchesAtomicallyAndPagesOnlyForItsOwner() {
    UUID actor = UUID.randomUUID(),
        offering = UUID.randomUUID(),
        scheme = UUID.randomUUID(),
        module = UUID.randomUUID(),
        period = UUID.randomUUID(),
        component = UUID.randomUUID();
    jdbc.update(
        "insert into assessment_module_offerings"
            + " (id,module_id,module_code,module_name,academic_period_id,academic_period_code,academic_period_name,assigned_instructor_user_id,status,created_at,updated_at,version)"
            + " values (?,?,'CS','Computing',?,'S1','Semester',?,'ACTIVE',now(),now(),0)",
        offering,
        module,
        period,
        actor);
    assertThatThrownBy(() -> jobs.enqueue(offering, actor))
        .isInstanceOf(IllegalStateException.class);
    jdbc.update(
        "insert into assessment_schemes"
            + " (id,module_offering_id,scheme_version,name,status,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,version)"
            + " values (?,?,1,'Exam','DRAFT',null,null,null,now(),now(),0)",
        scheme,
        offering);
    jdbc.update(
        "insert into assessment_components"
            + " (id,assessment_scheme_id,code,name,component_type,weight_percent,maximum_mark,capture_opens_at,capture_closes_at,sort_order,created_at,updated_at,version)"
            + " values (?,?,'EX','Exam','FINAL_EXAM',100,100,now(),now()+interval '1"
            + " week',1,now(),now(),0)",
        component,
        scheme);
    jdbc.update(
        "update assessment_schemes set"
            + " status='APPROVED',approved_by_user_id=?,approved_at=now(),approval_reason='Approved'"
            + " where id=?",
        actor,
        scheme);
    jdbc.update(
        "insert into registration_roster_imports"
            + " (id,source_event_id,registration_session_id,student_id,student_number,programme_enrolment_id,programme_id,programme_version_id,academic_period_id,academic_period_code,academic_period_name,academic_period_starts_on,academic_period_ends_on,programme_period_number,imported_at,created_at,updated_at,version)"
            + " select"
            + " gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),'R'||lpad(i::text,3,'0'),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),?,'S1','Semester',current_date,current_date+1,1,now(),now(),now(),0"
            + " from generate_series(1,103) t(i)",
        period);
    jdbc.update(
        "insert into assessment_roster_entries"
            + " (id,roster_import_id,registration_module_id,curriculum_module_id,module_id,module_code,module_name,curriculum_module_type,credit_value,eligibility_status,created_at,updated_at,version)"
            + " select"
            + " gen_random_uuid(),id,gen_random_uuid(),gen_random_uuid(),?,'CS','Computing','COMPULSORY',12,'ELIGIBLE',now(),now(),0"
            + " from registration_roster_imports where academic_period_id=?",
        module,
        period);
    jdbc.update(
        "insert into student_assessment_marks"
            + " (id,assessment_component_id,assessment_roster_entry_id,revision_number,score,status,capture_method,captured_by_user_id,captured_at,submitted_by_user_id,submitted_at,created_at,updated_at,version)"
            + " select"
            + " gen_random_uuid(),?,id,1,82.5,'SUBMITTED','MANUAL',?,now(),?,now(),now(),now(),0"
            + " from assessment_roster_entries where module_id=? limit 102",
        component,
        actor,
        actor,
        module);
    var versions =
        assessmentRegister.schemes(Map.of("parentId", offering.toString(), "search", "EX"));
    assertThat(versions.totalElements()).isOne();
    assertThat(
            assessmentRegister
                .schemeComponents(Map.of("parentId", scheme.toString(), "filter.code", "EX"))
                .totalElements())
        .isOne();
    var resolver =
        org.mockito.Mockito.mock(zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver.class);
    var principal =
        new zw.ac.uz.emhare.common.security.EmhareCurrentUser(
            actor, actor, "staff@example.test", "staff", "Staff", Set.of());
    org.mockito.Mockito.when(resolver.fromAuthentication(null)).thenReturn(Optional.of(principal));
    var controller =
        new zw.ac.uz.emhare.assessmentresults.assessment.api.controller
            .AssessmentOperationsController(null, jobs, resolver);
    assertThat(controller.refreshBeforeCalculating().getStatusCode().value()).isEqualTo(409);
    var response = controller.calculate(null, offering);
    assertThat(response.getStatusCode().value()).isEqualTo(202);
    var run = response.getBody();
    assertThat(controller.calculations(null, Map.of("size", "1")).totalElements()).isOne();
    var active = controller.calculationHistory(null, 0, 1, "coMpUTing").getBody();
    assertThat(active.activeCount()).isOne();
    assertThat(active.totalElements()).isOne();
    assertThat(active.items().getFirst().moduleOfferingId()).isEqualTo(offering);
    assertThat(active.items().getFirst().moduleCode()).isEqualTo("CS");
    assertThat(active.items().getFirst().completedAt()).isNull();
    assertThat(jobs.taskHistory(UUID.randomUUID(), 0, 10, "").activeCount()).isZero();
    var unmatched = jobs.taskHistory(actor, 0, 10, "%");
    assertThat(unmatched.totalElements()).isZero();
    assertThat(unmatched.activeCount()).isOne();
    assertThatIllegalArgumentException().isThrownBy(() -> jobs.taskHistory(actor, -1, 10, ""));
    assertThat(controller.calculation(null, run.id()).status().name()).isEqualTo("RUNNING");
    assertThat(controller.outcomes(null, run.id(), Map.of()).items()).isEmpty();
    assertThat(run.status().name()).isEqualTo("RUNNING");
    assertThat(jobs.enqueue(offering, actor).id()).isEqualTo(run.id());
    assertThat(jobs.history(actor, Map.of("offeringId", offering.toString())).totalElements())
        .isOne();
    assertThat(jobs.history(UUID.randomUUID(), Map.of()).totalElements()).isZero();
    assertThatThrownBy(() -> jobs.outcomes(run.id(), UUID.randomUUID(), Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    worker.process();
    worker.process();
    var done = jobs.details(run.id(), actor);
    assertThat(done.status().name()).isEqualTo("COMPLETED");
    assertThat(done.completeResultCount()).isEqualTo(102);
    assertThat(done.outcomes()).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assessment_calculation_component_evidence where"
                    + " calculation_run_id=?",
                Long.class,
                run.id()))
        .isEqualTo(102);
    var page =
        jobs.outcomes(
            run.id(),
            actor,
            Map.of(
                "size",
                "25",
                "page",
                "1",
                "filter.studentNumber",
                "R",
                "sort",
                "studentNumber",
                "direction",
                "desc"));
    assertThat(page.items()).hasSize(25);
    assertThat(page.items().getFirst().toString()).contains("R078");
    assertThat(page.totalElements()).isEqualTo(103);
    assertThat(jobs.outcomes(run.id(), actor, Map.of("search", "EX")).totalElements()).isOne();
    jdbc.update(
        "insert into student_assessment_marks"
            + " (id,assessment_component_id,assessment_roster_entry_id,revision_number,score,status,capture_method,captured_by_user_id,captured_at,submitted_by_user_id,submitted_at,created_at,updated_at,version)"
            + " select"
            + " gen_random_uuid(),?,r.id,1,92.5,'SUBMITTED','MANUAL',?,now(),?,now(),now(),now(),0"
            + " from assessment_roster_entries r where module_id=? and not exists(select 1 from"
            + " student_assessment_marks m where m.assessment_roster_entry_id=r.id)",
        component,
        actor,
        actor,
        module);
    var full = jobs.enqueue(offering, actor);
    worker.process();
    assertThat(jobs.details(full.id(), actor).publicationEvidenceAvailable()).isTrue();
    assertThatIllegalArgumentException().isThrownBy(() -> jobs.details(UUID.randomUUID(), actor));
    assertThatIllegalArgumentException().isThrownBy(() -> jobs.enqueue(UUID.randomUUID(), actor));
    var retry = jobs.enqueue(offering, actor);
    jdbc.update("update assessment_schemes set status='SUPERSEDED' where id=?", scheme);
    worker.process();
    assertThat(jobs.details(retry.id(), actor).status().name()).isEqualTo("FAILED");
    assertThat(jobs.outcomes(retry.id(), actor, Map.of()).items()).isEmpty();
    var recent = jobs.taskHistory(actor, 0, 1, "");
    assertThat(recent.totalElements()).isEqualTo(3);
    assertThat(recent.activeCount()).isZero();
    assertThat(recent.items().getFirst().id()).isEqualTo(retry.id());
    assertThat(recent.items().getFirst().completedAt()).isNotNull();
    assertThat(jobs.taskHistory(actor, 1, 1, "s1").items().getFirst().id()).isEqualTo(full.id());
    assertThat(jobs.taskHistory(actor, 0, 10, "completed").totalElements()).isEqualTo(2);
  }
}
