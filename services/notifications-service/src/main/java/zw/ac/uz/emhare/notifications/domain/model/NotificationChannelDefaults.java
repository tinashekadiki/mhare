package zw.ac.uz.emhare.notifications.domain.model;

import jakarta.persistence.*;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.*;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * @author Tinashe K
 */
@Entity
@Audited
@Table(name = "notification_channel_defaults")
@SQLRestriction("deleted_at IS NULL")
public class NotificationChannelDefaults extends AuditableEntity {
  public enum Channel {
    EMAIL,
    SMS
  }

  public enum Mode {
    DEFAULT,
    DISABLED,
    CUSTOM
  }

  public enum Security {
    STARTTLS,
    TLS
  }

  @Enumerated(EnumType.STRING)
  @Column(length = 12)
  private Channel channel;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private Mode mode = Mode.DEFAULT;

  @Column(length = 500)
  private String endpoint;

  private Integer port;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private Security security;

  @Column(length = 254)
  private String sender;

  @Column(length = 120)
  private String displayName;

  @Column(length = 254)
  private String username;

  @NotAudited
  @Column(columnDefinition = "text")
  private String protectedCredential;

  protected NotificationChannelDefaults() {}

  public NotificationChannelDefaults(Channel channel) {
    this.channel = channel;
  }

  public void configure(
      Mode mode,
      String endpoint,
      Integer port,
      Security security,
      String sender,
      String displayName,
      String username,
      String credential) {
    this.mode = mode;
    this.endpoint = endpoint;
    this.port = port;
    this.security = security;
    this.sender = sender;
    this.displayName = displayName;
    this.username = username;
    this.protectedCredential = credential;
  }

  public Channel channel() {
    return channel;
  }

  public Mode mode() {
    return mode;
  }

  public String endpoint() {
    return endpoint;
  }

  public Integer port() {
    return port;
  }

  public Security security() {
    return security;
  }

  public String sender() {
    return sender;
  }

  public String displayName() {
    return displayName;
  }

  public String username() {
    return username;
  }

  public String protectedCredential() {
    return protectedCredential;
  }

  public long revision() {
    return getId() == null ? -1 : getVersion();
  }
}
