package dev.webhookledger;

import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.*;
import java.util.Map;

@Path("/health/live")
public class HealthResource {
  @Inject Store store;

  @GET
  @Produces(MediaType.APPLICATION_JSON)
  public Response health() {
    boolean ready = store.healthy();
    return Response.status(ready ? 200 : 503)
        .entity(Map.of("storage", ready ? "ready" : "unavailable"))
        .build();
  }
}
