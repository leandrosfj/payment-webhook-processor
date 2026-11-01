package dev.webhookledger;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.*;
import jakarta.ws.rs.ext.Provider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Provider
public class SecurityFilter implements ContainerRequestFilter, ContainerResponseFilter {
  @ConfigProperty(name = "demo.public-origin")
  String origin;

  public void filter(ContainerRequestContext r) {
    if (r.getUriInfo().getPath().replaceFirst("^/+", "").startsWith("api/")
        && !r.getMethod().equals("GET")
        && !r.getMethod().equals("HEAD")) {
      if (!origin.equals(r.getHeaderString("Origin")))
        throw new WebApplicationException("Operator origin required", 403);
      var type = r.getMediaType();
      if (type == null || !type.isCompatible(jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE))
        throw new WebApplicationException("Use JSON", 415);
    }
  }

  public void filter(ContainerRequestContext r, ContainerResponseContext s) {
    s.getHeaders().putSingle("Cache-Control", "no-store");
    s.getHeaders().putSingle("X-Content-Type-Options", "nosniff");
    s.getHeaders().putSingle("X-Frame-Options", "DENY");
    s.getHeaders().putSingle("Referrer-Policy", "same-origin");
  }
}
