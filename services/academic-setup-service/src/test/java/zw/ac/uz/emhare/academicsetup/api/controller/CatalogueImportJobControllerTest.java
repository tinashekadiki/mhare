package zw.ac.uz.emhare.academicsetup.api.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueDataset;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportJobs;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportJobs.Page;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService;
import zw.ac.uz.emhare.academicsetup.catalogueimport.ProgrammeDurationCorrection;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/** Verifies the HTTP contract with the real method security interceptor. @author Tinashe K */
@SpringJUnitConfig(CatalogueImportJobControllerTest.Security.class)
class CatalogueImportJobControllerTest {
  @EnableMethodSecurity
  @Import(CatalogueImportJobController.class)
  static class Security {}

  private static final String PATH = "/api/academic/catalogue-imports/jobs";
  private static final String MODULES = "ACADEMIC_SETUP_MODULE_CREATE";
  private static final String UNITS = "ACADEMIC_SETUP_UNIT_CREATE";
  private static final byte[] DATA =
      "code,name\nCS,Computer Science".getBytes(java.nio.charset.StandardCharsets.UTF_8);

  @Autowired CatalogueImportJobController controller;
  @MockitoBean CatalogueImportJobs jobs;

  private Authentication authenticate(String permission) {
    Jwt token =
        Jwt.withTokenValue("test")
            .header("alg", "test")
            .subject(UUID.randomUUID().toString())
            .build();
    var auth =
        new JwtAuthenticationToken(
            token, List.of(new SimpleGrantedAuthority("PERM_" + permission)));
    SecurityContextHolder.getContext().setAuthentication(auth);
    return auth;
  }

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
  }

  private MockMultipartFile upload(String name, byte[] data) {
    return new MockMultipartFile("file", name, "application/octet-stream", data);
  }

  static Stream<Arguments> importPermissions() {
    return Arrays.stream(CatalogueImportController.class.getDeclaredMethods())
        .filter(method -> method.isAnnotationPresent(RequiresPermission.class))
        .map(
            method ->
                Arguments.of(
                    method.getAnnotation(PostMapping.class).value()[0].substring(1),
                    method.getAnnotation(RequiresPermission.class).value()));
  }

  @ParameterizedTest
  @MethodSource("importPermissions")
  void previewRequiresTheSameAuthorityAsTheExistingImport(String dataset, String permission)
      throws Exception {
    var file = upload("input.csv", DATA);
    var other = authenticate(permission.equals(MODULES) ? UNITS : MODULES);
    assertThatThrownBy(() -> controller.preview(other, dataset, file, null, null, false, false))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(jobs);
    var authorized = authenticate(permission);
    controller.preview(authorized, dataset, file, null, null, false, false);
    verify(jobs).preview(authorized, dataset, "input.csv", DATA, null, null, false, false);
  }

  @Test
  void deniesUnknownDatasetsAndAllJobEndpointsToReaders() {
    var actor = authenticate(MODULES);
    var file = upload("input.csv", DATA);
    assertThatThrownBy(() -> controller.preview(actor, "unknown", file, null, null, false, false))
        .isInstanceOf(IllegalArgumentException.class);
    var reader = authenticate("ACADEMIC_SETUP_MODULE_READ");
    UUID id = UUID.randomUUID();
    assertThatThrownBy(() -> controller.skip(reader, id)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> controller.apply(reader, id, "preview-digest"))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> controller.status(reader, id))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> controller.rows(reader, id, "sample", 0, 25, Map.of()))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> controller.list(reader, 0, 10, ""))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(jobs);
  }

  @Test
  void validatesMultipartFileBeforeQueuing() {
    var actor = authenticate(MODULES);
    for (var file :
        List.of(
            upload(null, DATA),
            upload("file.xls", DATA),
            upload("file.csv", new byte[0]),
            upload("file.xlsx", new byte[512 * 1024 + 1]),
            upload("../file.csv", DATA),
            upload("bad\nfile.xlsx", DATA))) {
      assertThatThrownBy(() -> controller.preview(actor, "modules", file, null, null, false, false))
          .isInstanceOf(IllegalArgumentException.class);
    }
    verifyNoInteractions(jobs);
  }

  @Test
  void existingUploadRouteStillPreviewsSynchronouslyWhenBothControllersAreRegistered()
      throws Exception {
    var actor = authenticate(MODULES);
    var imports = mock(CatalogueImportService.class);
    var existing = new CatalogueImportController(imports, mock(ProgrammeDurationCorrection.class));
    var mvc = MockMvcBuilders.standaloneSetup(controller, existing).build();
    mvc.perform(
            multipart("/api/academic/catalogue-imports/modules")
                .file(upload("modules.csv", DATA))
                .principal(actor))
        .andExpect(status().isOk());
    verify(imports)
        .process(
            CatalogueDataset.MODULES,
            "modules.csv",
            DATA,
            CatalogueImportService.Mode.PREVIEW,
            "",
            null,
            false,
            false);
    verifyNoInteractions(jobs);
  }

  @Test
  void ignoresOwnerOverridesAndPreservesNotFoundForAnInaccessibleJob() throws Exception {
    var actor = authenticate(MODULES);
    var id = UUID.randomUUID();
    when(jobs.status(actor, id)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
    MockMvcBuilders.standaloneSetup(controller)
        .build()
        .perform(
            get(PATH + "/{id}", id).param("owner", UUID.randomUUID().toString()).principal(actor))
        .andExpect(status().isNotFound());
    verify(jobs).status(actor, id);
    verifyNoMoreInteractions(jobs);
  }

  @Test
  void queuesUploadsAndActionsWithTheAuthenticatedOwnerScopeAndDigest() throws Exception {
    var actor = authenticate("ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE");
    UUID version = UUID.randomUUID(), programme = UUID.randomUUID(), id = UUID.randomUUID();
    MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
    mvc.perform(
            multipart(PATH + "/curriculum-modules")
                .file(upload("modules.XLSX", DATA))
                .param("scopeId", version.toString())
                .param("programmeId", programme.toString())
                .principal(actor))
        .andExpect(status().isAccepted());
    verify(jobs)
        .preview(
            actor, "curriculum-modules", "modules.XLSX", DATA, version, programme, false, false);
    mvc.perform(
            multipart(PATH + "/curriculum-modules")
                .file(upload("modules.csv", DATA))
                .param("skipExistingCodes", "true")
                .principal(actor))
        .andExpect(status().isAccepted());
    verify(jobs).preview(actor, "curriculum-modules", "modules.csv", DATA, null, null, false, true);
    mvc.perform(post(PATH + "/{id}/skip", id).principal(actor)).andExpect(status().isAccepted());
    verify(jobs).skip(actor, id);
    mvc.perform(post(PATH + "/{id}/apply", id).principal(actor)).andExpect(status().isBadRequest());
    mvc.perform(
            post(PATH + "/{id}/apply", id)
                .param("expectedDigest", "verified-digest")
                .principal(actor))
        .andExpect(status().isAccepted());
    verify(jobs).apply(actor, id, "verified-digest");
    mvc.perform(get(PATH + "/{id}", id).principal(actor)).andExpect(status().isOk());
    verify(jobs).status(actor, id);
  }

  @Test
  void forwardsBoundedHistoryAndRowQueriesIncludingColumnFiltersToOwnerScopedService()
      throws Exception {
    var actor = authenticate("ACADEMIC_SETUP_PROGRAMME_UPDATE");
    var id = UUID.randomUUID();
    MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
    when(jobs.list(actor, 0, 10, "")).thenReturn(new Page(List.of(), 28, 1));
    mvc.perform(get(PATH).principal(actor))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.activeCount").value(1))
        .andExpect(jsonPath("$.totalElements").value(28));
    mvc.perform(
            get(PATH)
                .param("page", "2")
                .param("size", "5")
                .param("search", "years")
                .principal(actor))
        .andExpect(status().isOk());
    verify(jobs).list(actor, 2, 5, "years");
    mvc.perform(get(PATH + "/{id}/rows", id).principal(actor)).andExpect(status().isOk());
    verify(jobs).rows(actor, id, "sample", 0, 25, Map.of());
    var params =
        Map.of(
            "section",
            "errors",
            "page",
            "1",
            "size",
            "50",
            "sort",
            "row",
            "direction",
            "desc",
            "filter.code",
            "BIO");
    var request = get(PATH + "/{id}/rows", id).principal(actor);
    params.forEach(request::param);
    mvc.perform(request).andExpect(status().isOk());
    verify(jobs).rows(actor, id, "errors", 1, 50, params);
  }
}
