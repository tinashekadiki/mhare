package zw.ac.uz.emhare.admissions.integration;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import zw.ac.uz.emhare.common.messaging.ConvertedApplicantPhoneEvent;
import zw.ac.uz.emhare.common.messaging.EmhareMessagingTopology;

/**
 * Declare the durable destination before publishing even if Student Records starts later. @author
 * Tinashe K
 */
@Configuration
public class ConvertedApplicantPhoneMessagingConfiguration {
  @Bean
  Declarables convertedApplicantPhoneDestination() {
    var events = new TopicExchange(EmhareMessagingTopology.EVENTS_EXCHANGE);
    var failures = new DirectExchange(EmhareMessagingTopology.DEAD_LETTER_EXCHANGE);
    String name = ConvertedApplicantPhoneEvent.QUEUE;
    String failureKey = EmhareMessagingTopology.deadLetterRoutingKey(name);
    var queue =
        QueueBuilder.durable(name)
            .deadLetterExchange(failures.getName())
            .deadLetterRoutingKey(failureKey)
            .build();
    var deadLetters = QueueBuilder.durable(EmhareMessagingTopology.deadLetterQueue(name)).build();
    return new Declarables(
        events,
        failures,
        queue,
        deadLetters,
        BindingBuilder.bind(queue).to(events).with(ConvertedApplicantPhoneEvent.EVENT),
        BindingBuilder.bind(deadLetters).to(failures).with(failureKey));
  }
}
