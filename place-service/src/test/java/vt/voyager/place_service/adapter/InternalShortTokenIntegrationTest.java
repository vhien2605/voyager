package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** TC-015: token 31 ký tự bị coi là chưa cấu hình, kể cả khi header khớp (ADR-015). */
@TestPropertySource(properties = "voyager.ingest.admin-token=" + InternalShortTokenIntegrationTest.TOKEN)
class InternalShortTokenIntegrationTest extends ApiTestSupport {
  static final String TOKEN = "0123456789012345678901234567890";

  @Test
  void shortTokenDisablesInternalCommandsEvenWhenTheHeaderMatches() {
    assertThat(TOKEN).hasSize(31);
    var response =
        send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/ingest-runs/x"))
                .header("X-Internal-Token", TOKEN)
                .GET()
                .build());
    assertThat(response.statusCode()).isEqualTo(404);
  }
}
