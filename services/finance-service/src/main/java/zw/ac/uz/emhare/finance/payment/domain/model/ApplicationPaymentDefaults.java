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
  private boolean zimswitch;
  private String zimswitchCredentials, zimswitchCurrencies;

  public boolean allowsSwitch() {
    return zimswitch;
  }

  public String switchCredentials() {
    return zimswitchCredentials;
  }

  public String switchCurrencies() {
    return zimswitchCurrencies;
  }

  public void enableSwitch(boolean enabled) {
    zimswitch = enabled;
  }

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

  private String iveriCredentials, ecocashCredentials, iveriCurrencies, ecocashCurrencies;
  private java.util.UUID iveriLogoDocumentId, ecocashLogoDocumentId, zimswitchLogoDocumentId;

  public String cardCredentials() {
    return iveriCredentials;
  }

  public String mobileCredentials() {
    return ecocashCredentials;
  }

  public String cardCurrencies() {
    return iveriCurrencies;
  }

  public String mobileCurrencies() {
    return ecocashCurrencies;
  }

  public java.util.UUID cardLogo() {
    return iveriLogoDocumentId;
  }

  public java.util.UUID mobileLogo() {
    return ecocashLogoDocumentId;
  }

  public java.util.UUID switchLogo() {
    return zimswitchLogoDocumentId;
  }

  public void configureCard(
      String credentials, String currencies, java.util.UUID logo, boolean active) {
    iveriCredentials = credentials;
    iveriCurrencies = currencies;
    iveriLogoDocumentId = logo;
    iveri = active;
  }

  public void configureMobile(
      String credentials, String currencies, java.util.UUID logo, boolean active) {
    ecocashCredentials = credentials;
    ecocashCurrencies = currencies;
    ecocashLogoDocumentId = logo;
    ecocash = active;
  }

  public void configureSwitch(
      String credentials, String currencies, java.util.UUID logo, boolean active) {
    zimswitchCredentials = credentials;
    zimswitchCurrencies = currencies;
    zimswitch = active;
    zimswitchLogoDocumentId = logo;
  }
}
