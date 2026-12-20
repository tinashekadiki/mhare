package zw.ac.uz.emhare.academicsetup.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicRegisterPage;
import zw.ac.uz.emhare.academicsetup.api.model.IntakeProgrammePageRequest;
import zw.ac.uz.emhare.academicsetup.application.AcademicRegisterService;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;

/** Bounded catalogue read endpoints. @author Tinashe K */
@RestController
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
@RequestMapping("/api/academic")
public class AcademicRegisterController {
  private final AcademicRegisterService registers;

  public AcademicRegisterController(AcademicRegisterService registers) {
    this.registers = registers;
  }

  @GetMapping("/registers/{resource}")
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint(
      "Signed-in catalogue readers. Additional archive permissions checked per resource.")
  public AcademicRegisterPage register(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return registers.read(resource, params, false);
  }

  @PostMapping("/lookups/intake-programmes")
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Signed-in readers of the active programme catalogue, scoped to a draft intake.")
  public AcademicRegisterPage intakeProgrammes(
      @Valid @RequestBody IntakeProgrammePageRequest request) {
    return registers.intakeProgrammes(request);
  }

  @GetMapping("/lookups/{resource}")
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint(
      "Signed-in catalogue readers. Additional archive permissions checked per resource.")
  public AcademicRegisterPage lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return registers.read(resource, params, true);
  }
}
