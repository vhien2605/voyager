package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Attachment;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

class AttachmentTest {
  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");
  private static final ProcessedFile DONE = new ProcessedFile(UUID.randomUUID(), 4, 3, null);

  private final UserId owner = new UserId(UUID.randomUUID());
  private final ConversationId where = new ConversationId(UUID.randomUUID());
  private final MessageId message = new MessageId(where, 5);

  private Attachment requested() {
    return Attachment.request(
        new AttachmentId(UUID.randomUUID()), where, owner, AttachmentKind.IMAGE, NOW);
  }

  private Attachment processing() {
    var file = requested();
    file.sendIn(message, owner, 1, NOW);
    return file;
  }

  @Test
  void aRequestedFileWaitsForItsUpload() {
    var file = requested();

    assertThat(file.status()).isEqualTo(AttachmentStatus.UPLOADING);
    assertThat(file.objectKey()).isEqualTo("chat/" + file.id().value());
    assertThat(file.message()).isNull();
    assertThat(file.result()).isNull();
    assertThat(file).isNotEqualTo(requested());
  }

  @Test
  void onlyItsOwnerCanSendItInItsConversationWithinTheHour() {
    var file = requested();
    var last = NOW.plus(Duration.ofHours(1)).minusNanos(1000);

    assertThat(file.sendable(where, owner, last)).isTrue();
    assertThat(file.sendable(where, owner, NOW.plus(Duration.ofHours(1)))).isFalse();
    assertThat(file.sendable(where, new UserId(UUID.randomUUID()), NOW)).isFalse();
    assertThat(file.sendable(new ConversationId(UUID.randomUUID()), owner, NOW)).isFalse();
  }

  @Test
  void sendingPutsItInTheMessageOnceAndRefusesAnythingElse() {
    var file = requested();
    var elsewhere = new MessageId(new ConversationId(UUID.randomUUID()), 1);

    assertThatThrownBy(() -> file.sendIn(elsewhere, owner, 1, NOW))
        .isInstanceOf(InvalidFieldException.class)
        .hasMessageContaining("attachmentIds");
    assertThatThrownBy(() -> file.sendIn(message, new UserId(UUID.randomUUID()), 1, NOW))
        .isInstanceOf(InvalidFieldException.class);
    assertThatThrownBy(() -> file.sendIn(message, owner, 1, NOW.plus(Duration.ofHours(1))))
        .isInstanceOf(InvalidFieldException.class);
    assertThat(file.status()).isEqualTo(AttachmentStatus.UPLOADING);

    file.sendIn(message, owner, 2, NOW.plusSeconds(1));

    assertThat(file.status()).isEqualTo(AttachmentStatus.PROCESSING);
    assertThat(file.message()).isEqualTo(message);
    assertThat(file.position()).isEqualTo(2);
    assertThat(file.processingStartedAt()).isEqualTo(NOW.plusSeconds(1));
    assertThatThrownBy(() -> file.sendIn(message, owner, 1, NOW.plusSeconds(2)))
        .isInstanceOf(InvalidFieldException.class);
  }

  @Test
  void aFileNotYetSentHasNoOutcome() {
    var file = requested();

    assertThat(file.ready(DONE)).isFalse();
    assertThat(file.fail(AttachmentError.PROCESSING_FAILED)).isFalse();
    assertThat(file.giveUp(NOW.plus(Duration.ofDays(9)))).isFalse();
    assertThat(file.status()).isEqualTo(AttachmentStatus.UPLOADING);
  }

  @Test
  void aProcessedFileHasOneOutcomeOnly() {
    var ready = processing();
    assertThat(ready.ready(DONE)).isTrue();
    var failed = processing();
    assertThat(failed.fail(AttachmentError.PROCESSING_FAILED)).isTrue();

    for (var file : new Attachment[] {ready, failed}) {
      var status = file.status();
      assertThat(file.ready(new ProcessedFile(UUID.randomUUID(), 1, 1, 1))).isFalse();
      assertThat(file.fail(AttachmentError.PROCESSING_FAILED)).isFalse();
      assertThat(file.giveUp(NOW.plus(Duration.ofDays(9)))).isFalse();
      assertThat(file.status()).isEqualTo(status);
    }
    assertThat(ready.status()).isEqualTo(AttachmentStatus.READY);
    assertThat(ready.result()).isEqualTo(DONE);
    assertThat(failed.status()).isEqualTo(AttachmentStatus.FAILED);
    assertThat(failed.error()).isEqualTo(AttachmentError.PROCESSING_FAILED);
  }

  @Test
  void itIsGivenUpAfterMoreThanTwentyFourHoursOfProcessing() {
    var file = processing();

    assertThat(file.giveUp(NOW.plus(Duration.ofHours(24)))).isFalse();
    assertThat(file.giveUp(NOW.plus(Duration.ofHours(24)).plusNanos(1000))).isTrue();

    assertThat(file.status()).isEqualTo(AttachmentStatus.FAILED);
    assertThat(file.error()).isEqualTo(AttachmentError.PROCESSING_FAILED);
  }
}
