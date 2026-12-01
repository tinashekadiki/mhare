package zw.ac.uz.emhare.admissions.integration.http;

import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.ProgrammeHierarchyResolution;

/**
 * Academic Setup reads made without a signed-in user, such as workflow advances triggered by
 * document verification events. The client group authenticates with Keycloak client credentials
 * (ADR 0015).
 *
 * @author Tinashe K
 */
@HttpExchange(accept = "application/json")
public interface AcademicSetupBackgroundHttpService {

    @GetExchange("/api/academic/programmes/{programmeId}/hierarchy")
    ProgrammeHierarchyResolution getProgrammeHierarchy(@PathVariable("programmeId") UUID programmeId);
}
