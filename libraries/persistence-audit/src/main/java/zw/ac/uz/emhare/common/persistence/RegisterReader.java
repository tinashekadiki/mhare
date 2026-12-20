package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * Executes the same service-owned HQL scope for count and data, paging at the database. Supply the
 * root alias r and a WHERE clause that expresses the mandatory scope.
 *
 * @author Tinashe K
 */
@Component
public class RegisterReader {
  private final EntityManager manager;

  public RegisterReader(EntityManager manager) {
    this.manager = manager;
  }

  public <T> Page<T> read(
      Class<T> entity,
      String scope,
      Map<String, Object> bindings,
      Map<String, List<String>> columns,
      String defaultOrder,
      Map<String, String> parameters,
      Pageable page) {
    var query = RegisterQuery.hql(columns, parameters, defaultOrder);
    String filtered = scope + query.where();
    var count = manager.createQuery("select count(r) " + filtered, Long.class);
    var rows = manager.createQuery("select r " + filtered + query.order(), entity);
    for (Query statement : List.of(count, rows)) {
      bindings.forEach(statement::setParameter);
      for (int index = 0; index < query.values().size(); index++) {
        statement.setParameter("term" + index, query.values().get(index));
      }
    }
    long total = count.getSingleResult();
    rows.setFirstResult(Math.toIntExact(page.getOffset()));
    rows.setMaxResults(page.getPageSize());
    return new PageImpl<>(rows.getResultList(), page, total);
  }
}
