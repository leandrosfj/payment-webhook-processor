package dev.webhookledger;

import com.rabbitmq.client.ConnectionFactory;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.util.Map;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

public class Services implements QuarkusTestResourceLifecycleManager {
  static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine");
  static final RabbitMQContainer MQ = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  public Map<String, String> start() {
    PG.start();
    MQ.start();
    try (var c = factory().newConnection();
        var ch = c.createChannel()) {
      ch.exchangeDeclare("ledger.events", "direct", true);
      ch.exchangeDeclare("ledger.dlx", "direct", true);
      ch.queueDeclare(
          "ledger.deliveries",
          true,
          false,
          false,
          Map.of("x-dead-letter-exchange", "ledger.dlx", "x-dead-letter-routing-key", "dead"));
      ch.queueDeclare("ledger.deliveries.dlq", true, false, false, null);
      ch.queueBind("ledger.deliveries", "ledger.events", "subscription");
      ch.queueBind("ledger.deliveries.dlq", "ledger.dlx", "dead");
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    return Map.of(
        "quarkus.datasource.jdbc.url",
        PG.getJdbcUrl(),
        "quarkus.datasource.username",
        PG.getUsername(),
        "quarkus.datasource.password",
        PG.getPassword(),
        "rabbitmq-host",
        MQ.getHost(),
        "rabbitmq-port",
        Integer.toString(MQ.getAmqpPort()),
        "rabbitmq-username",
        MQ.getAdminUsername(),
        "rabbitmq-password",
        MQ.getAdminPassword());
  }

  static ConnectionFactory factory() {
    var f = new ConnectionFactory();
    f.setHost(MQ.getHost());
    f.setPort(MQ.getAmqpPort());
    f.setUsername(MQ.getAdminUsername());
    f.setPassword(MQ.getAdminPassword());
    return f;
  }

  public void stop() {
    MQ.stop();
    PG.stop();
  }
}
