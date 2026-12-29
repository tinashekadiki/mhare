package zw.ac.uz.emhare.common.support;

import java.util.Arrays;
import java.util.UUID;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Append inside the framework retry chain so each delivery attempt is visible. @author Tinashe K
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(
    name = "org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory")
class RabbitSupportLogging {
  @Bean
  static BeanPostProcessor listenerLogging() {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessAfterInitialization(Object bean, String name) {
        if (bean instanceof SimpleRabbitListenerContainerFactory factory) {
          var existing = factory.getAdviceChain();
          var chain =
              existing == null ? new Advice[1] : Arrays.copyOf(existing, existing.length + 1);
          chain[chain.length - 1] = (MethodInterceptor) RabbitSupportLogging::observe;
          factory.setAdviceChain(chain);
        }
        return bean;
      }
    };
  }

  private static Object observe(MethodInvocation invocation) throws Throwable {
    if (!(invocation.getArguments()[1] instanceof Message message)) return invocation.proceed();
    var properties = message.getMessageProperties();
    String id = properties.getMessageId();
    if (id == null || !id.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
      id = UUID.randomUUID().toString();
    String previous = MDC.get("correlationId");
    MDC.put("correlationId", id);
    long start = System.nanoTime();
    String outcome = "handled";
    try {
      return invocation.proceed();
    } catch (Throwable failure) {
      outcome = failure.getClass().getSimpleName();
      throw failure;
    } finally {
      LoggerFactory.getLogger(RabbitSupportLogging.class)
          .atLevel("handled".equals(outcome) ? Level.INFO : Level.WARN)
          .addKeyValue("event", "messaging.delivery")
          .addKeyValue("eventId", id)
          .addKeyValue("queue", properties.getConsumerQueue())
          .addKeyValue("outcome", outcome)
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1000000)
          .log("RabbitMQ listener {}", outcome);
      if (previous == null) MDC.remove("correlationId");
      else MDC.put("correlationId", previous);
    }
  }
}
