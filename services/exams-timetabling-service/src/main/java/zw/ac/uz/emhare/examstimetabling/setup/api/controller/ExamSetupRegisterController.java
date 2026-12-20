package zw.ac.uz.emhare.examstimetabling.setup.api.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.examstimetabling.setup.ExamSetupRegister;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "EXAMS_SETUP", name = "Exam setup")
@RequestMapping("/api/exams/setup")
public class ExamSetupRegisterController {
  private final ExamSetupRegister register;

  public ExamSetupRegisterController(ExamSetupRegister register) {
    this.register = register;
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping("/registers/summary")
  public Map<String, Map<String, Long>> summary(@RequestParam Map<String, String> params) {
    return register.summary(params);
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping("/registers/{resource}")
  public CampusRegister.Page page(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, false);
  }

  @RequiresPermission(value = "EXAMS_SETUP_READ", name = "View exam setup")
  @GetMapping("/lookups/{resource}")
  public CampusRegister.Page lookup(
      @PathVariable String resource, @RequestParam Map<String, String> params) {
    return register.page(resource, params, true);
  }
}
