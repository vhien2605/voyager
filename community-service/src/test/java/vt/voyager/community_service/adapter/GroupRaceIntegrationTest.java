package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** TC-028: thao tác đồng thời trên nhóm, mỗi ca 50 vòng trên PostgreSQL thật. EC-008, EC-009. */
class GroupRaceIntegrationTest extends GroupTestSupport {
  private static final int ROUNDS = 50;

  private static String outcome(HttpResponse<String> response) {
    var body = response.body();
    int at = body.indexOf("\"code\":\"");
    return at < 0
        ? String.valueOf(response.statusCode())
        : response.statusCode() + " " + body.substring(at + 8, body.indexOf('"', at + 8));
  }

  private static List<String> outcomes(List<HttpResponse<String>> answers) {
    return answers.stream().map(GroupRaceIntegrationTest::outcome).toList();
  }

  /** Gọi sau {@code millis}, để hai thứ tự đều có cơ hội xảy ra. */
  private static Callable<HttpResponse<String>> after(
      long millis, Callable<HttpResponse<String>> request) {
    return () -> {
      pause(millis);
      return request.call();
    };
  }

  @Test
  void a_theSameCreationTenTimesMakesOneGroup() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    for (int round = 0; round < ROUNDS; round++) {
      var key = UUID.randomUUID();

      var answers =
          together(
              Collections.<Callable<HttpResponse<String>>>nCopies(
                  10, () -> createGroup(a, key, "n", ids(others))));

      var expected = new ArrayList<>(Collections.nCopies(9, "200"));
      expected.add("201");
      assertThat(outcomes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrderElementsOf(expected);
      assertThat(answers.stream().map(it -> body(it).path("id").asString()).distinct()).hasSize(1);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from conversations where client_request_id = ?",
                  Long.class,
                  key))
          .isEqualTo(1);
      assertThat(lines(body(answers.getFirst()).path("id").asString())).isEqualTo(1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void b_tenMembersAddIntoTheLastFreePlace() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 48);
    var newcomers =
        others.subList(0, 10).stream().map(it -> friendOf(it, "mới")).toList();
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      for (int i = 0; i < 10; i++) {
        var adder = others.get(i);
        var newcomer = newcomers.get(i);
        tasks.add(() -> add(adder, id, newcomer));
      }

      var answers = together(tasks);

      var expected = new ArrayList<>(Collections.nCopies(9, "409 GROUP_FULL"));
      expected.add("200");
      assertThat(outcomes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrderElementsOf(expected);
      assertThat(membersOf(id)).as("vòng " + round).hasSize(50);
      assertThat(lines(id)).isEqualTo(2);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void c_theAdminAndTheNextOneLeaveTogether() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 3);
    var b = others.get(0);
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(() -> leave(a, id), () -> leave(b, id)));

      assertThat(outcomes(answers)).as("vòng " + round).containsExactly("204", "204");
      assertThat(membersOf(id))
          .as("vòng " + round)
          .containsExactlyElementsOf(ids(others.get(1), others.get(2)));
      assertThat(adminsOf(id)).as("vòng " + round).containsExactly(others.get(1).id());
      assertThat(lines(id)).isEqualTo(3);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void d_aMessageOfSomebodyBeingRemovedIsBeforeTheLineOrRefused() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    var b = others.get(0);
    int sent = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);
      long delay = (round % 10) * 3L;

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  after(delay, () -> remove(a, id, b)), () -> post(b, id, "tin của B")));

      assertThat(outcome(answers.get(0))).as("vòng " + round).isEqualTo("204");
      assertThat(outcome(answers.get(1))).as("vòng " + round).isIn("201", "404 NOT_FOUND");
      long line =
          jdbc.queryForObject(
              "select seq from messages where conversation_id = ?::uuid and action = 'REMOVED'",
              Long.class,
              id);
      if (answers.get(1).statusCode() == 201) {
        sent++;
        assertThat(body(answers.get(1)).path("seq").asLong()).isLessThan(line);
      }
      assertThat(count("messages", id)).isEqualTo(answers.get(1).statusCode() == 201 ? 3 : 2);
    }
    System.out.println("(d) tin kịp gửi trước khi bị xoá: " + sent + "/" + ROUNDS);
    assertThat(sent).isBetween(1, ROUNDS - 1);
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void e_theLastOneLeavesWhileAddingSomebody() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    var newcomer = friendOf(a, "mới");
    int kept = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);
      remove(a, id, others.get(0));
      remove(a, id, others.get(1));
      long delay = (round % 10) * 3L;

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  after(delay, () -> leave(a, id)), () -> add(a, id, newcomer)));

      assertThat(outcome(answers.get(0))).as("vòng " + round).isEqualTo("204");
      if (answers.get(1).statusCode() == 200) {
        kept++;
        assertThat(membersOf(id)).as("vòng " + round).containsExactly(newcomer.id());
        assertThat(adminsOf(id)).containsExactly(newcomer.id());
      } else {
        assertThat(outcome(answers.get(1))).as("vòng " + round).isEqualTo("404 NOT_FOUND");
        assertThat(count("conversation_members", id)).isZero();
        assertThat(count("messages", id)).isZero();
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from conversations where id = ?::uuid", Long.class, id))
            .isZero();
      }
    }
    System.out.println("(e) nhóm còn lại: " + kept + "/" + ROUNDS);
    assertThat(kept).isBetween(1, ROUNDS - 1);
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void f_twoPeopleAddTheSamePerson() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    var b = others.get(0);
    var newcomer = friendOf(a, "mới");
    USERS.befriend(b.id(), newcomer.id());
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> add(a, id, newcomer), () -> add(b, id, newcomer)));

      assertThat(outcomes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrder("200", "409 ALREADY_MEMBER");
      assertThat(membersOf(id)).hasSize(4);
      assertThat(lines(id)).isEqualTo(2);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void g_twoTabsRenameFromTheSameVersion() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> rename(a, id, "tab một", 0), () -> rename(a, id, "tab hai", 0)));

      assertThat(outcomes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrder("200", "409 VERSION_CONFLICT");
      var winner = answers.get(0).statusCode() == 200 ? "tab một" : "tab hai";
      assertThat(body(view(a, id)).path("name").asString()).isEqualTo(winner);
      assertThat(body(view(a, id)).path("version").asLong()).isEqualTo(1);
      assertThat(lines(id)).isEqualTo(2);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void h_theNextAdminReadsAndMutesWhileTheAdminLeaves() throws Exception {
    long deadlocks = deadlocks();
    var a = member();
    var others = friendsOf(a, 2);
    var b = others.get(0);
    for (int round = 0; round < ROUNDS; round++) {
      var id = newGroup(a, others);
      long last = body(post(a, id, "tin cuối")).path("seq").asLong();
      long delay = (round % 10) * 2L;

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  after(delay, () -> leave(a, id)),
                  () -> markRead(b, id, last),
                  () -> mute(b, id, true)));

      assertThat(outcomes(answers)).as("vòng " + round).containsExactly("204", "204", "204");
      assertThat(adminsOf(id)).as("vòng " + round).containsExactly(b.id());
      var row =
          jdbc.queryForMap(
              "select read_seq, delivered_seq, muted from conversation_members"
                  + " where conversation_id = ?::uuid and user_id = ?",
              id,
              b.id());
      assertThat((Long) row.get("read_seq")).as("vòng " + round).isGreaterThanOrEqualTo(last);
      assertThat((Long) row.get("delivered_seq")).as("vòng " + round).isGreaterThanOrEqualTo(last);
      assertThat((Boolean) row.get("muted")).as("vòng " + round).isTrue();
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }
}
