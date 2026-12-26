package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** TC-040 phần server: xem lại ảnh đã gửi. FR-025. */
class AttachmentGalleryIntegrationTest extends AttachmentTestSupport {

  private record Entry(long seq, String id) {}

  /** Gửi một tin {@code count} ảnh, trả id theo thứ tự trong tin. */
  private List<String> message(Chat chat, int count) {
    var ids = uploaded(chat.a(), chat.id(), count);
    assertThat(sendFiles(chat.a(), chat.id(), null, ids).statusCode()).isEqualTo(201);
    return ids;
  }

  private void allReady(List<String> ids) {
    var handled = new ArrayList<UUID>();
    for (var id : ids) {
      var event = UUID.randomUUID();
      handled.add(event);
      ready(event, id, UUID.randomUUID());
    }
    awaitHandled(handled.toArray(UUID[]::new));
  }

  private List<Entry> walk(Chat chat, int size, List<Integer> pageSizes) {
    var found = new ArrayList<Entry>();
    String cursor = null;
    do {
      var response =
          gallery(
              chat.b(),
              chat.id(),
              "?size=" + size + (cursor == null ? "" : "&cursor=" + cursor));
      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
      var page = body(response);
      pageSizes.add(page.path("items").size());
      for (var item : page.path("items")) {
        var file = item.path("attachment");
        assertThat(file.path("status").asString()).isEqualTo("READY");
        assertThat(file.path("small").asString()).contains("/480.jpg?e=");
        found.add(new Entry(item.path("seq").asLong(), file.path("id").asString()));
      }
      cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString();
    } while (cursor != null);
    return found;
  }

  @Test
  void theWholeListIsNewestFirstWithoutDoublesOrGaps() {
    var chat = chat();
    var sent = new ArrayList<List<String>>();
    // Cũ nhất là tin 10 ảnh; 23 ảnh mới hơn đẩy nó ngang qua ranh giới trang 30.
    for (int count : new int[] {10, 5, 8}) {
      sent.add(message(chat, count));
    }
    var recalled = message(chat, 2);
    sent.add(message(chat, 10));
    var rest = message(chat, 2);
    sent.forEach(this::allReady);
    allReady(recalled);
    var broken = UUID.randomUUID();
    failed(broken, rest.get(0), "INVALID_FILE");
    awaitHandled(broken);
    assertThat(recall(chat.a(), chat.id(), 4).statusCode()).isEqualTo(204);

    var expected = new ArrayList<Entry>();
    long[] seqs = {1, 2, 3, 5};
    for (int i = sent.size() - 1; i >= 0; i--) {
      for (int position = sent.get(i).size() - 1; position >= 0; position--) {
        expected.add(new Entry(seqs[i], sent.get(i).get(position)));
      }
    }
    assertThat(expected).hasSize(33);
    var pointers = pointers(chat.b(), chat.id());

    var sizes = new ArrayList<Integer>();
    assertThat(walk(chat, 30, sizes)).containsExactlyElementsOf(expected);
    assertThat(sizes).containsExactly(30, 3);
    assertThat(walk(chat, 1, new ArrayList<>())).containsExactlyElementsOf(expected);
    assertThat(walk(chat, 7, new ArrayList<>())).containsExactlyElementsOf(expected);
    var whole = body(gallery(chat.b(), chat.id(), ""));
    assertThat(whole.path("items")).hasSize(30);
    // Xem lại không kéo Đã nhận.
    assertThat(pointers(chat.b(), chat.id())).isEqualTo(pointers);
  }

  @Test
  void exactlyOnePageHasNoNextCursorAndAnEmptyConversationIsAnEmptyList() {
    var chat = chat();
    var empty = body(gallery(chat.a(), chat.id(), ""));
    assertThat(empty.path("items").isArray()).isTrue();
    assertThat(empty.path("items")).isEmpty();
    assertThat(empty.path("nextCursor").isNull()).isTrue();

    allReady(message(chat, 2));

    var page = body(gallery(chat.a(), chat.id(), "?size=2"));
    assertThat(page.path("items")).hasSize(2);
    assertThat(page.path("nextCursor").isNull()).isTrue();
  }

  private static String encoded(String text) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes());
  }

  @Test
  void badSizeOrCursorIs400AndAnOutsiderSeesNothing() {
    var chat = chat();
    for (var query :
        List.of(
            "?size=0",
            "?size=31",
            "?size=-1",
            "?size=x",
            "?cursor=%25%25",
            "?cursor=" + encoded("abc"),
            "?cursor=" + encoded("1"),
            "?cursor=" + encoded("0:1"),
            "?cursor=" + encoded("1:0"),
            "?cursor=" + encoded("01:1"),
            "?cursor=" + encoded("1:1:1"),
            "?cursor=" + encoded("99999999999999999999:1"))) {
      var response = gallery(chat.a(), chat.id(), query);
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(code(response)).as(query).isEqualTo("VALIDATION_FAILED");
    }
    var outsider = member();
    var real = gallery(outsider, chat.id(), "");
    var unknown = gallery(outsider, UUID.randomUUID().toString(), "");
    assertThat(real.statusCode()).isEqualTo(404);
    assertThat(without(real.body())).isEqualTo(without(unknown.body()));
  }

  private String without(String problem) {
    var node = (ObjectNode) json.readTree(problem);
    node.remove("instance");
    return node.toString();
  }
}
