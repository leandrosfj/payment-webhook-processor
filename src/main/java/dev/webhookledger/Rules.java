package dev.webhookledger;

public final class Rules {
  public enum Status {
    PENDING,
    ACTIVE,
    PAST_DUE,
    CANCELED
  }

  public enum Decision {
    APPLIED,
    OBSOLETE,
    REDUNDANT,
    CONFLICT
  }

  public static Decision decide(Status current, long revision, Status next, long nextRevision) {
    if (current == null
        || next == null
        || revision < 0
        || nextRevision < 1
        || nextRevision > 1_000_000_000L)
      throw new IllegalArgumentException("Invalid revision or state");
    if (nextRevision < revision) return Decision.OBSOLETE;
    if (nextRevision == revision) return current == next ? Decision.REDUNDANT : Decision.CONFLICT;
    if (current == Status.CANCELED && next != Status.CANCELED) return Decision.CONFLICT;
    return Decision.APPLIED;
  }

  public static int retrySeconds(int attempts) {
    if (attempts < 1) throw new IllegalArgumentException("Attempt starts at one");
    return switch (attempts) {
      case 1 -> 1;
      case 2 -> 5;
      case 3 -> 30;
      default -> -1;
    };
  }
}
