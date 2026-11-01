package dev.webhookledger;

import static dev.webhookledger.Rules.Decision.*;
import static dev.webhookledger.Rules.Status.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import org.junit.jupiter.api.Test;

class ContractTest {
  @Test
  void authoritativeRevisionsAreExplicit() {
    assertEquals(APPLIED, Rules.decide(PENDING, 0, ACTIVE, 1));
    assertEquals(OBSOLETE, Rules.decide(ACTIVE, 8, PAST_DUE, 7));
    assertEquals(REDUNDANT, Rules.decide(ACTIVE, 8, ACTIVE, 8));
    assertEquals(CONFLICT, Rules.decide(ACTIVE, 8, CANCELED, 8));
    assertEquals(CONFLICT, Rules.decide(CANCELED, 8, ACTIVE, 9));
    assertEquals(APPLIED, Rules.decide(ACTIVE, 8, CANCELED, 9));
    assertThrows(IllegalArgumentException.class, () -> Rules.decide(PENDING, 0, ACTIVE, 0));
  }

  @Test
  void retriesStopInsteadOfSpinningForever() {
    assertEquals(1, Rules.retrySeconds(1));
    assertEquals(5, Rules.retrySeconds(2));
    assertEquals(30, Rules.retrySeconds(3));
    assertEquals(-1, Rules.retrySeconds(4));
    assertThrows(IllegalArgumentException.class, () -> Rules.retrySeconds(0));
  }

  @Test
  void signatureBindsExactBytesAndTimestampWithBoundedReplayWindow() {
    var now = Instant.ofEpochSecond(1793490000L);
    var verifier =
        new Signature(
            "fictional-test-signing-secret-32-characters", Clock.fixed(now, ZoneOffset.UTC));
    byte[] body = "{\"value\":1}".getBytes(StandardCharsets.UTF_8);
    String time = Long.toString(now.getEpochSecond());
    String sig = verifier.sign(body, time);
    assertTrue(verifier.matches(body, time, sig));
    assertFalse(verifier.matches("{\"value\":2}".getBytes(StandardCharsets.UTF_8), time, sig));
    assertFalse(verifier.matches(body, time, "0".repeat(64)));
    for (long delta : new long[] {-300, 300}) {
      var stamp = Long.toString(now.getEpochSecond() + delta);
      assertTrue(verifier.matches(body, stamp, verifier.sign(body, stamp)));
    }
    for (long delta : new long[] {-301, 301}) {
      var stamp = Long.toString(now.getEpochSecond() + delta);
      assertFalse(verifier.matches(body, stamp, verifier.sign(body, stamp)));
    }
    assertFalse(verifier.matches(body, "9999999999999999999999999999", sig));
    assertFalse(verifier.matches(body, null, sig));
    assertFalse(verifier.matches(body, time, null));
  }
}
