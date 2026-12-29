package zw.ac.uz.emhare.common.support;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.UUID;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * @author Tinashe K
 */
@ExtendWith(OutputCaptureExtension.class)
class SupportEventsTest {
  @Test
  void outboxDistinguishesRetryExhaustionAndConfirmation(CapturedOutput output) {
    UUID id = UUID.randomUUID();
    TransactionSynchronizationManager.initSynchronization();
    try {
      SupportEvents.outbox(id, "fee.required", "PENDING", 0);
      assertThat(output.getAll()).doesNotContain(id.toString());
      TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
    SupportEvents.outbox(id, "fee.required", "PENDING", 1);
    SupportEvents.outbox(id, "fee.required", "PUBLISHED", 1);
    SupportEvents.outbox(id, "fee.required", "DEAD", 20);
    assertThat(output.getAll())
        .contains(id.toString(), "PENDING", "PUBLISHED", "WARN", "ERROR", "DEAD");
  }

  @Test
  void wrapsEachListenerAttemptWithoutReplacingRetryOrLeakingContext(CapturedOutput output)
      throws Throwable {
    var processor = RabbitSupportLogging.listenerLogging();
    var factory = new SimpleRabbitListenerContainerFactory();
    MethodInterceptor retry = invocation -> invocation.proceed();
    factory.setAdviceChain(retry);
    assertThat(processor.postProcessAfterInitialization(factory, "rabbit")).isSameAs(factory);
    assertThat(factory.getAdviceChain()).hasSize(2).startsWith(retry);
    var logging = (MethodInterceptor) factory.getAdviceChain()[1];
    var invocation = mock(MethodInvocation.class);
    var message = new Message("private payload".getBytes());
    String id = UUID.randomUUID().toString();
    message.getMessageProperties().setMessageId(id);
    message.getMessageProperties().setConsumerQueue("finance.receipt.v1");
    when(invocation.getArguments()).thenReturn(new Object[] {null, message});
    when(invocation.proceed())
        .thenAnswer(
            i -> {
              assertThat(MDC.get("correlationId")).isEqualTo(id);
              return "ok";
            })
        .thenThrow(new IllegalArgumentException("private message"));
    assertThat(logging.invoke(invocation)).isEqualTo("ok");
    assertThat(MDC.get("correlationId")).isNull();
    MDC.put("correlationId", "outer");
    try {
      message.getMessageProperties().setMessageId("private header");
      assertThatThrownBy(() -> logging.invoke(invocation))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(MDC.get("correlationId")).isEqualTo("outer");
    } finally {
      MDC.clear();
    }
    assertThat(output.getAll())
        .contains(id, "finance.receipt.v1", "IllegalArgumentException")
        .doesNotContain("private");
    var other = new SimpleRabbitListenerContainerFactory();
    processor.postProcessAfterInitialization(other, "empty");
    assertThat(other.getAdviceChain()).hasSize(1);
    when(invocation.getArguments()).thenReturn(new Object[] {null, new Object()});
    assertThatThrownBy(() -> logging.invoke(invocation))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(processor.postProcessAfterInitialization("other", "other")).isEqualTo("other");
  }

  @Test
  void logsJobOutcomesWithoutWorkerMessagesAndRestoresContext(CapturedOutput output) {
    UUID id = UUID.randomUUID();
    MDC.put("correlationId", "request");
    var work =
        SupportEvents.correlated(
            () -> {
              assertThat(MDC.get("correlationId")).isEqualTo("request");
              SupportEvents.job("report", id, "RUNNING", null);
              SupportEvents.job(
                  "report", id, "FAILED", new IllegalArgumentException("sensitive text"));
            });
    MDC.put("correlationId", "worker");
    try {
      work.run();
      assertThat(MDC.get("correlationId")).isEqualTo("worker");
    } finally {
      MDC.clear();
    }
    SupportEvents.correlated(() -> assertThat(MDC.get("correlationId")).isNull()).run();
    assertThat(output.getAll())
        .contains(id.toString(), "FAILED", "RUNNING", "IllegalArgumentException")
        .doesNotContain("sensitive");
  }
}
