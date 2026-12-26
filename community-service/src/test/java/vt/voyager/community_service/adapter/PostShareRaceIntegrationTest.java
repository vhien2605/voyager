package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-029, TC-007 (b): chia sẻ và xoá song song, 50 lần mỗi ca, xét dòng trong database. */
class PostShareRaceIntegrationTest extends PostShareTestSupport {
  private static final int ROUNDS = 50;

  private List<Member> people(int count) {
    return IntStream.range(0, count).mapToObj(i -> named("Người " + i)).toList();
  }

  /** Đủ 50 lần thì hết lượt đăng. */
  private void freeTheQuota() {
    jdbc.update("delete from post_sends");
  }

  @Test
  void fiftyShareAtOnceThenTwentyDeleteLeaveThirty() throws Exception {
    var a = named("An");
    var sharers = people(50);
    for (int round = 0; round < ROUNDS; round++) {
      var original = stored(a, PostVisibility.PUBLIC);

      var created =
          together(
              sharers.stream()
                  .<Callable<HttpResponse<String>>>map(it -> () -> share(it, original))
                  .toList());

      assertThat(created).as("lần " + round).allMatch(it -> it.statusCode() == 201);
      assertThat(shareCount(original)).as("lần " + round).isEqualTo(50);
      var deletes = new ArrayList<Callable<HttpResponse<String>>>();
      for (int i = 0; i < 20; i++) {
        var me = sharers.get(i);
        var id = id(created.get(i));
        deletes.add(() -> delete(me, id));
      }

      var deleted = together(deletes);

      assertThat(deleted).as("lần " + round).allMatch(it -> it.statusCode() == 204);
      assertThat(shareCount(original)).as("lần " + round).isEqualTo(30);
      assertThat(sharesOf(original)).isEqualTo(30);
      freeTheQuota();
    }
  }

  @Test
  void sharingAndDeletingSharedPostsWhileTheOriginalIsDeletedNeverFails() throws Exception {
    var a = named("An");
    var sharers = people(6);
    for (int round = 0; round < ROUNDS; round++) {
      var original = stored(a, PostVisibility.PUBLIC);
      var first = sharers.getFirst();
      var earlier = shared(first, original);
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      tasks.add(() -> delete(a, original));
      tasks.add(() -> delete(first, earlier));
      sharers.stream().skip(1).forEach(it -> tasks.add(() -> share(it, original)));

      var responses = together(tasks);

      assertThat(responses.get(0).statusCode()).as("lần " + round).isEqualTo(204);
      assertThat(responses.get(1).statusCode()).as("lần " + round).isEqualTo(204);
      for (var response : responses.subList(2, responses.size())) {
        assertThat(response.statusCode()).as("lần " + round).isIn(201, 404);
        if (response.statusCode() == 201) {
          assertThat(body(view(a, id(response))).path("sharedPost").path("available").asBoolean())
              .isFalse();
        }
      }
      assertThat(jdbc.queryForObject("select count(*) from posts where id = ?", Long.class, original))
          .isZero();
      assertThat(sharesOf(original))
          .isEqualTo(responses.stream().filter(it -> it.statusCode() == 201).count());
      freeTheQuota();
    }
  }
}
