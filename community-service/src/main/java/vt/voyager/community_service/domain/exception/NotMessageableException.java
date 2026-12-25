package vt.voyager.community_service.domain.exception;

import java.util.List;
import java.util.UUID;

/** Không nói lý do: bị chặn, bị khoá, không phải bạn hay không tồn tại đều như nhau. */
public class NotMessageableException extends RuntimeException {
  private final transient List<UUID> userIds;

  public NotMessageableException() {
    this(List.of());
  }

  /** Khi chọn người cho nhóm: nói đủ những ai, vẫn không nói lý do. */
  public NotMessageableException(List<UUID> userIds) {
    super("Chưa nhắn tin được cho người này");
    this.userIds = userIds;
  }

  public List<UUID> getUserIds() {
    return userIds;
  }
}
