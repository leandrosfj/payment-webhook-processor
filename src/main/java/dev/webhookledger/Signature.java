package dev.webhookledger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class Signature {
  private final byte[] secret;
  private final Clock clock;

  public Signature(String secret, Clock clock) {
    if (secret == null || secret.length() < 32)
      throw new IllegalArgumentException("Signing secret must have at least 32 characters");
    this.secret = secret.getBytes(StandardCharsets.UTF_8);
    this.clock = clock;
  }

  public String sign(byte[] body, String timestamp) {
    try {
      var mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret, "HmacSHA256"));
      mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
      return HexFormat.of().formatHex(mac.doFinal(body));
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException("HMAC unavailable", e);
    }
  }

  public boolean matches(byte[] body, String timestamp, String signature) {
    if (timestamp == null
        || !timestamp.matches("[0-9]{10}")
        || signature == null
        || !signature.matches("[a-fA-F0-9]{64}")) return false;
    long value = Long.parseLong(timestamp);
    if (Math.abs(clock.instant().getEpochSecond() - value) > 300) return false;
    return MessageDigest.isEqual(
        HexFormat.of().parseHex(sign(body, timestamp)), HexFormat.of().parseHex(signature));
  }

  public static String hash(byte[] body) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
