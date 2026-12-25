package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Attachment;
import vt.voyager.community_service.domain.aggregate.PostAttachment;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.NewFile;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

class PostAttachmentTest {
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");
  private static final ProcessedFile DONE = new ProcessedFile(UUID.randomUUID(), 4, 3, null);

  private final UserId owner = new UserId(UUID.randomUUID());
  private final FilePlace place = new FilePlace(new PostId(UUID.randomUUID()), null);

  private PostAttachment requested() {
    return PostAttachment.request(
        new AttachmentId(UUID.randomUUID()), owner, AttachmentKind.IMAGE, NOW);
  }

  private PostAttachment attached() {
    var file = requested();
    file.attach(place, owner, 1, NOW);
    return file;
  }

  @Test
  void aRequestedFileBelongsNowhereYet() {
    var file = requested();

    assertThat(file.status()).isEqualTo(AttachmentStatus.UPLOADING);
    assertThat(file.owner()).isEqualTo(owner);
    assertThat(file.objectKey()).isEqualTo("post/" + file.id().value());
    assertThat(file.place()).isNull();
    assertThat(file.position()).isNull();
    assertThat(file).isEqualTo(file).isNotEqualTo(requested());
  }

  /** Cùng mã mà một bên là file của tin, một bên của bài thì vẫn là hai thứ. */
  @Test
  void aChatFileWithTheSameIdIsAnotherThing() {
    var id = new AttachmentId(UUID.randomUUID());
    var ofChat =
        Attachment.request(
            id, new ConversationId(UUID.randomUUID()), owner, AttachmentKind.IMAGE, NOW);

    assertThat((Object) PostAttachment.request(id, owner, AttachmentKind.IMAGE, NOW))
        .isNotEqualTo(ofChat);
  }

  @Test
  void onlyItsOwnerCanAttachItOnceAndWithinTheHour() {
    var file = requested();
    var stranger = new UserId(UUID.randomUUID());

    assertThat(file.sendable(owner, NOW.plus(Duration.ofHours(1)).minusNanos(1000))).isTrue();
    assertThat(file.sendable(owner, NOW.plus(Duration.ofHours(1)))).isFalse();
    assertThat(file.sendable(stranger, NOW)).isFalse();
    assertThatThrownBy(() -> file.attach(place, stranger, 1, NOW))
        .isInstanceOf(InvalidFieldException.class)
        .hasMessageContaining("attachmentIds");
    assertThatThrownBy(() -> file.attach(place, owner, 1, NOW.plus(Duration.ofHours(1))))
        .isInstanceOf(InvalidFieldException.class);
    assertThat(file.status()).isEqualTo(AttachmentStatus.UPLOADING);

    file.attach(place, owner, 2, NOW.plusSeconds(1));

    assertThat(file.status()).isEqualTo(AttachmentStatus.PROCESSING);
    assertThat(file.place()).isEqualTo(place);
    assertThat(file.position()).isEqualTo(2);
    assertThat(file.processingStartedAt()).isEqualTo(NOW.plusSeconds(1));
    assertThatThrownBy(() -> file.attach(place, owner, 1, NOW.plusSeconds(2)))
        .isInstanceOf(InvalidFieldException.class);
  }

  @Test
  void onlyAnAttachedFileChangesItsPosition() {
    var file = attached();

    file.moveTo(3);

    assertThat(file.position()).isEqualTo(3);
    assertThatThrownBy(() -> requested().moveTo(1)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aProcessedFileHasOneOutcomeOnly() {
    assertThat(requested().ready(DONE)).isFalse();
    var ready = attached();
    assertThat(ready.ready(DONE)).isTrue();
    var failed = attached();
    assertThat(failed.fail(AttachmentError.INVALID_FILE)).isTrue();

    for (var file : List.of(ready, failed)) {
      assertThat(file.ready(new ProcessedFile(UUID.randomUUID(), 1, 1, 1))).isFalse();
      assertThat(file.fail(AttachmentError.TOO_LONG)).isFalse();
      assertThat(file.giveUp(NOW.plus(Duration.ofDays(9)))).isFalse();
    }
    assertThat(ready.result()).isEqualTo(DONE);
    assertThat(failed.error()).isEqualTo(AttachmentError.INVALID_FILE);
  }

  @Test
  void itIsGivenUpAfterMoreThanTwentyFourHoursOfProcessing() {
    var file = attached();

    assertThat(file.giveUp(NOW.plus(Duration.ofHours(24)))).isFalse();
    assertThat(file.giveUp(NOW.plus(Duration.ofHours(24)).plusNanos(1000))).isTrue();

    assertThat(file.error()).isEqualTo(AttachmentError.PROCESSING_FAILED);
  }

  @Test
  void aCommentIsAnotherPlaceThanItsPost() {
    var comment = new FilePlace(place.post(), new CommentId(UUID.randomUUID()));

    assertThat(comment).isNotEqualTo(place);
    assertThat(new FilePlace(place.post(), null)).isEqualTo(place);
  }

  @Test
  void aPostMixesPicturesWithOneVideo() {
    var picture = new NewFile("IMAGE", "image/jpeg", 1L);
    var video = new NewFile("VIDEO", "video/mp4", 1L);

    assertThat(NewFile.requireForPost(List.of(picture, video, picture)))
        .containsExactly(AttachmentKind.IMAGE, AttachmentKind.VIDEO, AttachmentKind.IMAGE);
    assertThatThrownBy(() -> NewFile.requireForPost(List.of(video, video)))
        .isInstanceOf(InvalidFieldException.class);
    assertThat(NewFile.requireForPost(java.util.Collections.nCopies(10, picture))).hasSize(10);
    assertThatThrownBy(() -> NewFile.requireForPost(java.util.Collections.nCopies(11, picture)))
        .isInstanceOf(InvalidFieldException.class);
    // Chat giữ luật một loại cho mỗi tin.
    assertThatThrownBy(() -> NewFile.requireAcceptable(List.of(picture, video)))
        .isInstanceOf(InvalidFieldException.class);
  }
}
