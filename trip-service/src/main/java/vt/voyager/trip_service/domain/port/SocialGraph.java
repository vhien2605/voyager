package vt.voyager.trip_service.domain.port;

import java.util.UUID;
import vt.voyager.trip_service.domain.value.Circle;

/** Quan hệ xã hội của user-service. Lỗi ném {@code DependencyUnavailableException} (503). */
public interface SocialGraph {
  Circle circle(UUID user);
}
