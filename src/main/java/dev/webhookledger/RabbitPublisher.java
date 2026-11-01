package dev.webhookledger;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.ConnectionFactory;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class RabbitPublisher {
  @ConfigProperty(name = "rabbitmq-host")
  String host;

  @ConfigProperty(name = "rabbitmq-port")
  int port;

  @ConfigProperty(name = "rabbitmq-username")
  String username;

  @ConfigProperty(name = "rabbitmq-password")
  String password;

  public void publish(UUID id, String route, String payload) throws Exception {
    var factory = new ConnectionFactory();
    factory.setHost(host);
    factory.setPort(port);
    factory.setUsername(username);
    factory.setPassword(password);
    factory.setAutomaticRecoveryEnabled(false);
    factory.setTopologyRecoveryEnabled(false);
    factory.setConnectionTimeout(1500);
    factory.setHandshakeTimeout(1500);
    factory.setShutdownTimeout(500);
    factory.setChannelRpcTimeout(1500);
    try (var c = factory.newConnection("ledger-publisher");
        var ch = c.createChannel()) {
      var returned = new AtomicBoolean();
      ch.addReturnListener(message -> returned.set(true));
      ch.confirmSelect();
      var properties =
          new AMQP.BasicProperties.Builder()
              .messageId(id.toString())
              .contentType("application/json")
              .deliveryMode(2)
              .build();
      ch.basicPublish(
          "ledger.events", route, true, properties, payload.getBytes(StandardCharsets.UTF_8));
      ch.waitForConfirmsOrDie(2000);
      if (returned.get()) throw new IllegalStateException("Unroutable event");
    }
  }
}
