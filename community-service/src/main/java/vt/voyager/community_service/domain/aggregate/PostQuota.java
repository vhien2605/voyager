package vt.voyager.community_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import vt.voyager.community_service.domain.exception.PostLimitException;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Sổ lượt đăng của một người: 50 bài trong bất kỳ 24 giờ nào, kể cả bài chia sẻ; xoá bài không trả
 * lại lượt, bài bị huỷ vì không vào được chỉ mục thì trả. Nhớ lượt nào mới.
 */
public class PostQuota implements Aggregate<UserId> {
  public static final int MAX = 50;
  public static final Duration WINDOW = Duration.ofHours(24);

  private final UserId owner;
  private final List<Instant> sends;
  private final List<Instant> added = new ArrayList<>();
  private boolean givenBack;

  private PostQuota(UserId owner, List<Instant> sends) {
    this.owner = owner;
    this.sends = new ArrayList<>(sends);
  }

  /** Cho repository đọc lại từ kho. */
  public static PostQuota reconstitute(UserId owner, List<Instant> sends) {
    return new PostQuota(owner, sends);
  }

  /** Lấy một lượt; hết lượt thì báo lúc sớm nhất đăng tiếp được. */
  public void take(Instant now) {
    var counting = sends.stream().map(it -> it.plus(WINDOW)).filter(now::isBefore).sorted().toList();
    if (counting.size() >= MAX) {
      throw new PostLimitException(counting.get(counting.size() - MAX));
    }
    sends.add(now);
    added.add(now);
  }

  /** Bài bị huỷ: lượt của nó không còn tính. */
  public void giveBack() {
    givenBack = true;
  }

  public boolean givenBack() {
    return givenBack;
  }

  @Override
  public UserId id() {
    return owner;
  }

  public List<Instant> added() {
    return List.copyOf(added);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof PostQuota it && owner.equals(it.owner);
  }

  @Override
  public int hashCode() {
    return owner.hashCode();
  }
}
