package vt.voyager.recommend_service.domain.aggregate;

import java.time.Instant;
import vt.voyager.recommend_service.domain.value.FoldedText;
import vt.voyager.recommend_service.domain.value.MessageRef;

/**
 * Bản sao để tìm của một Message: còn (chữ đã bỏ dấu) hoặc đã xoá. Phiên bản của bản đã xoá cao hơn
 * bản còn, nên đã xoá thì không bao giờ quay lại, event tới theo thứ tự nào cũng vậy.
 */
public final class MessageCopy implements Aggregate<MessageRef> {
  private static final long LIVE = 1;
  private static final long REMOVED = 2;

  private final MessageRef id;
  private final Instant sentAt;
  private final FoldedText text;

  private MessageCopy(MessageRef id, Instant sentAt, FoldedText text) {
    this.id = id;
    this.sentAt = sentAt;
    this.text = text;
  }

  /** {@code text} null: tin đã thu hồi hoặc dòng hệ thống. */
  public static MessageCopy of(MessageRef ref, Instant sentAt, String text) {
    return text == null ? removed(ref) : new MessageCopy(ref, sentAt, FoldedText.of(text));
  }

  public static MessageCopy removed(MessageRef ref) {
    return new MessageCopy(ref, null, null);
  }

  @Override
  public MessageRef id() {
    return id;
  }

  public boolean isRemoved() {
    return text == null;
  }

  public long version() {
    return isRemoved() ? REMOVED : LIVE;
  }

  public Instant sentAt() {
    return sentAt;
  }

  public FoldedText text() {
    return text;
  }
}
