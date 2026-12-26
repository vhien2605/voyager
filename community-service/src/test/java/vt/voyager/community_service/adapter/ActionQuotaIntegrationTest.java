package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.UserId;

/** Các giới hạn theo phút không ảnh hưởng nhau. */
class ActionQuotaIntegrationTest extends ApiTestSupport {

  @Autowired ActionQuotaPort quota;

  @Test
  void eachLimitCountsOnItsOwn() {
    var user = new UserId(UUID.randomUUID());
    var now = Instant.parse("2026-12-25T00:00:00Z");
    var limits = new int[] {30, 60, 60, 120};
    for (var limit : ActionLimit.values()) {
      for (int i = 0; i < limits[limit.ordinal()]; i++) {
        assertThat(quota.take(limit, user, now)).as(limit + " " + i).isEmpty();
      }
      assertThat(quota.take(limit, user, now)).as(limit.name()).contains(now.plusSeconds(60));
      assertThat(quota.take(limit, user, now.plusSeconds(61))).isEmpty();
    }
  }
}
