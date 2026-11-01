package dev.webhookledger;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

@ApplicationScoped
public class Engine {
  @Inject Store store;
  @Inject RabbitPublisher publisher;

  @ConfigProperty(name = "engine.enabled")
  boolean enabled;

  private static final Logger LOG = Logger.getLogger(Engine.class);

  @Scheduled(every = "{engine.interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
  void process() {
    if (enabled)
      try {
        store.processOne();
      } catch (RuntimeException failure) {
        LOG.warn("Inbox processing deferred because storage is unavailable");
      }
  }

  @Scheduled(every = "{engine.interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
  void publish() {
    if (enabled) publishOne();
  }

  public boolean publishOne() {
    Store.Claim claim;
    try {
      claim = store.claim();
    } catch (RuntimeException failure) {
      LOG.warn("Outbox claim deferred because storage is unavailable");
      return false;
    }
    if (claim == null) return false;
    try {
      publisher.publish(claim.id(), claim.route(), claim.payload());
      store.markSent(claim);
      LOG.infof("Publication confirmed for event %s at attempt %d", claim.id(), claim.attempts());
    } catch (Exception failure) {
      try {
        store.markFailed(claim);
      } catch (RuntimeException unavailable) {
        LOG.warn("Publish outcome uncertain; lease will expire");
      }
      LOG.warnf("Publication deferred for event %s at attempt %d", claim.id(), claim.attempts());
    }
    return true;
  }
}
