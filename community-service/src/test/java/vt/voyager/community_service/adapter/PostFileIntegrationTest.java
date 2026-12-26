package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-011, TC-014 và phần file của TC-004, TC-006, TC-007. */
class PostFileIntegrationTest extends PostFileTestSupport {
  private static final long TEN_MIB = 10L * 1024 * 1024;

  private void refused(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  private long rowsOfOwner(Member me) {
    return jdbc.queryForObject(
        "select count(*) from post_attachments where owner_id = ?", Long.class, me.id());
  }

  // TC-011: xin link

  @Test
  void theRequestIsCheckedBeforeAnythingIsStored() {
    var a = author();
    var ten = Collections.nCopies(10, picture()).toArray(String[]::new);
    var eleven = Collections.nCopies(11, picture()).toArray(String[]::new);

    refused(requestPostFiles(a), "files");
    refused(requestPostFiles(a, eleven), "files");
    refused(requestPostFiles(a, movie(), movie()), "files");
    refused(requestPostFiles(a, file("IMAGE", "image/jpeg", TEN_MIB + 1)), "files");
    refused(requestPostFiles(a, video(HUNDRED_MIB + 1)), "files");
    refused(requestPostFiles(a, file("IMAGE", "image/gif", 10)), "files");
    refused(requestPostFiles(a, file("VIDEO", "image/jpeg", 10)), "files");
    refused(requestPostFiles(a, picture(), file("IMAGE", "image/jpeg", 0)), "files");
    assertThat(rowsOfOwner(a)).isZero();
    assertThat(useCount(a)).isZero();

    assertThat(requestPostFiles(a, picture()).statusCode()).isEqualTo(201);
    assertThat(requestPostFiles(a, ten).statusCode()).isEqualTo(201);
    assertThat(requestPostFiles(a, file("IMAGE", "image/png", TEN_MIB)).statusCode())
        .isEqualTo(201);
    assertThat(requestPostFiles(a, video(HUNDRED_MIB)).statusCode()).isEqualTo(201);
  }

  @Test
  void aMixGetsALinkPerFileWithItsOwnLifetime() {
    var a = author();
    var files = new ArrayList<>(Collections.nCopies(9, picture()));
    files.add(movie());
    var before = CLOCK.instant();

    var response = requestPostFiles(a, files.toArray(String[]::new));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var items = body(response).path("items");
    assertThat(items.size()).isEqualTo(10);
    for (int i = 0; i < 10; i++) {
      var minutes = i == 9 ? 30 : 10;
      var expiresAt = Instant.parse(items.get(i).path("expiresAt").asString());
      assertThat(Duration.between(before, expiresAt))
          .as("mục " + i)
          .isBetween(Duration.ofMinutes(minutes), Duration.ofMinutes(minutes).plusSeconds(5));
      assertThat(items.get(i).path("uploadUrl").asString())
          .contains("X-Amz-Expires=" + minutes * 60);
      assertThat(fileRow(items.get(i).path("attachmentId").asString()).get("kind"))
          .isEqualTo(i == 9 ? "VIDEO" : "IMAGE");
    }
    assertThat(useCount(a)).isEqualTo(1);
  }

  // TC-011: gắn vào bài

  @Test
  void tenFilesKeepTheOrderTheyWereSentIn() {
    var a = author();
    var files = new ArrayList<>(Collections.nCopies(9, picture()));
    files.add(movie());
    var ids = new ArrayList<>(postFiles(a, true, files.toArray(String[]::new)));
    Collections.reverse(ids);

    var response = publishFiles(a, "", ids);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var post = body(response);
    assertThat(post.path("text").asString()).isEmpty();
    assertThat(post.path("editedAt").isNull()).isTrue();
    assertThat(attachmentIds(post)).isEqualTo(ids);
    for (var item : post.path("attachments")) {
      assertThat(item.path("status").asString()).isEqualTo("PROCESSING");
      for (var link : List.of("small", "medium", "large")) {
        assertThat(item.path(link).isNull()).as(link).isTrue();
      }
    }
    var view = body(viewPost(a, post.path("id").asString()));
    assertThat(attachmentIds(view)).isEqualTo(ids);
    awaitOutbox();
    var asked = new ArrayList<String>();
    media("media.attachment.image.requested")
        .forEach(it -> asked.add(it.path("payload").path("attachmentId").asString()));
    assertThat(asked).containsExactlyInAnyOrderElementsOf(ids.subList(1, 10));
    var movie = media("media.attachment.video.requested").getFirst().path("payload");
    assertThat(movie.path("attachmentId").asString()).isEqualTo(ids.getFirst());
    assertThat(movie.path("ownerId").asString()).isEqualTo(a.id().toString());
    assertThat(movie.path("objectKey").asString()).isNotBlank();
    assertThat(useTime(ids.getFirst(), "sent_at")).isNotNull();
  }

  @Test
  void aBadFileRefusesTheWholePostAndTheGoodOnesStayUsable() {
    var a = author();
    var good = pictures(a, 2);
    var stranger = onePicture(author());
    var used = onePicture(a);
    published(a, "đã dùng", List.of(used));
    var old = onePicture(a);
    aged(old, Duration.ofMinutes(61));
    long posts = postsOf(a);

    for (var bad : List.of(stranger, used, old, UUID.randomUUID().toString())) {
      refused(publishFiles(a, "x", List.of(good.getFirst(), bad)), "attachmentIds");
    }
    refused(publishFiles(a, "x", List.of(good.getFirst(), good.getFirst())), "attachmentIds");
    refused(publishFiles(a, "x", Collections.nCopies(11, good.getFirst())), "attachmentIds");
    refused(publishFiles(a, "", List.of()), "text");

    var notThere = postFiles(a, false, picture()).getFirst();
    var missing = publishFiles(a, "x", List.of(good.getFirst(), notThere));
    assertThat(missing.statusCode()).as(missing.body()).isEqualTo(409);
    assertThat(code(missing)).isEqualTo("UPLOAD_MISSING");
    assertThat(body(missing).path("attachmentIds").size()).isEqualTo(1);
    assertThat(body(missing).path("attachmentIds").get(0).asString()).isEqualTo(notThere);

    assertThat(postsOf(a)).isEqualTo(posts);
    assertThat(fileRow(good.getFirst()).get("status")).isEqualTo("UPLOADING");
    assertThat(publishFiles(a, "x", good).statusCode()).isEqualTo(201);
  }

  @Test
  void nineMorePicturesThanAllowedAreRefusedTogetherWithWhatStays() {
    var a = author();
    var eight = pictures(a, 8);
    var id = published(a, "tám", eight);
    var three = pictures(a, 3);
    var all = new ArrayList<>(eight);
    all.addAll(three);

    refused(editFiles(a, id, 1, "mười một", all), "attachmentIds");
    var two = List.of(oneVideo(a), oneVideo(a));
    refused(publishFiles(a, "hai video", two), "attachmentIds");
    var withVideo = published(a, "một video", List.of(two.getFirst()));
    refused(editFiles(a, withVideo, 1, "x", two), "attachmentIds");

    assertThat(filesOf(id)).isEqualTo(8);
    assertThat(filesOf(withVideo)).isEqualTo(1);
    assertThat(postRow(id).get("version")).isEqualTo(1L);
    assertThat(fileRow(three.getFirst()).get("status")).isEqualTo("UPLOADING");
    assertThat(useTime(two.get(1), "sent_at")).isNull();
    assertThat(editFiles(a, id, 1, "mười", all.subList(0, 10)).statusCode()).isEqualTo(200);
  }

  @Test
  void repeatingAPublishAttachesNothingTwice() {
    var a = author();
    var ids = pictures(a, 2);
    var client = UUID.randomUUID();
    var first = publishFiles(a, client, "x", "PUBLIC", ids);
    var again = publishFiles(a, client, "x", "PUBLIC", ids);

    assertThat(first.statusCode()).isEqualTo(201);
    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(attachmentIds(body(again))).isEqualTo(ids);
    awaitOutbox();
    assertThat(media("media.attachment.image.requested")).hasSize(2);
  }

  // TC-006 (d), (g)

  @Test
  void editingReplacesAddsAndReordersFiles() {
    var a = author();
    var ids = pictures(a, 3);
    var id = published(a, "ba ảnh", ids);
    var assets = ids.stream().map(this::processed).toList();
    var created = body(viewPost(a, id)).path("createdAt").asString();
    var added = onePicture(a);
    var wanted = List.of(ids.get(2), added, ids.get(0));

    var response = editFiles(a, id, 1, "ba ảnh", wanted);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    var post = body(response);
    assertThat(attachmentIds(post)).isEqualTo(wanted);
    assertThat(post.path("editedAt").isNull()).isFalse();
    assertThat(post.path("createdAt").asString()).isEqualTo(created);
    assertThat(post.path("version").asInt()).isEqualTo(2);
    assertThat(fileRow(ids.get(1))).isNull();
    awaitOutbox();
    assertThat(deletions(assets.get(1))).isEqualTo(1);
    assertThat(deletions(assets.get(0))).isZero();
    assertThat(media("media.attachment.image.requested")).hasSize(4);
  }

  @Test
  void onlyTheOrderChangingCountsAsAnEditAndVisibilityAloneDoesNot() {
    var a = author();
    var ids = pictures(a, 2);
    var id = published(a, "hai", ids);

    var same = editFiles(a, id, 1, "hai", ids);
    assertThat(same.statusCode()).as(same.body()).isEqualTo(200);
    assertThat(body(same).path("editedAt").isNull()).isTrue();

    var swapped = editFiles(a, id, 2, "hai", List.of(ids.get(1), ids.get(0)));
    assertThat(swapped.statusCode()).as(swapped.body()).isEqualTo(200);
    assertThat(body(swapped).path("editedAt").isNull()).isFalse();
  }

  @Test
  void anOldVersionChangesNoFile() {
    var a = author();
    var ids = pictures(a, 2);
    var id = published(a, "hai", ids);
    var added = onePicture(a);

    var response = editFiles(a, id, 7, "hai", List.of(added));

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(code(response)).isEqualTo("VERSION_CONFLICT");
    assertThat(filesOf(id)).isEqualTo(2);
    assertThat(fileRow(added).get("status")).isEqualTo("UPLOADING");
  }

  @Test
  void aSharedPostTakesNoFile() {
    var a = author();
    var id = published(a, "lời chia sẻ", List.of());
    jdbc.update("update posts set shared_post_id = gen_random_uuid() where id = ?::uuid", id);
    var picture = onePicture(a);

    refused(editFiles(a, id, 1, "x", List.of(picture)), "attachmentIds");

    assertThat(filesOf(id)).isZero();
  }

  // TC-014

  @Test
  void resultsChangeOnlyTheirFileAndTellOnlyTheAuthor() {
    var a = author();
    var ids = pictures(a, 3);
    var id = published(a, "ba", ids);
    var other = author();

    var readyEvent = UUID.randomUUID();
    var asset = UUID.randomUUID();
    ready(readyEvent, ids.get(0), asset);
    awaitHandled(readyEvent);
    broke(ids.get(1));
    awaitOutbox();

    // Thêm một tín hiệu lúc bài hiện ra (N28).
    await(() -> signals(id).size() == 3);
    for (var signal : signals(id)) {
      assertThat(signal.path("type").asString()).isEqualTo("signal.post.changed");
      var payload = signal.path("payload");
      assertThat(payload.path("commentId").isNull()).isTrue();
      assertThat(payload.path("recipientIds").size()).isEqualTo(1);
      assertThat(payload.path("recipientIds").get(0).asString()).isEqualTo(a.id().toString());
    }

    var mine = body(viewPost(a, id)).path("attachments");
    assertThat(mine.size()).isEqualTo(3);
    assertThat(mine.get(0).path("status").asString()).isEqualTo("READY");
    assertThat(mine.get(0).path("width").asInt()).isEqualTo(2048);
    assertThat(mine.get(0).path("small").asString()).contains("/voyager-chat/" + asset + "/480.jpg?e=");
    assertThat(mine.get(0).path("medium").asString()).contains("/" + asset + "/1080.jpg?e=");
    assertThat(mine.get(0).path("large").asString()).contains("/" + asset + "/2048.jpg?e=");
    assertThat(mine.get(1).path("status").asString()).isEqualTo("FAILED");
    assertThat(mine.get(1).path("error").asString()).isEqualTo("INVALID_FILE");
    assertThat(mine.get(1).path("small").isNull()).isTrue();

    var theirs = viewPost(other, id);
    assertThat(attachmentIds(body(theirs))).containsExactly(ids.get(0), ids.get(2));
    assertThat(theirs.body()).doesNotContain(ids.get(1), "INVALID_FILE");

    // Lặp lại đúng event, rồi một event khác cho file đã có kết cục: không đổi gì.
    ready(readyEvent, ids.get(0), asset);
    var late = UUID.randomUUID();
    failed(late, ids.get(0), "TOO_LONG");
    awaitHandled(late);
    var repeat = UUID.randomUUID();
    ready(repeat, ids.get(0), asset);
    awaitHandled(repeat);
    awaitOutbox();
    assertThat(fileRow(ids.get(0)).get("status")).isEqualTo("READY");
    assertThat(deletions(asset)).isZero();
    assertThat(signals(id)).hasSize(3);
  }

  @Test
  void aVideoShowsItsPosterAndItsFile() {
    var a = author();
    var id = published(a, "phim", List.of(oneVideo(a)));
    var file = attachmentIds(body(viewPost(a, id))).getFirst();
    var asset = processed(file);

    var item = body(viewPost(a, id)).path("attachments").get(0);

    assertThat(item.path("kind").asString()).isEqualTo("VIDEO");
    assertThat(item.path("small").asString()).contains("/" + asset + "/poster.jpg?e=");
    assertThat(item.path("medium").isNull()).isTrue();
    assertThat(item.path("large").asString()).contains("/" + asset + "/720.mp4?e=");
  }

  @Test
  void aResultForAFileThatIsGoneAsksToDeleteTheNewAsset() {
    var a = author();
    var ids = pictures(a, 2);
    var id = published(a, "hai", ids);
    assertThat(editFiles(a, id, 1, "một", List.of(ids.get(1))).statusCode()).isEqualTo(200);
    // Hai tín hiệu của hai lần bài hiện ra (đăng, sửa chữ); kết quả file đã xoá không báo ai.
    awaitOutbox();
    await(() -> signals(id).size() == 2);
    var removed = processed(ids.get(0));
    assertThat(deletePost(a, id).statusCode()).isEqualTo(204);
    var deleted = processed(ids.get(1));
    awaitOutbox();

    assertThat(deletions(removed)).isEqualTo(1);
    assertThat(deletions(deleted)).isEqualTo(1);
    assertThat(signals(id)).hasSize(2);
  }

  /** EC-005. */
  @Test
  void aPostWithoutTextWhoseFilesAllFailIsHiddenFromOthersUntilTextIsAdded() {
    var a = author();
    var other = author();
    var ids = pictures(a, 2);
    var id = published(a, "", ids);
    broke(ids.get(0));
    assertThat(postRow(id).get("broken")).isEqualTo(false);
    assertThat(viewPost(other, id).statusCode()).isEqualTo(200);
    broke(ids.get(1));

    assertThat(postRow(id).get("broken")).isEqualTo(true);
    var hidden = viewPost(other, id);
    assertThat(hidden.statusCode()).isEqualTo(404);
    assertThat(code(hidden)).isEqualTo("POST_UNAVAILABLE");
    assertThat(body(viewPost(a, id)).path("attachments").size()).isEqualTo(2);

    var fixed = editFiles(a, id, 1, "thêm chữ", ids);
    assertThat(fixed.statusCode()).as(fixed.body()).isEqualTo(200);
    var seen = viewPost(other, id);
    assertThat(seen.statusCode()).isEqualTo(200);
    assertThat(body(seen).path("attachments").size()).isZero();
    assertThat(seen.body()).doesNotContain(ids.get(0), ids.get(1));

    // Bỏ chữ lần nữa khi chỉ còn file hỏng: lại là bài hỏng; thêm ảnh mới thì hiện.
    assertThat(editFiles(a, id, 2, "", ids).statusCode()).isEqualTo(200);
    assertThat(viewPost(other, id).statusCode()).isEqualTo(404);
    var more = new ArrayList<>(ids);
    more.add(onePicture(a));
    assertThat(editFiles(a, id, 3, "", more).statusCode()).isEqualTo(200);
    assertThat(viewPost(other, id).statusCode()).isEqualTo(200);
  }

  /** Ảnh, thẻ và người được nhắc đi cùng một bài qua đăng, sửa, xoá. */
  @Test
  void aPictureAHashtagAndAMentionStayRightThroughPublishEditAndDelete() {
    var a = author();
    var friend = author();
    USERS.befriend(a.id(), friend.id());
    var first = "t" + UUID.randomUUID().toString().replace("-", "");
    var second = "t" + UUID.randomUUID().toString().replace("-", "");
    var picture = onePicture(a);
    var request = new LinkedHashMap<String, Object>();
    request.put("clientPostId", UUID.randomUUID());
    request.put("text", "@[1] #" + first);
    request.put("visibility", "PUBLIC");
    request.put("attachmentIds", List.of(picture));
    request.put("mentions", List.of(Map.of("number", 1, "userId", friend.id())));

    var response = send("POST", POSTS, a.token(), json.writeValueAsString(request));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var id = body(response).path("id").asString();
    assertThat(attachmentIds(body(response))).containsExactly(picture);
    assertThat(body(response).path("mentions").size()).isEqualTo(1);
    assertThat(filesOf(id)).isEqualTo(1);
    assertThat(tags(id)).containsExactly(first);
    assertThat(mentioned(id)).containsExactly(friend.id());
    var asset = processed(picture);

    request.remove("clientPostId");
    request.remove("attachmentIds");
    request.put("version", 1);
    request.put("text", "@[1] #" + second);
    request.put("attachmentIds", List.of());
    var edited = send("PUT", POSTS + "/" + id, a.token(), json.writeValueAsString(request));

    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
    assertThat(body(edited).path("attachments").size()).isZero();
    assertThat(body(edited).path("editedAt").isNull()).isFalse();
    assertThat(filesOf(id)).isZero();
    assertThat(fileRow(picture)).isNull();
    assertThat(tags(id)).containsExactly(second);
    assertThat(mentioned(id)).containsExactly(friend.id());
    awaitOutbox();
    assertThat(deletions(asset)).isEqualTo(1);

    assertThat(deletePost(a, id).statusCode()).isEqualTo(204);

    assertThat(postRow(id)).isNull();
    assertThat(filesOf(id)).isZero();
    assertThat(tags(id)).isEmpty();
    assertThat(mentioned(id)).isEmpty();
  }

  private List<String> tags(String post) {
    return jdbc.queryForList(
        "select tag from post_hashtags where post_id = ?::uuid", String.class, post);
  }

  private List<UUID> mentioned(String post) {
    return jdbc.queryForList(
        "select user_id from mentions where post_id = ?::uuid", UUID.class, post);
  }

  /** media-worker trả kết quả theo nơi xin, nên mọi event phải ghi nguồn. */
  @Test
  void everyFileRequestNamesThisServiceAsItsSource() {
    var a = author();
    onePicture(a);
    published(a, "một", pictures(a, 1));
    awaitOutbox();

    var asked = media("media.attachment.image.requested");

    assertThat(asked).hasSize(1);
    assertThat(asked.getFirst().path("source").asString()).isEqualTo("community-service");
  }

  // TC-004, phần file

  @Test
  void nobodyWithoutTheRightLearnsAnythingAboutTheFiles() {
    var a = author();
    var friend = author();
    var stranger = author();
    var blocked = author();
    USERS.befriend(a.id(), friend.id());
    USERS.block(a.id(), blocked.id());
    var ids = pictures(a, 1);
    var client = UUID.randomUUID();
    var id =
        body(publishFiles(a, client, "bạn bè", "FRIENDS", ids)).path("id").asString();
    var asset = processed(ids.getFirst());

    assertThat(viewPost(friend, id).body()).contains(asset.toString());
    for (var other : List.of(stranger, blocked)) {
      var answer = viewPost(other, id);
      assertThat(answer.statusCode()).isEqualTo(404);
      assertThat(answer.body()).doesNotContain(asset.toString(), ids.getFirst());
    }
    assertThat(requestPostFiles(new Member(a.id(), null), picture()).statusCode()).isEqualTo(401);
    assertThat(
            requestPostFiles(new Member(a.id(), serviceToken("ai.tools.read")), picture())
                .statusCode())
        .isEqualTo(403);
  }

  // TC-007, phần file

  @Test
  void deletingAPostRemovesEveryRowAndAsksToDeleteEveryAsset() {
    var a = author();
    var files = new ArrayList<>(Collections.nCopies(3, picture()));
    files.add(movie());
    var ids = postFiles(a, true, files.toArray(String[]::new));
    var id = published(a, "bốn", ids);
    var assets = List.of(processed(ids.get(0)), processed(ids.get(1)), processed(ids.get(3)));

    assertThat(deletePost(a, id).statusCode()).isEqualTo(204);
    awaitOutbox();

    assertThat(filesOf(id)).isZero();
    for (var asset : assets) {
      assertThat(deletions(asset)).isEqualTo(1);
    }
    assertThat(media("media.delete.requested")).hasSize(3);
    // Xoá bài không trả lại lượt video.
    assertThat(useCount(a)).isEqualTo(1);
    assertThat(useTime(ids.get(3), "sent_at")).isNotNull();
  }

  // Dọn hằng giờ

  @Test
  void theHourlyJobDropsUnsentFilesAndFailsStuckOnes() {
    var a = author();
    var other = author();
    var unsent = onePicture(a);
    var fresh = onePicture(a);
    aged(unsent, Duration.ofHours(25));
    aged(fresh, Duration.ofHours(23));
    var ids = pictures(a, 2);
    var id = published(a, "", ids);
    var waiting = published(a, "còn mới", pictures(a, 1));
    aged(ids.get(0), Duration.ofHours(25));
    aged(ids.get(1), Duration.ofHours(25));

    cleanUp();
    cleanUp();
    awaitOutbox();

    assertThat(fileRow(unsent)).isNull();
    assertThat(fileRow(fresh)).isNotNull();
    for (var file : ids) {
      assertThat(fileRow(file).get("status")).isEqualTo("FAILED");
      assertThat(fileRow(file).get("error_code")).isEqualTo("PROCESSING_FAILED");
    }
    assertThat(postRow(id).get("broken")).isEqualTo(true);
    assertThat(viewPost(other, id).statusCode()).isEqualTo(404);
    assertThat(postRow(waiting).get("broken")).isEqualTo(false);
    assertThat(body(viewPost(a, waiting)).path("attachments").get(0).path("status").asString())
        .isEqualTo("PROCESSING");
    // Mỗi bài có sẵn một tín hiệu lúc hiện ra (N28).
    await(() -> signals(id).size() == 2);
    assertThat(signals(id)).hasSize(2);
    assertThat(signals(waiting)).hasSize(1);
    var late = processed(ids.get(0));
    awaitOutbox();
    assertThat(deletions(late)).isEqualTo(1);
  }
}
