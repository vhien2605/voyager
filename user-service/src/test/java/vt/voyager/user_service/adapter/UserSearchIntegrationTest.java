package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.net.http.HttpResponse;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** TC-005 và TC-006 của M16. */
class UserSearchIntegrationTest extends ApiTestSupport {
  private static final int MANY = 100_000;
  private static final String PATH = "/api/users/search";

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @MockitoSpyBean NamedParameterJdbcTemplate named;

  private String token;

  @BeforeEach
  void people() {
    jdbc.execute("truncate users cascade");
    UUID me = UUID.randomUUID();
    token = token(me, KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", token);
    jdbc.update("update users set display_name = 'Anh Tôi' where user_id = ?", me);
    person("Nguyễn Ánh", "nguyen.anh", false);
    person("Đỗ Anh", "do_anh", false);
    person("100% Vui", "vui", false);
    person("Bình", "anh", false);
    person("Anh Bị Khoá", "anh.khoa", true);
  }

  /** Các lớp test khác dùng chung database, không để lại trăm nghìn dòng. */
  @AfterEach
  void leaveNothing() {
    jdbc.execute("truncate users cascade");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "anh        | Bình, Đỗ Anh, Nguyễn Ánh",
        "ANH        | Bình, Đỗ Anh, Nguyễn Ánh",
        "'  @anh '  | Bình, Đỗ Anh, Nguyễn Ánh",
        "ánh        | Bình, Đỗ Anh, Nguyễn Ánh",
        "do         | Đỗ Anh",
        "đỗ         | Đỗ Anh",
        "yen an     | Nguyễn Ánh",
        "@nguyen.   | Nguyễn Ánh",
        "@DO_ANH    | Đỗ Anh",
        "0%         | 100% Vui",
        "o_a        | ''",
        "_anh       | ''",
        "khong co   | ''",
      })
  void findsPeopleByNameOrUsernamePrefix(String query, String names) {
    assertThat(names(search(query))).containsExactlyElementsOf(split(names));
  }

  @Test
  void aNameTypedWithCombiningMarksIsTheSameName() {
    String decomposed = Normalizer.normalize("Nguyễn Ánh", Normalizer.Form.NFD);

    assertThat(names(search(decomposed))).containsExactly("Nguyễn Ánh");
  }

  @Test
  void nobodyIsFoundByEmail() {
    assertThat(names(search("nguyen.anh@example.test"))).isEmpty();
    assertThat(names(search("example.test"))).isEmpty();
  }

  @Test
  void anOldUsernameFindsNobody() {
    jdbc.update(
        "update usernames set held_until = now() + interval '1 day' where username_key = 'vui'");
    jdbc.update(
        "insert into usernames (username_key, user_id, display)"
            + " select 'moi', user_id, 'moi' from usernames where username_key = 'vui'");

    assertThat(names(search("@vui"))).containsExactly("100% Vui"); // khớp tên hiển thị
    jdbc.update("update users set display_name = 'Khác' where display_name = '100% Vui'");
    assertThat(names(search("@vui"))).isEmpty();
    assertThat(names(search("@moi"))).containsExactly("Khác");
  }

