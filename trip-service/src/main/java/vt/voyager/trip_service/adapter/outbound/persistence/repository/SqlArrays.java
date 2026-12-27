package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** Mảng {@code text[]} của PostgreSQL dạng chữ; chỉ dùng cho mã nội bộ (không có dấu phẩy). */
final class SqlArrays {
  private SqlArrays() {}

  static String literal(Collection<?> values) {
    return values.stream().map(Object::toString).sorted().collect(Collectors.joining(",", "{", "}"));
  }

  static List<String> read(Array array) throws SQLException {
    if (array == null) {
      return List.of();
    }
    return List.of((String[]) array.getArray());
  }
}
