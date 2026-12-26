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

  /** {@code followable} theo thứ tự của {@code ids}; trang cá nhân thì không có. */
  record Page(List<UUID> ids, List<Boolean> followable, String next, boolean emptyCircle) {}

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
    var followable = new ArrayList<Boolean>();
    for (var item : body.path("items")) {
      // Bảng tin bọc bài trong "post"; trang cá nhân trả thẳng bài.
      var post = item.has("post") ? item.path("post") : item;
      ids.add(UUID.fromString(post.path("id").asString()));
      if (item.has("followable")) {
        followable.add(item.path("followable").asBoolean());
      }
    }
    var next = body.path("nextCursor");
    return new Page(
        ids,
        followable,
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

  static List<UUID> ids(List<Page> pages) {
    return pages.stream().flatMap(it -> it.ids().stream()).toList();
  }

  /** Luật N1 viết lại cho test: xen kẽ, bắt đầu bằng người quen; hết một bên thì bên kia lấp vào. */
  static List<UUID> mixed(List<UUID> acquaintance, List<UUID> recommended) {
    var all = new ArrayList<UUID>();
    for (int i = 0; i < Math.max(acquaintance.size(), recommended.size()); i++) {
      if (i < acquaintance.size()) {
        all.add(acquaintance.get(i));
      }
      if (i < recommended.size()) {
        all.add(recommended.get(i));
      }
    }
    return all;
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
