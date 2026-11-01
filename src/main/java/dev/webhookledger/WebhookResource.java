package dev.webhookledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.vertx.core.http.HttpServerRequest;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.*;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Path("/webhooks/demo-pay")
public class WebhookResource {
  @Inject Signature signature;
  @Inject Store store;
  @Inject ObjectMapper json;
  @Inject HttpServerRequest request;
  private static final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

  private static class Bucket {
    long start;
    int count;

    Bucket(long now) {
      start = now;
    }
  }

  private static synchronized void limit(String ip) {
    long now = System.currentTimeMillis();
    buckets.entrySet().removeIf(x -> now - x.getValue().start >= 60000);
    if (!buckets.containsKey(ip) && buckets.size() >= 1000) throw new WebApplicationException(429);
    var b = buckets.computeIfAbsent(ip, x -> new Bucket(now));
    if (++b.count > 300) throw new WebApplicationException(429);
  }

  @POST
  @Produces(MediaType.APPLICATION_JSON)
  public Response receive(
      InputStream input,
      @HeaderParam("X-Event-Timestamp") String timestamp,
      @HeaderParam("X-Event-Signature") String supplied,
      @HeaderParam("Content-Type") String contentType,
      @HeaderParam("Content-Encoding") String encoding)
      throws java.io.IOException {
    limit(request.remoteAddress().hostAddress());
    if (contentType == null
        || !contentType
            .toLowerCase(java.util.Locale.ROOT)
            .matches("application/json(?:;\\s*charset=(?:utf-8|\"utf-8\"))?")
        || encoding != null) throw new WebApplicationException("Use uncompressed UTF-8 JSON", 415);
    byte[] body = input.readNBytes(65537);
    if (body.length > 65536) throw new WebApplicationException("Body is too large", 413);
    if (!signature.matches(body, timestamp, supplied))
      throw new WebApplicationException("Invalid event signature or timestamp", 401);
    Event event;
    try {
      String utf8 =
          java.nio.charset.StandardCharsets.UTF_8
              .newDecoder()
              .decode(java.nio.ByteBuffer.wrap(body))
              .toString();
      event = json.readValue(utf8, Event.class);
      if (event == null) throw new IllegalArgumentException("Event object is required");
    } catch (Exception invalid) {
      throw new WebApplicationException("Invalid event fields", 400);
    }
    boolean created = store.ingest(event, body);
    return Response.status(created ? 202 : 200)
        .entity(Map.of("eventId", event.eventId(), "persisted", true, "duplicate", !created))
        .build();
  }
}
