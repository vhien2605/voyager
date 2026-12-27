package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;

/** TC-018 bước 1 (NFR-006, C-18): cấu hình test chỉ trỏ tới server giả trên máy này. */
class NoExternalNetworkTest extends ApiTestSupport {
  private static final String INSTANCES = "spring.cloud.discovery.client.simple.instances.";
  private static final List<String> LOCAL = List.of("127.0.0.1", "localhost");

  @Autowired ConfigurableEnvironment environment;

  @Test
  void everyOutboundAddressIsLocal() {
    var keys = new TreeSet<String>();
    for (var source : environment.getPropertySources()) {
      if (source instanceof EnumerablePropertySource<?> names) {
        for (String name : names.getPropertyNames()) {
          if (name.startsWith(INSTANCES) && name.endsWith(".uri")) {
            keys.add(name);
          }
        }
      }
    }
    assertThat(keys)
        .containsExactly(INSTANCES + "place-service[0].uri", INSTANCES + "user-service[0].uri");
    var urls = new ArrayList<String>();
    keys.forEach(key -> urls.add(environment.getProperty(key)));
    urls.add(environment.getProperty("voyager.routing.osrm-url"));
    urls.add(
        environment.getProperty("spring.security.oauth2.client.provider.keycloak.token-uri"));

    assertThat(urls).doesNotContainNull().hasSize(4);
    for (String url : urls) {
      assertThat(URI.create(url).getHost()).as(url).isIn(LOCAL);
    }
    assertThat(environment.getProperty("eureka.client.enabled")).isEqualTo("false");
  }
}
