package vt.voyager.messaging_service.domain.value;

import java.util.List;
import java.util.stream.Stream;

/**
 * Nội dung của một System line; người làm là người gửi của tin. {@code userIds} là mọi người được
 * nói tới theo thứ tự đã chọn. Không chứa tên người: client tự viết câu.
 */
public record SystemLine(
    SystemAction action, List<UserId> userIds, String name, UserId newAdminId) {
  /** Số người đầu được đưa ra cho client. */
  private static final int SHOWN = 3;

  public static SystemLine created(List<UserId> chosen, String name) {
    return new SystemLine(SystemAction.CREATED, chosen, name, null);
  }

  public static SystemLine added(List<UserId> chosen) {
    return new SystemLine(SystemAction.ADDED, chosen, null, null);
  }

  public static SystemLine removed(UserId who) {
    return new SystemLine(SystemAction.REMOVED, List.of(who), null, null);
  }

  /** {@code newAdmin} null khi người rời không phải Group admin. */
  public static SystemLine left(UserId newAdmin) {
    return new SystemLine(SystemAction.LEFT, List.of(), null, newAdmin);
  }

  public static SystemLine renamed(String name) {
    return new SystemLine(SystemAction.RENAMED, List.of(), name, null);
  }

  public List<UserId> shown() {
    return userIds.stream().limit(SHOWN).toList();
  }

  public int count() {
    return userIds.size();
  }

  /** Những người cần tên để viết được dòng này (chưa kể người làm). */
  public Stream<UserId> people() {
    return Stream.concat(shown().stream(), Stream.ofNullable(newAdminId));
  }
}
