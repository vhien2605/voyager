package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.port.ObjectStoragePort;
import vt.voyager.community_service.domain.value.Upload;

/** TC-018: xin tải file lên. FR-014, T13, T14. */
class UploadRequestIntegrationTest extends AttachmentTestSupport {
  private static final long TEN_MIB = 10L * 1024 * 1024;

  @Autowired ObjectStoragePort storage;

  private long rows(Chat chat) {
    return count("message_attachments", chat.id());
  }

  @Test
  void oneToTenPicturesGetOneLinkEachInTheSameOrder() {
    var chat = chat();
    var before = Instant.now();

    var one = requestUploads(chat.a(), chat.id(), file("IMAGE", "image/png", 1));
    assertThat(one.statusCode()).as(one.body()).isEqualTo(201);

    var sizes = new ArrayList<Long>();
    var files = new String[10];
    for (int i = 0; i < 10; i++) {
      var type = List.of("image/jpeg", "image/png", "image/webp").get(i % 3);
      files[i] = file("IMAGE", type, i == 9 ? TEN_MIB : 100 + i);
    }
    var ten = requestUploads(chat.a(), chat.id(), files);
    assertThat(ten.statusCode()).as(ten.body()).isEqualTo(201);

    var items = body(ten).path("items");
    assertThat(items).hasSize(10);
    var ids = new ArrayList<String>();
    for (int i = 0; i < 10; i++) {
      var item = items.get(i);
      var id = item.path("attachmentId").asString();
      ids.add(id);
      var url = URI.create(item.path("uploadUrl").asString());
      assertThat(url.getPath()).isEqualTo("/voyager-uploads/chat/" + id);
      assertThat(url.getQuery()).contains("X-Amz-Expires=600", "content-length;content-type;host");
      assertThat(Instant.parse(item.path("expiresAt").asString()))
          .isBetween(before.plus(Duration.ofMinutes(10)), Instant.now().plusSeconds(600));
      var row = row(id);
      assertThat(row.get("status")).isEqualTo("UPLOADING");
      assertThat(row.get("owner_id")).isEqualTo(chat.a().id());
      assertThat(row.get("seq")).isNull();
    }
    assertThat(ids).doesNotHaveDuplicates();
    assertThat(rows(chat)).isEqualTo(11);
  }

  @Test
  void everythingOutsideTheBoundariesIsRefusedAndStoresNothing() {
    var chat = chat();
    var good = file("IMAGE", "image/jpeg", 10);
    var eleven = new String[11];
    java.util.Arrays.fill(eleven, good);
    var bad =
        List.of(
            new String[0],
            eleven,
            new String[] {file("IMAGE", "image/jpeg", TEN_MIB + 1)},
            new String[] {file("IMAGE", "image/jpeg", 0)},
            new String[] {file("IMAGE", "image/jpeg", -1)},
            new String[] {file("IMAGE", "image/gif", 10)},
            new String[] {file("IMAGE", "image/svg+xml", 10)},
            new String[] {file("IMAGE", "application/pdf", 10)},
            new String[] {file("VIDEO", "video/mp4", 10), file("VIDEO", "video/mp4", 10)},
            new String[] {good, file("VIDEO", "video/mp4", 10)},
            new String[] {good, file("AUDIO", "image/jpeg", 10)},
            new String[] {good, "null"},
            new String[] {"{\"contentType\":\"image/jpeg\",\"size\":10}"},
            new String[] {"{\"kind\":\"IMAGE\",\"size\":10}"},
            new String[] {"{\"kind\":\"IMAGE\",\"contentType\":\"image/jpeg\"}"});

    for (var files : bad) {
      var response = requestUploads(chat.a(), chat.id(), files);
      var what = String.join(",", files);
      assertThat(response.statusCode()).as(what).isEqualTo(400);
      assertThat(code(response)).as(what).isEqualTo("VALIDATION_FAILED");
      assertThat(body(response).path("field").asString()).as(what).isEqualTo("files");
    }
    var noList = send("POST", BASE + "/" + chat.id() + "/attachments", chat.a().token(), "{}");
    assertThat(noList.statusCode()).isEqualTo(400);
    assertThat(rows(chat)).isZero();
  }

  @Test
  void onlyTheDeclaredTypeAndLengthAreAccepted() {
    var chat = chat();
    var response =
        requestUploads(chat.a(), chat.id(), file("IMAGE", "image/jpeg", PICTURE.length));
    var url = body(response).path("items").get(0).path("uploadUrl").asString();

    assertThat(put(url, "image/png", PICTURE)).isEqualTo(403);
    assertThat(put(url, "image/jpeg", new byte[PICTURE.length + 1])).isEqualTo(403);
    assertThat(put(url, "image/jpeg", new byte[PICTURE.length - 1])).isEqualTo(403);
    assertThat(put(url, "image/jpeg", PICTURE)).isEqualTo(200);
  }

  @Test
  void anExpiredLinkIsRefusedByRustfs() {
    // Giờ ký là giờ thật của máy nên không chờ 10 phút: cùng đường ký, hạn 1 giây.
    var id = UUID.randomUUID();
    var upload = new Upload(id, "chat/" + id, "image/jpeg", PICTURE.length);
    var url = storage.presignUploads(List.of(upload), Duration.ofSeconds(1)).getFirst();

    pause(2500);

    assertThat(put(url.toString(), "image/jpeg", PICTURE)).isEqualTo(403);
    assertThat(storage.hasUpload(upload.objectKey())).isFalse();
  }

  @Test
  void sendingRulesDecideWhoMayAskBeforeRustfsIsAsked() {
    var chat = chat();
    var stranger = member();
    var unknown = UUID.randomUUID().toString();

    assertThat(requestPictures(stranger, chat.id(), 1).statusCode()).isEqualTo(404);
    assertThat(requestPictures(chat.a(), unknown, 1).statusCode()).isEqualTo(404);
    USERS.block(chat.b().id(), chat.a().id());
    redis.delete(messageableKey(chat.a(), chat.b()));
    var refused = requestPictures(chat.a(), chat.id(), 1);
    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(code(refused)).isEqualTo("NOT_MESSAGEABLE");
    USERS.down = true;
    redis.delete(messageableKey(chat.a(), chat.b()));
    var silent = requestPictures(chat.a(), chat.id(), 1);
    assertThat(silent.statusCode()).isEqualTo(503);
    assertThat(rows(chat)).isZero();
  }

  @Test
  void rustfsNotAnsweringIs503AndNothingIsStored() {
    var chat = chat();
    var docker = RUSTFS.getDockerClient();
    docker.pauseContainerCmd(RUSTFS.getContainerId()).exec();
    try {
      var started = System.nanoTime();
      var response = requestPictures(chat.a(), chat.id(), 2);

      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
      assertThat(since(started)).isLessThan(Duration.ofSeconds(10));
      System.out.println("RustFS đứng: trả 503 sau " + since(started).toMillis() + " ms");
      // Người ngoài và người không được gửi vẫn nhận câu trả lời của mình, không phải 503.
      assertThat(requestPictures(member(), chat.id(), 1).statusCode()).isEqualTo(404);
      assertThat(rows(chat)).isZero();
    } finally {
      docker.unpauseContainerCmd(RUSTFS.getContainerId()).exec();
    }
    assertThat(requestPictures(chat.a(), chat.id(), 1).statusCode()).isEqualTo(201);
  }
}
