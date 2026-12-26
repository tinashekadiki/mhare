package zw.ac.uz.emhare.common.web;

import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;

/** Active applicant categories in Core's display order. @author Tinashe K */
@FunctionalInterface
public interface ApplicantCategoryLookup {
  record Category(String id, String name) {}

  record Page(List<Category> items, long totalElements) {}

  @GetExchange("/api/core/lookups/applicantProfile/APPLICANT_CATEGORIES")
  Page page(@RequestParam("page") int page, @RequestParam("size") int size);

  default List<Category> active() {
    List<Category> result = new ArrayList<>();
    try {
      for (int index = 0; ; index++) {
        Page response = page(index, 100);
        result.addAll(response.items());
        if (result.size() >= response.totalElements()) return List.copyOf(result);
        if (response.items().isEmpty())
          throw new IllegalStateException("Incomplete category register.");
      }
    } catch (RuntimeException failure) {
      throw new ServiceDependencyUnavailableException(
          "Applicant categories could not be loaded from Core.", failure);
    }
  }

  default String requireActive(String value) {
    return requireActive(active(), value);
  }

  static String requireActive(List<Category> options, String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Applicant category is required.");
    return options.stream()
        .map(Category::id)
        .filter(code -> code.equalsIgnoreCase(value.trim()))
        .findFirst()
        .orElseThrow(
            () -> new IllegalArgumentException("Unsupported applicant category: " + value.trim()));
  }
}
