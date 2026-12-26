package zw.ac.uz.emhare.studentrecords.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.studentrecords.integration.http.AcademicSetupRegistrationHttpService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;

/**
 * @author Tinashe K
 */
class AcademicRegistrationCatalogueClientTest {

  @BeforeEach
  void authenticate() {
    Jwt jwt =
        new Jwt(
            "student-access-token",
            Instant.parse("2026-08-17T00:00:00Z"),
            Instant.parse("2026-08-17T01:00:00Z"),
            Map.of("alg", "none"),
            Map.of("sub", UUID.randomUUID().toString()));
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
  }

  @Test
  void translatesWrappedCurriculumRejectionsAndFailsClosedOnDependencyErrors() {
    var http = mock(AcademicSetupRegistrationHttpService.class);
    var client = new AcademicRegistrationCatalogueClient(http);
    var period = UUID.randomUUID();
    var programme = UUID.randomUUID();
    var response = mock(RestClientResponseException.class);
    when(response.getStatusCode())
        .thenReturn(HttpStatus.CONFLICT, HttpStatus.BAD_REQUEST, HttpStatus.INTERNAL_SERVER_ERROR);
    when(response.getResponseBodyAs(ProblemDetail.class))
        .thenReturn(
            ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "No approved curriculum"));
    var wrapped = new NoFallbackAvailableException("No fallback", response);
    when(http.getRegistrationCatalogueForProgramme(
            "Bearer student-access-token", period, programme, 1))
        .thenThrow(wrapped)
        .thenThrow(response)
        .thenThrow(wrapped)
        .thenThrow(
            new NoFallbackAvailableException(
                "No fallback", new java.util.concurrent.TimeoutException()))
        .thenReturn(null);
    assertThatThrownBy(() -> client.getRegistrationCatalogueForProgramme(period, programme, 1))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No approved curriculum");
    assertThatThrownBy(() -> client.getRegistrationCatalogueForProgramme(period, programme, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> client.getRegistrationCatalogueForProgramme(period, programme, 1))
        .isInstanceOf(ServiceDependencyUnavailableException.class);
    assertThatThrownBy(() -> client.getRegistrationCatalogueForProgramme(period, programme, 1))
        .isInstanceOf(ServiceDependencyUnavailableException.class);
    assertThatThrownBy(() -> client.getRegistrationCatalogueForProgramme(period, programme, 1))
        .isInstanceOf(ServiceDependencyUnavailableException.class);
  }

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void forwardsCurrentBearerTokenAcrossTheAcademicSetupBoundary() {
    AcademicSetupRegistrationHttpService httpService =
        mock(AcademicSetupRegistrationHttpService.class);
    AcademicRegistrationCatalogueClient client =
        new AcademicRegistrationCatalogueClient(httpService);
    UUID academicPeriodId = UUID.randomUUID();
    UUID programmeVersionId = UUID.randomUUID();
    RegistrationCatalogue catalogue = catalogue(academicPeriodId, programmeVersionId);
    when(httpService.getRegistrationCatalogue(
            "Bearer student-access-token", academicPeriodId, programmeVersionId, 4))
        .thenReturn(catalogue);
    RegistrationCatalogue resolved =
        client.getRegistrationCatalogue(academicPeriodId, programmeVersionId, 4);

    assertThat(resolved).isSameAs(catalogue);
    when(httpService.getRegistrationCatalogueForProgramme(
            "Bearer student-access-token", academicPeriodId, catalogue.programmeId(), 4))
        .thenReturn(catalogue);
    assertThat(
            client.getRegistrationCatalogueForProgramme(
                academicPeriodId, catalogue.programmeId(), 4))
        .isSameAs(catalogue);
    verify(httpService)
        .getRegistrationCatalogue(
            "Bearer student-access-token", academicPeriodId, programmeVersionId, 4);
  }

  private RegistrationCatalogue catalogue(UUID academicPeriodId, UUID programmeVersionId) {
    return new RegistrationCatalogue(
        academicPeriodId,
        "2026-S1",
        "Semester 1",
        LocalDate.parse("2026-01-01"),
        LocalDate.parse("2026-06-30"),
        programmeVersionId,
        UUID.randomUUID(),
        "BSC",
        "Bachelor of Science",
        "2026.1",
        UUID.randomUUID(),
        "SCI",
        "Faculty of Science",
        UUID.randomUUID(),
        "UG",
        "Undergraduate",
        4,
        List.of());
  }
}
