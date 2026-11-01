package dev.webhookledger;

public final class HealthProbe {
  public static void main(String[] args) {
    try {
      var request =
          java.net.http.HttpRequest.newBuilder(
                  java.net.URI.create("http://localhost:3002/health/live"))
              .timeout(java.time.Duration.ofSeconds(2))
              .GET()
              .build();
      var result =
          java.net.http.HttpClient.newBuilder()
              .connectTimeout(java.time.Duration.ofSeconds(2))
              .build()
              .send(request, java.net.http.HttpResponse.BodyHandlers.discarding());
      System.exit(result.statusCode() == 200 ? 0 : 1);
    } catch (Exception failure) {
      System.exit(1);
    }
  }
}
