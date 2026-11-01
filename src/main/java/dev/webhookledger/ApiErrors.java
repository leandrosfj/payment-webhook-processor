package dev.webhookledger;

import jakarta.ws.rs.core.*;
import jakarta.ws.rs.ext.*;
import java.util.Map;

@Provider
public class ApiErrors implements ExceptionMapper<Store.Unavailable> {
  public Response toResponse(Store.Unavailable e) {
    return Response.status(503)
        .entity(Map.of("message", "Required storage is unavailable. Try again later."))
        .type(MediaType.APPLICATION_JSON)
        .build();
  }
}