  @Test
  void anAnswerCarriesOnlyTheSummary() {
    JsonNode found = json.readTree(search("nguyen anh").body()).get("items").get(0);

    assertThat(found.propertyNames())
        .containsExactlyInAnyOrder("userId", "username", "displayName", "avatar", "relationship");
    assertThat(found.get("username").asString()).isEqualTo("nguyen.anh");
    assertThat(found.get("relationship").asString()).isEqualTo("NONE");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{}",
        "{\"q\":\"\"}",
        "{\"q\":\"a\"}",
        "{\"q\":\"%\"}",
        "{\"q\":\" a \"}",
        "{\"q\":\"@a\"}",
        "{\"q\":\"anh\",\"size\":0}",
        "{\"q\":\"anh\",\"size\":21}",
        "{\"q\":\"anh\",\"page\":-1}",
        "{\"q\":\"anh\",\"page\":\"x\"}"
      })
  void refusesABadRequest(String body) {
    assertThat(send("POST", PATH, token, body).statusCode()).isEqualTo(400);
  }

  /** B-5: độ dài tối thiểu tính trên chuỗi thật sự đem tìm, sau khi bỏ dấu. */
  @ParameterizedTest
  @ValueSource(strings = {"\u0301\u0301", "@\u0300\u0301\u0302", "a\u0301", "a \u0301"})
  void refusesTextThatFoldsToAlmostNothing(String query) {
    var response = search(query);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"q\"");
  }

  @Test
  void aVisitorMustSignIn() {
    assertThat(send("POST", PATH, "khong-phai-token", "{\"q\":\"anh\"}").statusCode())
        .isEqualTo(401);
  }

  @Test
  void pagesNeitherRepeatNorSkipAnyone() {
    for (int i = 0; i < 25; i++) {
      person("Trùng Tên", "trung" + i, false);
    }

    var seen = new ArrayList<String>();
    for (int page = 0; page < 3; page++) {
      JsonNode answer = read("{\"q\":\"trung ten\",\"size\":10,\"page\":" + page + "}");
      answer.get("items").forEach(item -> seen.add(item.get("username").asString()));
      assertThat(answer.get("hasNext").asBoolean()).isEqualTo(page < 2);
    }

    assertThat(seen).hasSize(25).doesNotHaveDuplicates();
    assertThat(read("{\"q\":\"trung ten\",\"page\":2147483647}").get("items")).isEmpty();
  }

  /** Dữ liệu sinh ngẫu nhiên: họ tên phổ biến, thêm một phần rất hiếm. */
  @Test
  void staysFastWithAHundredThousandPeople() {
    jdbc.update(
        """
        insert into users (user_id, email, display_name, language, currency)
        select gen_random_uuid(), 'nhieu' || n || '@example.test',
               (array['Nguyễn','Trần','Lê','Phạm','Hoàng','Đỗ','Vũ','Bùi'])[1 + floor(random() * 8)]
               || ' ' || (array['Văn','Thị','Minh','Ngọc','Đức'])[1 + floor(random() * 5)]
               || ' ' || (array['An','Bình','Chi','Dũng','Hà','Lan','Tâm'])[1 + floor(random() * 7)]
               || case when n % 1000 = 0 then ' Xuyến' else '' end, 'vi', 'VND'
        from generate_series(1, ?) n""",
        MANY);
    jdbc.update(
        """
        insert into usernames (username_key, user_id, display)
        select 'gia_' || n, user_id, 'gia_' || n from
          (select user_id, row_number() over () n from users where email like 'nhieu%') x""");
    jdbc.execute("vacuum analyze users");
    jdbc.execute("vacuum analyze usernames");

    var words =
        List.of(
            "nguyen", "an", "tran van", "bình", "le", "xuyen", "do", "chi", "hoàng ngọc", "ha",
            "@gia_1", "@gia_99999", "@gi", "pham duc tam", "vu", "khong co ai", "minh", "lan",
            "bui thi", "zz");
    var times = new ArrayList<Long>();
    var report = new StringBuilder();
    for (String word : words) {
      long slowest = 0;
      for (int i = 0; i < 5; i++) {
        long start = System.nanoTime();
        assertThat(search(word).statusCode()).isEqualTo(200);
        long ms = (System.nanoTime() - start) / 1_000_000;
        times.add(ms);
        slowest = Math.max(slowest, ms);
      }
      report.append(word).append('=').append(slowest).append("ms ");
    }
    Collections.sort(times);
    long p95 = times.get(times.size() * 95 / 100);
    System.out.println("TC-006 " + MANY + " hồ sơ, p95=" + p95 + "ms; chậm nhất: " + report);

    assertThat(p95).isLessThanOrEqualTo(1000);
    assertThat(planOfTheRealSearch("xuyen")).contains("users_name_key");
    assertThat(planOfTheRealSearch("@gia_9999")).contains("usernames_active_prefix");
  }

  /** Lấy đúng câu lệnh và tham số mà API vừa chạy, rồi hỏi kế hoạch của chính nó. */
  @SuppressWarnings("unchecked")
  private String planOfTheRealSearch(String word) {
    clearInvocations(named);
    assertThat(search(word).statusCode()).isEqualTo(200);
    ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
    ArgumentCaptor<Map<String, ?>> values = ArgumentCaptor.forClass(Map.class);
    // Câu đọc người đang chặn nhau, rồi câu tìm; captor giữ câu sau cùng.
    verify(named, times(2)).query(sql.capture(), values.capture(), any(RowMapper.class));
    assertThat(sql.getValue()).contains("user_blocks", "friendships", "fold_text");
    String plan =
        String.join(
            "\n",
            named.queryForList("explain " + sql.getValue(), values.getValue(), String.class));
    System.out.println("TC-006 kế hoạch cho " + word + ":\n" + plan);
    return plan;
  }

  private void person(String name, String username, boolean locked) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into users (user_id, email, display_name, language, currency, locked)"
            + " values (?, ?, ?, 'vi', 'VND', ?)",
        id, username + "@example.test", name, locked);
    jdbc.update(
        "insert into usernames (username_key, user_id, display) values (?, ?, ?)",
        username, id, username);
  }

  private HttpResponse<String> search(String query) {
    return send("POST", PATH, token, json.writeValueAsString(Map.of("q", query)));
  }

  private JsonNode read(String body) {
    return json.readTree(send("POST", PATH, token, body).body());
  }

  private List<String> names(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(200);
    return StreamSupport.stream(
            json.readTree(response.body()).get("items").spliterator(), false)
        .map(item -> item.get("displayName").asString())
        .toList();
  }

  private static List<String> split(String names) {
    return names.isEmpty() ? List.of() : List.of(names.split(", "));
  }
}
