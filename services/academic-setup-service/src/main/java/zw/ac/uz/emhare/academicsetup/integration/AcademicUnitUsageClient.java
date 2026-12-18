package zw.ac.uz.emhare.academicsetup.integration;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/** Only an explicit negative response from every owner permits removal. @author Tinashe K */
@Component
public record AcademicUnitUsageClient(
    CoreIdentity coreIdentity,
    Admissions admissions,
    Finance finance,
    StudentRecords studentRecords) {

  public interface CoreIdentity {
    @GetExchange("/api/core/academic-unit-usage/{id}")
    Boolean referenced(
        @PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);
  }

  public interface Admissions {
    @GetExchange("/api/admissions/academic-unit-usage/{id}")
    Boolean referenced(
        @PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);
  }

  public interface Finance {
    @GetExchange("/api/finance/academic-unit-usage/{id}")
    Boolean referenced(
        @PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);
  }

  public interface StudentRecords {
    @GetExchange("/api/student-records/academic-unit-usage/{id}")
    Boolean referenced(
        @PathVariable("id") UUID id, @RequestHeader("Authorization") String authorization);
  }

  public void requireUnreferenced(UUID id, String authorization) {
    try {
      requireUnused(coreIdentity.referenced(id, authorization), "Core Identity");
      requireUnused(admissions.referenced(id, authorization), "Admissions");
      requireUnused(finance.referenced(id, authorization), "Finance");
      requireUnused(studentRecords.referenced(id, authorization), "Student Records");
    } catch (org.springframework.web.client.RestClientException
        | org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException failure) {
      throw unavailable(failure);
    }
  }

  private static void requireUnused(Boolean referenced, String source) {
    if (referenced == null) throw unavailable(null);
    if (referenced)
      throw new IllegalStateException(source + " has related records for this academic unit.");
  }

  private static ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Unable to verify academic unit relationships. Permanent deletion is blocked.", cause);
  }
}
