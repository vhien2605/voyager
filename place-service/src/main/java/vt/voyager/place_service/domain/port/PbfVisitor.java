package vt.voyager.place_service.domain.port;

import java.util.List;
import java.util.Map;

/**
 * Nhận phần tử OSM khi đọc luồng một file PBF; mặc định bỏ qua. Các hàm {@code wants…} cho phép
 * adapter không giải mã loại phần tử mà lượt đọc không cần.
 */
public interface PbfVisitor {
  default boolean wantsNodes() {
    return true;
  }

  default boolean wantsWays() {
    return true;
  }

  default boolean wantsRelations() {
    return true;
  }

  default void node(long id, double lat, double lon, Map<String, String> tags) {}

  default void way(long id, long[] nodeRefs, Map<String, String> tags) {}

  default void relation(long id, List<Member> members, Map<String, String> tags) {}

  /** Thành viên của relation; {@code type} là {@code node}, {@code way} hoặc {@code relation}. */
  record Member(String type, long ref, String role) {}
}
