package zw.ac.uz.emhare.admissions.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import zw.ac.uz.emhare.common.messaging.ConvertedApplicantPhoneEvent;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;

/**
 * @author Tinashe K
 */
class ConvertedApplicantPhoneMessagingConfigurationTest {
  @Test
  void provisionsDurableRoutingBeforeStudentRecordsStarts() {
    var destination =
        new ConvertedApplicantPhoneMessagingConfiguration().convertedApplicantPhoneDestination();
    assertThat(destination.getDeclarablesByType(Queue.class)).hasSize(2).allMatch(Queue::isDurable);
    assertThat(destination.getDeclarablesByType(Binding.class))
        .anySatisfy(
            binding -> {
              assertThat(binding.getExchange()).isEqualTo(EmhareMessagingTopology.EVENTS_EXCHANGE);
              assertThat(binding.getDestination()).isEqualTo(ConvertedApplicantPhoneEvent.QUEUE);
              assertThat(binding.getRoutingKey()).isEqualTo(ConvertedApplicantPhoneEvent.EVENT);
            });
  }
}
