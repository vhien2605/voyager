package vt.voyager.recommend_service.domain.aggregate;

import java.util.UUID;

/**
 * Bản sao để tìm của một User: tên đã bỏ dấu, username đang dùng và có bị khoá không, hoặc đã
 * không còn. Không có phiên bản: nguồn được đọc khi đang giữ khoá ghi nên bản đọc sau là bản mới.
 */
public final class PersonCopy implements Aggregate<UUID> {
  private final UUID id;
  private final String nameKey;
  private final String username;
  private final boolean locked;
  private final boolean removed;

  private PersonCopy(UUID id, String nameKey, String username, boolean locked, boolean removed) {
    this.id = id;
    this.nameKey = nameKey;
    this.username = username;
    this.locked = locked;
    this.removed = removed;
  }

  public static PersonCopy of(UUID id, String nameKey, String username, boolean locked) {
    return new PersonCopy(id, nameKey, username, locked, false);
  }

  public static PersonCopy removed(UUID id) {
    return new PersonCopy(id, null, null, false, true);
  }

  @Override
  public UUID id() {
    return id;
  }

  public String nameKey() {
    return nameKey;
  }

  public String username() {
    return username;
  }

  public boolean locked() {
    return locked;
  }

  public boolean isRemoved() {
    return removed;
  }
}
