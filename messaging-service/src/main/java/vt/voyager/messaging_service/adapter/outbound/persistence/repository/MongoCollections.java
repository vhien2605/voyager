package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import org.bson.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.domain.value.MessageId;

/** Tên collection và cách đổi kiểu chung của mọi nơi đọc ghi MongoDB. */
public final class MongoCollections {
  public static final String CONVERSATIONS = "conversations";
  public static final String READ_STATES = "read_states";
  public static final String MESSAGES = "messages";
  public static final String ATTACHMENTS = "attachments";
  public static final String VIDEO_QUOTAS = "video_quotas";
  public static final String OUTBOX = "outbox";
  public static final String INBOX = "inbox";
  public static final String REMOVED_CONVERSATIONS = "removed_conversations";

  private MongoCollections() {}

  /**
   * Đọc nhiều câu trên cùng một snapshot. Giao dịch tự mở thì huỷ thay vì commit: commit không ghi gì
   * vẫn bắt MongoDB ghi một dòng vào oplog và chờ bền. Giao dịch đang có thì để nguyên cho bên mở.
   */
  static <T> T read(TransactionTemplate transaction, Supplier<T> query) {
    return transaction.execute(
        status -> {
          if (status.isNewTransaction()) {
            status.setRollbackOnly();
          }
          return query.get();
        });
  }

  static Date date(Instant instant) {
    return instant == null ? null : Date.from(instant);
  }

  static Instant instant(Document document, String field) {
    var date = document.getDate(field);
    return date == null ? null : date.toInstant();
  }

  static long number(Document document, String field) {
    var value = (Number) document.get(field);
    return value == null ? 0 : value.longValue();
  }

  static Integer integer(Document document, String field) {
    var value = (Number) document.get(field);
    return value == null ? null : value.intValue();
  }

  /** Trường vắng mặt thay cho null. */
  static void putIfPresent(Document document, String field, Object value) {
    if (value != null) {
      document.put(field, value);
    }
  }

  static Criteria message(MessageId id) {
    return Criteria.where("conversationId").is(id.conversation().value()).and("seq").is(id.seq());
  }

  /** Bất kỳ điều kiện nào trong danh sách; danh sách không được rỗng. */
  static Criteria any(List<Criteria> criteria) {
    return new Criteria().orOperator(criteria);
  }
}
