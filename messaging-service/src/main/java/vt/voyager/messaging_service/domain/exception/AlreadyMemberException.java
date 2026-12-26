package vt.voyager.messaging_service.domain.exception;

import java.util.List;
import java.util.UUID;

public class AlreadyMemberException extends RuntimeException {
  private final transient List<UUID> userIds;

  public AlreadyMemberException(List<UUID> userIds) {
    super("Có người đã ở trong nhóm");
    this.userIds = userIds;
  }

  public List<UUID> getUserIds() {
    return userIds;
  }
}
