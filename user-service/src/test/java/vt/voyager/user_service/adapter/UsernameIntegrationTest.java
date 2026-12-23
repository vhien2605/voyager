package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;

/** TC-001, TC-002 của M16: có, đổi và giành @username. */
class UsernameIntegrationTest extends ApiTestSupport {
  private static final String PATH = "/api/users/me/username";
  private static final int ROUNDS = 50;

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;

  private record Member(UUID id, String token) {}

  @Test
  void aNewAccountGetsAGeneratedNameThatIsKept() {
    Member member = member();

    String first = username(member);

    assertThat(first).matches("user_[a-z0-9]{10}");
    assertThat(username(member)).isEqualTo(first);
    assertThat(me(member).body())
        .contains("\"visibility\":\"MEMBERS\"", "\"version\":0", "\"usernameChangeableAt\":null");
  }

  @Test
  void theFirstChangeIsImmediateAndIsRecorded() {
    Member member = member();
    String wanted = unique("An.");

    var response = change(member, "@" + wanted);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(field(response, "username")).isEqualTo(wanted);
    assertThat(username(member)).isEqualTo(wanted);
    assertThat(me(member).body()).containsPattern("\"usernameChangeableAt\":\"20");
    assertThat(activities(member)).containsExactly("USERNAME_CHANGED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"ab", "1abc", "a b", "Admin", "voyager", "ánh_nguyen", "a-b-c", ""})
  void refusesANameThatBreaksTheRules(String wanted) {
    Member member = member();
    String before = username(member);

    var response = change(member, wanted);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"username\"");
    assertThat(username(member)).isEqualTo(before);
    assertThat(activities(member)).isEmpty();
  }

  @Test
  void refusesARequestWithoutAName() {
    assertThat(send("PUT", PATH, member().token(), "{}").statusCode()).isEqualTo(400);
  }

  @Test
  void aNameInUseIsRefusedWhateverTheLetterCase() {
    String name = unique("taken");
    assertThat(change(member(), name).statusCode()).isEqualTo(200);

    var response = change(member(), name.toUpperCase());

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(response.body()).contains("\"code\":\"USERNAME_TAKEN\"");
  }

  @Test
  void aSecondChangeWaitsThirtyDays() {
    Member member = member();
    change(member, unique("one"));
    changedAgo(member, "29 days 23 hours");

    var early = change(member, unique("two"));
    assertThat(early.statusCode()).isEqualTo(409);
    assertThat(early.body()).contains("\"code\":\"USERNAME_COOLDOWN\"", "\"availableAt\":\"20");

    changedAgo(member, "30 days");
    assertThat(change(member, unique("two")).statusCode()).isEqualTo(200);
  }

  @Test
  void askingForTheCurrentNameIsNotAChange() {
    Member member = member();
    String name = unique("same");
    change(member, name);

    var response = change(member, name.toUpperCase());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(field(response, "username")).isEqualTo(name.toUpperCase());
    assertThat(activities(member)).hasSize(1);
  }

  @Test
  void anOldNameIsHeldForItsOwnerThenReleased() {
    Member owner = member();
    String old = unique("held");
    change(owner, old);
    changedAgo(owner, "30 days");
    change(owner, unique("next"));

    assertThat(change(member(), old).body()).contains("USERNAME_TAKEN");

    changedAgo(owner, "30 days");
    assertThat(change(owner, old).statusCode()).as("chủ cũ lấy lại").isEqualTo(200);

    changedAgo(owner, "30 days");
    change(owner, unique("last"));
    jdbc.update("update usernames set held_until = now() where username_key = ?", old);
    assertThat(change(member(), old).statusCode()).as("hết hạn giữ").isEqualTo(200);
  }

  @Test
  void answersNotFoundWhenThereIsNoProfileYet() {
    var stranger = token(UUID.randomUUID(), KEY, List.of("USER"), 300);

    assertThat(send("PUT", PATH, stranger, "{\"username\":\"nobody_yet\"}").statusCode())
        .isEqualTo(404);
  }

  @Test
  void onlyOneOfTwentyGetsTheSameName() throws Exception {
    List<Member> members = IntStream.range(0, 20).mapToObj(i -> member()).toList();
    for (int round = 0; round < ROUNDS; round++) {
      String wanted = unique("race");
      if (round % 2 == 1) {
        // EC-010: tên cũ vừa hết hạn giữ.
        jdbc.update(
            "insert into usernames (username_key, user_id, display, held_until)"
                + " values (?, ?, ?, now())",
            wanted,
            members.getFirst().id(),
            wanted);
      }
      members.forEach(m -> jdbc.update("update users set username_changed_at = null where user_id = ?", m.id()));

      var answers =
          together(members.stream().<Callable<Integer>>map(m -> () -> change(m, wanted).statusCode()).toList());

      assertThat(answers).as("lượt %d", round).filteredOn(s -> s == 200).hasSize(1);
      assertThat(answers).filteredOn(s -> s == 409).hasSize(19);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from usernames where username_key = ? and held_until is null",
                  Integer.class,
                  wanted))
          .isEqualTo(1);
    }
    assertThat(activeNames(members)).isEqualTo(20);
  }

  @Test
  void twoTabsOfOneUserChangeTheNameOnce() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      Member member = member();
      String one = unique("tab");
      String two = unique("tab");

      var answers =
          together(List.of(() -> change(member, one).statusCode(), () -> change(member, two).statusCode()));

      assertThat(answers).containsExactlyInAnyOrder(200, 409);
      assertThat(activeNames(List.of(member))).isEqualTo(1);
      assertThat(activities(member)).hasSize(1);
    }
  }

  @Test
  void swappingNamesNeverDeadlocks() throws Exception {
    Member a = member();
    Member b = member();
    String nameOfA = unique("swap");
    String nameOfB = unique("swap");
    change(a, nameOfA);
    change(b, nameOfB);
    for (int round = 0; round < ROUNDS; round++) {
      changedAgo(a, "31 days");
      changedAgo(b, "31 days");

      var answers =
          together(List.of(() -> change(a, nameOfB).statusCode(), () -> change(b, nameOfA).statusCode()));

      assertThat(answers).as("lượt %d", round).containsExactly(409, 409);
    }
    assertThat(username(a)).isEqualTo(nameOfA);
    assertThat(username(b)).isEqualTo(nameOfB);
  }

  @Test
  void parallelFirstCallsCreateOneName() throws Exception {
    for (int round = 0; round < 10; round++) {
      UUID id = UUID.randomUUID();
      Member member = new Member(id, token(id, KEY, List.of("USER"), 300));

      var names =
          together(IntStream.range(0, 10).<Callable<String>>mapToObj(i -> () -> username(member)).toList());

      assertThat(names).doesNotContainNull();
      assertThat(names.stream().distinct()).hasSize(1);
    }
  }

  private Member member() {
    UUID id = UUID.randomUUID();
    var member = new Member(id, token(id, KEY, List.of("USER"), 300));
    assertThat(me(member).statusCode()).isEqualTo(200);
    return member;
  }

  private HttpResponse<String> me(Member member) {
    return call("GET", "/api/users/me", member.token());
  }

  private String username(Member member) {
    return field(me(member), "username");
  }

  private HttpResponse<String> change(Member member, String username) {
    return send("PUT", PATH, member.token(), "{\"username\":\"" + username + "\"}");
  }

  private static String field(HttpResponse<String> response, String name) {
    var found = Pattern.compile("\"" + name + "\":\"([^\"]*)\"").matcher(response.body());
    return found.find() ? found.group(1) : null;
  }

  private static String unique(String prefix) {
    return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
  }

  private void changedAgo(Member member, String interval) {
    jdbc.update(
        "update users set username_changed_at = now() - cast(? as interval) where user_id = ?",
        interval,
        member.id());
  }

  private long activeNames(List<Member> members) {
    return members.stream()
        .mapToLong(
            m ->
                jdbc.queryForObject(
                    "select count(*) from usernames where user_id = ? and held_until is null",
                    Long.class,
                    m.id()))
        .sum();
  }

  private List<String> activities(Member member) {
    return jdbc.queryForList(
        "select type from activity_entries where user_id = ?", String.class, member.id());
  }

  /** Chạy mọi việc cùng một thời điểm, trả kết quả theo thứ tự. */
  private static <T> List<T> together(List<Callable<T>> tasks) throws Exception {
    var barrier = new CyclicBarrier(tasks.size());
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var running = new ArrayList<java.util.concurrent.Future<T>>();
      for (var task : tasks) {
        running.add(
            pool.submit(
                () -> {
                  barrier.await();
                  return task.call();
                }));
      }
      var results = new ArrayList<T>();
      for (var future : running) {
        results.add(future.get());
      }
      return results;
    }
  }
}
