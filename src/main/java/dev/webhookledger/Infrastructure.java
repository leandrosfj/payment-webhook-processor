package dev.webhookledger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import java.time.Clock;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class Infrastructure {
  @Produces
  Clock clock() {
    return Clock.systemUTC();
  }

  @Produces
  Signature signature(@ConfigProperty(name = "demo.signing-secret") String secret, Clock clock) {
    return new Signature(secret, clock);
  }

  void validate(
      @jakarta.enterprise.event.Observes io.quarkus.runtime.StartupEvent event,
      Signature signature) {}
}
