package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.ApiTestSupport;

/**
 * TC-005, TC-006: tìm không phân biệt dấu, chữ hoa, và ký tự đại diện hiểu theo nghĩa đen. TC-007:
 * lọc danh mục theo HOẶC, khu vực và từ khoá theo VÀ, trên seed thật.
 */
class PlaceSearchIntegrationTest extends ApiTestSupport {

  static final UUID PERCENT = UUID.fromString("7e570000-0000-4000-8000-0000000000d1");
  static final UUID UNDERSCORE = UUID.fromString("7e570000-0000-4000-8000-0000000000d2");

  @BeforeEach
  void insertWildcardPlaces() {
    insert(PERCENT, "Cà phê 100%");
    insert(UNDERSCORE, "Quán_Một");
  }

  @AfterEach
  void removeWildcardPlaces() {
    jdbc.update("delete from places where id in (?, ?)", PERCENT, UNDERSCORE);
  }

  @Test
  void accentAndCaseInsensitiveSearchFindsTheOldTown() {
    for (String q : List.of("hoi an", "Hội An", "HỘI AN", "  hội an  ")) {
      String body = search(q);
      List<String> names = JsonPath.read(body, "$.items[*].name");
      assertThat(names).as("q=%s", q).contains("Phố cổ Hội An");
      List<String> ids = JsonPath.read(body, "$.items[*].id");
      for (String id : ids) {
        String key =
            jdbc.queryForObject(
                "select name_key from places where id = ?::uuid", String.class, id);
        assertThat(key).as("q=%s", q).contains("hoi an");
      }
    }
  }

  @Test
  void searchItemsCarryTheListContract() {
    String body = search("hoi an");
    int index = JsonPath.<List<String>>read(body, "$.items[*].name").indexOf("Phố cổ Hội An");
    String item = "$.items[" + index + "]";
    assertThat((String) JsonPath.read(body, item + ".area")).isEqualTo("HOI_AN");
    assertThat(JsonPath.<List<String>>read(body, item + ".categories")).isNotEmpty();
    assertThat((Object) JsonPath.read(body, item + ".thumbnailUrl")).isNull();
    assertThat(JsonPath.<Integer>read(body, "$.page")).isZero();
    assertThat(JsonPath.<Integer>read(body, "$.size")).isEqualTo(20);
  }

  @Test
  void wildcardsAreLiteral() {
    for (String q : List.of("a%", "a_", "\\\\")) {
      assertThat(JsonPath.<Integer>read(search(q), "$.total")).as("q=%s", q).isZero();
    }
    assertThat(JsonPath.<List<String>>read(search("0%"), "$.items[*].name"))
        .containsExactly("Cà phê 100%");
    assertThat(JsonPath.<List<String>>read(search("n_m"), "$.items[*].name"))
        .containsExactly("Quán_Một");
  }

  @Test
  void eitherCategoryOfTheOldTownFindsIt() {
    for (String category : List.of("CULTURE", "ATTRACTION")) {
      assertThat(JsonPath.<List<String>>read(query("category=" + category), "$.items[*].name"))
          .as(category)
          .contains("Phố cổ Hội An");
    }
  }

  @Test
  void severalCategoriesMatchAnyOfThem() {
    String body = query("category=CULTURE&category=BEACH");
    List<List<String>> categories = JsonPath.read(body, "$.items[*].categories");
    assertThat(categories)
        .isNotEmpty()
        .allSatisfy(c -> assertThat(c).containsAnyOf("CULTURE", "BEACH"))
        .anySatisfy(c -> assertThat(c).contains("BEACH"));
    assertThat(JsonPath.<Integer>read(body, "$.total")).isEqualTo(categories.size());
  }

  @Test
  void keywordAreaAndCategoryCombineWithAnd() {
    String body = query("q=hoi%20an&area=HOI_AN&category=CULTURE");
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].name")).contains("Phố cổ Hội An");
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].area")).containsOnly("HOI_AN");
    assertThat(JsonPath.<List<List<String>>>read(body, "$.items[*].categories"))
        .allSatisfy(c -> assertThat(c).contains("CULTURE"));
    // Chưa ai đánh giá thì trường điểm có mặt với null (NFR-006, TC-010).
    assertThat(JsonPath.<List<Object>>read(body, "$.items[*].rating")).isNotEmpty().containsOnlyNulls();
    assertThat(body).doesNotContain("\"score\"");
  }

  private String query(String rawQuery) {
    var response = get("/api/places?size=50&" + rawQuery);
    assertThat(response.statusCode()).as(rawQuery).isEqualTo(200);
    return response.body();
  }

  private String search(String q) {
    var response = get("/api/places?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8));
    assertThat(response.statusCode()).as("q=%s", q).isEqualTo(200);
    return response.body();
  }

  private void insert(UUID id, String name) {
    jdbc.update(
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values (?, ?, 'Mô tả thử', 'DA_NANG', 'Địa chỉ thử', date '2026-12-25')",
        id,
        name);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CAFE')", id);
  }
}
