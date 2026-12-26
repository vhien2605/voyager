package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.EmptyCatalogTestSupport;

/** TC-009: phân trang và thứ tự ổn định, trên DB chỉ có dữ liệu của test. */
class PlacePagingIntegrationTest extends EmptyCatalogTestSupport {

  // Hai Place cùng tên: id nhỏ hơn phải luôn đứng trước.
  static final UUID TWIN_LOW = UUID.fromString("7e570000-0000-4000-8000-000000000e01");
  static final UUID TWIN_HIGH = UUID.fromString("7e570000-0000-4000-8000-000000000e02");

  @BeforeEach
  void onlyTestPlaces() {
    for (int i = 1; i <= 35; i++) {
      insertPlace(UUID.randomUUID(), "Điểm %02d".formatted(i));
    }
    // Chèn id lớn trước để thứ tự chèn không trùng với thứ tự mong đợi.
    insertPlace(TWIN_HIGH, "Trùng tên");
    insertPlace(TWIN_LOW, "Trùng tên");
  }

  @Test
  void pagesSplitTheTotalAndBeyondTheEndIsEmpty() {
    String first = get("/api/places?size=20&page=0");
    String second = get("/api/places?size=20&page=1");
    String beyond = get("/api/places?page=999");

    assertThat(JsonPath.<Integer>read(first, "$.total")).isEqualTo(37);
    assertThat(JsonPath.<List<Object>>read(first, "$.items")).hasSize(20);
    assertThat(JsonPath.<List<Object>>read(second, "$.items")).hasSize(17);
    assertThat(JsonPath.<Integer>read(second, "$.page")).isEqualTo(1);
    assertThat(JsonPath.<List<Object>>read(beyond, "$.items")).isEmpty();
    assertThat(JsonPath.<Integer>read(beyond, "$.total")).isEqualTo(37);
  }

  @Test
  void orderIsByNameThenIdAndRepeatable() {
    List<String> names = new ArrayList<>();
    List<String> ids = new ArrayList<>();
    for (int page = 0; page < 2; page++) {
      String body = get("/api/places?size=20&page=" + page);
      names.addAll(JsonPath.read(body, "$.items[*].name"));
      ids.addAll(JsonPath.read(body, "$.items[*].id"));
    }

    List<String> expected = new ArrayList<>();
    for (int i = 1; i <= 35; i++) {
      expected.add("Điểm %02d".formatted(i));
    }
    expected.add("Trùng tên");
    expected.add("Trùng tên");
    assertThat(names).containsExactlyElementsOf(expected);
    assertThat(ids.subList(35, 37)).containsExactly(TWIN_LOW.toString(), TWIN_HIGH.toString());

    List<String> again = new ArrayList<>();
    for (int page = 0; page < 2; page++) {
      again.addAll(JsonPath.read(get("/api/places?size=20&page=" + page), "$.items[*].id"));
    }
    assertThat(again).isEqualTo(ids);
  }
}
