package dev.webhookledger;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import java.util.*;

@Path("/api")
@RolesAllowed("operator")
@Produces(MediaType.APPLICATION_JSON)
public class OperatorResource {
  @Inject Store store;
  @Inject OperatorStore queries;
  @Inject SecurityIdentity identity;

  @GET
  @Path("/snapshot")
  public com.fasterxml.jackson.databind.JsonNode snapshot() {
    return queries.snapshot();
  }

  @POST
  @Path("/outbox/{id}/retry")
  public Map<String, Object> retry(@PathParam("id") UUID id) {
    store.retry(id, identity.getPrincipal().getName());
    return Map.of("eventId", id, "scheduled", true);
  }
}
