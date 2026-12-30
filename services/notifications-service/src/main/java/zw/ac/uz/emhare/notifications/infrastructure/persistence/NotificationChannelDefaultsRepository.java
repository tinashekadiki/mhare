package zw.ac.uz.emhare.notifications.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults;

/**
 * @author Tinashe K
 */
public interface NotificationChannelDefaultsRepository
    extends JpaRepository<NotificationChannelDefaults, UUID> {
  Optional<NotificationChannelDefaults> findByChannel(NotificationChannelDefaults.Channel channel);
}
