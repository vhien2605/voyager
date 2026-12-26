package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** TC-015: token trống hoặc ngắn hơn 32 ký tự thì mọi {@code /internal/**} trả 404 (ADR-015). */
class InternalDisabledIntegrationTest extends ApiTestSupport {

  @Test
  void emptyTokenDisablesInternalCommands() {
    assertThat(send("POST", "/internal/ingest-runs").statusCode()).isEqualTo(404);
    assertThat(get("/internal/ingest-runs/x").statusCode()).isEqualTo(404);
    assertThat(get("/internal").statusCode()).isEqualTo(404);
    assertThat(get("/internal/photo-coverage").statusCode()).isEqualTo(404);
    assertThat(get("/api/places").statusCode()).isEqualTo(200);
  }
}
