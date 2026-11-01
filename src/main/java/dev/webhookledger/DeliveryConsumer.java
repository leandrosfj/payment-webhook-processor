package dev.webhookledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.smallrye.reactive.messaging.annotations.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.concurrent.CompletionStage;
import org.eclipse.microprofile.reactive.messaging.*;

@ApplicationScoped
public class DeliveryConsumer {
  @Inject Store store;
  @Inject ObjectMapper json;

  @Incoming("deliveries")
  @Acknowledgment(Acknowledgment.Strategy.MANUAL)
  @Blocking(ordered = true)
  public CompletionStage<Void> consume(Message<?> message) {
    try {
      if (!(message.getPayload() instanceof io.vertx.core.buffer.Buffer payload))
        throw new IllegalArgumentException("Expected raw message buffer");
      Event event = json.readValue(payload.getBytes(), Event.class);
      store.recordDelivery(event);
      return message.ack();
    } catch (Exception failure) {
      org.jboss.logging.Logger.getLogger(DeliveryConsumer.class)
          .warnf(
              "Delivery rejected before ACK (%s, payload=%s)",
              failure.getClass().getSimpleName(), message.getPayload().getClass().getName());
      return message.nack(new IllegalStateException("Delivery could not be committed"));
    }
  }
}
