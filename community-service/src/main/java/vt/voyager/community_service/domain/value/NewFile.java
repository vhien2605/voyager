package vt.voyager.community_service.domain.value;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import vt.voyager.community_service.domain.aggregate.Attachment;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** File người gửi khai trước khi tải lên. */
public record NewFile(String kind, String contentType, Long size) {

  /**
   * Các file của một tin, đúng loại, đúng cỡ; sai một file là cả yêu cầu bị từ chối. Trả loại chung
   * của chúng.
   */
  public static AttachmentKind requireAcceptable(List<NewFile> files) {
    var kinds = requireEach(files);
    if (!AttachmentKind.fitOneMessage(kinds)) {
      throw new InvalidFieldException("files");
    }
    return kinds.getFirst();
  }

  /** Các file của một bài; trả loại của từng file theo thứ tự. */
  public static List<AttachmentKind> requireForPost(List<NewFile> files) {
    var kinds = requireEach(files);
    if (!AttachmentKind.fitOnePost(kinds)) {
      throw new InvalidFieldException("files");
    }
    return kinds;
  }

  private static List<AttachmentKind> requireEach(List<NewFile> files) {
    if (files == null || files.isEmpty() || files.size() > Attachment.MAX_PER_MESSAGE) {
      throw new InvalidFieldException("files");
    }
    var kinds =
        files.stream()
            .map(it -> it == null ? null : it.acceptedKind())
            .filter(Objects::nonNull)
            .toList();
    if (kinds.size() != files.size()) {
      throw new InvalidFieldException("files");
    }
    return kinds;
  }

  private AttachmentKind acceptedKind() {
    return Stream.of(AttachmentKind.values())
        .filter(it -> it.name().equals(kind) && it.accepts(contentType, size))
        .findFirst()
        .orElse(null);
  }
}
