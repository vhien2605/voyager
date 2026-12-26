package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/** Bảng tin và trang cá nhân: database bài trống lúc bắt đầu, giờ đăng do test đặt. */
abstract class FeedTestSupport extends PostTestSupport {
  static final String FEED = "/api/feed";

  /** Giờ đăng của bài "i giây trước". */
  final Instant start = Instant.now().truncatedTo(ChronoUnit.MICROS);

  @BeforeEach
  void noPosts() {
    jdbc.update("delete from posts");
  }

  record Page(String section, List<UUID> ids, String next, boolean emptyCircle) {}

  UUID written(Member author, PostVisibility visibility, int secondsAgo) {
    return written(author, visibility, secondsAgo, false);
  }

  UUID written(Member author, PostVisibility visibility, int secondsAgo, boolean broken) {
    var post =
        Post.reconstitute(
            new PostId(UUID.randomUUID()),
            new UserId(author.id()),
            UUID.randomUUID(),
            "bài " + visibility,
            visibility,
            null,
            true,
            broken,
            1,
            start.minusSeconds(secondsAgo),
            null,
            ReactionCounts.NONE,
            0,
            0,
            0, true, 1);
    posts.add(post);
    return post.id().value();
  }

  HttpResponse<String> feed(Member me, String cursor, int size) {
    return call(
        "GET", FEED + "?size=" + size + (cursor == null ? "" : "&cursor=" + cursor), me.token());
  }

  HttpResponse<String> ofAuthor(Member me, UUID author, String cursor, int size) {
    return call(
        "GET",
        POSTS + "?authorId=" + author + "&size=" + size
            + (cursor == null ? "" : "&cursor=" + cursor),
        me.token());
  }

  Page page(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    var body = body(response);
    var ids = new ArrayList<UUID>();
    body.path("items").forEach(it -> ids.add(UUID.fromString(it.path("id").asString())));
    var next = body.path("nextCursor");
    return new Page(
        body.path("section").asString(""),
        ids,
        next.isNull() ? null : next.asString(),
        body.path("emptyCircle").asBoolean());
  }

  /** Mọi trang từ {@code cursor} tới hết. */
  List<Page> rest(Member me, String cursor, int size) {
    var pages = new ArrayList<Page>();
    do {
      var page = page(feed(me, cursor, size));
      pages.add(page);
      cursor = page.next();
      assertThat(pages).as("bảng tin phải có điểm dừng").hasSizeLessThan(500);
    } while (cursor != null);
    return pages;
  }

  static List<UUID> ids(List<Page> pages, String section) {
    return pages.stream()
        .filter(it -> it.section().equals(section))
        .flatMap(it -> it.ids().stream())
        .toList();
  }

  List<UUID> allOfAuthor(Member me, UUID author, int size) {
    var ids = new ArrayList<UUID>();
    String cursor = null;
    do {
      var page = page(ofAuthor(me, author, cursor, size));
      ids.addAll(page.ids());
      cursor = page.next();
    } while (cursor != null);
    return ids;
  }
}
