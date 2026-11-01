package dev.webhookledger;

import java.time.Instant;
import java.util.UUID;

public record Event(
    UUID eventId,
    UUID customerId,
    UUID subscriptionId,
    long revision,
    Rules.Status state,
    Instant occurredAt) {
  public Event {
    if (eventId == null
        || customerId == null
        || subscriptionId == null
        || state == null
        || occurredAt == null
        || revision < 1
        || revision > 1_000_000_000L) throw new IllegalArgumentException("Invalid event fields");
  }
}
