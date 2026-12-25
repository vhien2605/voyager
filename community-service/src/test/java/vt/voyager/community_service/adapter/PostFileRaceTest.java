package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** TC-012, TC-014 và TC-007: ghi song song, 50 lần mỗi ca, xét dòng trong database. */
class PostFileRaceTest extends PostFileTestSupport {
  private static final int ROUNDS = 50;

  @Test
  void threeRequestsInTheChatAndTwoAtPostsLetExactlyOneThrough() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      var a = chat.a();
      sentUses(a, 19);

      var requests = new ArrayList<Callable<HttpResponse<String>>>();
      for (int i = 0; i < 3; i++) {
        requests.add(() -> requestVideo(a, chat.id()));
      }
      for (int i = 0; i < 2; i++) {
        requests.add(() -> requestPostFiles(a, movie()));
      }
      var answers = together(requests);

      assertThat(codes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrder(201, 429, 429, 429, 429);
      assertThat(useCount(a)).as("vòng " + round).isEqualTo(20);
      for (var answer : answers) {
        if (answer.statusCode() == 429) {
          assertThat(retryAt(answer)).isAfter(CLOCK.instant());
        }
      }
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void anUnsentUseComesBackAfterAnHourAndASentOneStaysADay() {
    var a = author();
    sentUses(a, 18);
    var unsent = postFiles(a, false, movie()).getFirst();
    var sent = oneVideo(a);
    CLOCK.advance(Duration.ofMinutes(10));
    published(a, "phim", List.of(sent));
    assertThat(retryAt(requestPostFiles(a, movie())))
        .isEqualTo(useTime(unsent, "requested_at").plus(Duration.ofHours(1)));

    CLOCK.advance(Duration.ofHours(2));
    assertThat(requestPostFiles(a, movie()).statusCode()).isEqualTo(201);
    assertThat(useTime(sent, "sent_at")).isNotNull();
  }

  @Test
  void addingAVideoByEditingMarksItsUseSent() {
    var a = author();
    var id = published(a, "chữ", List.of());
    var movie = oneVideo(a);

    assertThat(editFiles(a, id, 1, "chữ", List.of(movie)).statusCode()).isEqualTo(200);

    assertThat(useTime(movie, "sent_at")).isNotNull();
  }

  /** Bỏ hết chữ đúng lúc ảnh duy nhất hỏng: thứ tự nào thì bài cũng phải là bài hỏng. */
  @Test
  void removingTheTextWhileTheOnlyPictureFailsAlwaysEndsBroken() throws Exception {
    long deadlocks = deadlocks();
    var other = author();
    for (int round = 0; round < ROUNDS; round++) {
      var a = author();
      var file = onePicture(a);
      var id = published(a, "chữ", List.of(file));
      var event = UUID.randomUUID();
      int lag = round % 10;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(lag);
                    return editFiles(a, id, 1, "", List.of(file)).statusCode();
                  },
                  () -> {
                    failed(event, file, "INVALID_FILE");
                    return 0;
                  }));
      awaitHandled(event);

      assertThat(answers.get(0)).as("vòng " + round).isEqualTo(200);
      assertThat(fileRow(file).get("status")).isEqualTo("FAILED");
      assertThat(postRow(id).get("broken")).as("vòng " + round).isEqualTo(true);
      assertThat(viewPost(other, id).statusCode()).as("vòng " + round).isEqualTo(404);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void removingAPictureWhileItsResultArrivesLeavesNoOrphanAsset() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < ROUNDS; round++) {
      var a = author();
      var ids = pictures(a, 2);
      var id = published(a, "hai", ids);
      var event = UUID.randomUUID();
      var asset = UUID.randomUUID();
      int lag = round % 10;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(lag);
                    return editFiles(a, id, 1, "một", List.of(ids.get(1))).statusCode();
                  },
                  () -> {
                    ready(event, ids.get(0), asset);
                    return 0;
                  }));
      awaitHandled(event);
      awaitOutbox();

      assertThat(answers.get(0)).as("vòng " + round).isEqualTo(200);
      assertThat(fileRow(ids.get(0))).isNull();
      assertThat(filesOf(id)).isEqualTo(1);
      await(() -> deletions(asset) == 1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  /** Sửa đúng lúc job cho ảnh quá 24 giờ thành hỏng. */
  @Test
  void editingWhileTheJobGivesUpAlwaysEndsBroken() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < ROUNDS; round++) {
      var a = author();
      var file = onePicture(a);
      var id = published(a, "chữ", List.of(file));
      aged(file, Duration.ofHours(25));
      int lag = round % 10;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(lag);
                    return editFiles(a, id, 1, "", List.of(file)).statusCode();
                  },
                  () -> {
                    cleanUp();
                    return 0;
                  }));
      // Job bỏ qua dòng đang bị người sửa giữ: lần chạy sau làm tiếp.
      cleanUp();

      assertThat(answers.get(0)).as("vòng " + round).isEqualTo(200);
      assertThat(fileRow(file).get("status")).isEqualTo("FAILED");
      assertThat(postRow(id).get("broken")).as("vòng " + round).isEqualTo(true);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void deletingWhileResultsAndEditsArriveLeavesNothingBehind() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < ROUNDS; round++) {
      var a = author();
      var ids = pictures(a, 2);
      var id = published(a, "hai", ids);
      var added = onePicture(a);
      var first = processed(ids.get(0));
      var event = UUID.randomUUID();
      var asset = UUID.randomUUID();
      int lag = round % 10;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(lag);
                    return deletePost(a, id).statusCode();
                  },
                  () -> editFiles(a, id, 1, "sửa", List.of(ids.get(1), added)).statusCode(),
                  () -> {
                    ready(event, ids.get(1), asset);
                    return 0;
                  }));
      awaitHandled(event);
      awaitOutbox();

      assertThat(answers.get(0)).as("vòng " + round).isEqualTo(204);
      assertThat(answers.get(1)).as("vòng " + round).isIn(200, 404);
      assertThat(filesOf(id)).isZero();
      await(() -> deletions(asset) == 1 && deletions(first) == 1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void twoPostsTakingTheSameFileMakeOne() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var a = author();
      var existing = published(a, "bài cũ", List.of());
      var file = onePicture(a);

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> publishFiles(a, "mới", List.of(file)).statusCode(),
                  () -> editFiles(a, existing, 1, "cũ", List.of(file)).statusCode()));

      assertThat(answers).as("vòng " + round).containsOnlyOnce(400);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from post_attachments where owner_id = ?"
                      + " and post_id is not null",
                  Long.class,
                  a.id()))
          .isEqualTo(1);
    }
  }
}
