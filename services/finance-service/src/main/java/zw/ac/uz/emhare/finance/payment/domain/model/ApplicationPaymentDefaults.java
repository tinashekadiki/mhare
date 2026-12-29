package zw.ac.uz.emhare.finance.payment.domain.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * @author Tinashe K
 */
@Audited
@Entity
@Table(name = "application_payment_defaults")
@SQLRestriction("deleted_at IS NULL")
public class ApplicationPaymentDefaults extends AuditableEntity {
  private boolean iveri;
  private boolean ecocash;

  public boolean allowsCard() {
    return iveri;
  }

  public boolean allowsEcoCash() {
    return ecocash;
  }

  public void configure(boolean card, boolean mobile, long version) {
    if (version != getVersion())
      throw new IllegalStateException("Payment methods changed. Refresh before saving.");
    iveri = card;
    ecocash = mobile;
  }
}
