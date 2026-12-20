package zw.ac.uz.emhare.coreidentity;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/**
 * The shared Core register contract, with zero-based pages and a maximum of 100 rows.
 *
 * @author Tinashe K
 */
public record CoreRegisterPage<T>(List<T> items, long totalElements) {
  public static PageRequest request(Map<String, String> params) {
    return RegisterQuery.page(
        Integer.parseInt(params.getOrDefault("page", "0")),
        Integer.parseInt(params.getOrDefault("size", "25")));
  }

  public static <E, T> CoreRegisterPage<T> from(Page<E> page, Function<E, T> project) {
    return new CoreRegisterPage<>(page.map(project).getContent(), page.getTotalElements());
  }
}
