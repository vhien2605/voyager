package vt.voyager.messaging_service.domain.aggregate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vt.voyager.messaging_service.domain.exception.VideoLimitException;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.UserId;

/** Các lượt video của một người, trên mọi cuộc trò chuyện. Nhớ lượt nào mới và lượt nào đã đổi. */
public class VideoQuota implements Aggregate<UserId> {
  public static final int MAX_IN_USE = 20;

  private final UserId owner;
  private final Map<AttachmentId, VideoUse> uses = new LinkedHashMap<>();
  private final Set<AttachmentId> added = new LinkedHashSet<>();
  private final Set<AttachmentId> changed = new LinkedHashSet<>();

  private VideoQuota(UserId owner, List<VideoUse> uses) {
    this.owner = owner;
    uses.forEach(it -> this.uses.put(it.id(), it));
  }

  /** Cho repository đọc lại từ kho. */
  public static VideoQuota reconstitute(UserId owner, List<VideoUse> uses) {
    return new VideoQuota(owner, uses);
  }

  /** Lấy một lượt; hết lượt thì báo lúc sớm nhất có lượt trống. */
  public void ask(AttachmentId video, Instant now) {
    var counting =
        uses.values().stream().map(VideoUse::freeAt).filter(now::isBefore).sorted().toList();
    if (counting.size() >= MAX_IN_USE) {
      throw new VideoLimitException(counting.get(counting.size() - MAX_IN_USE));
    }
    uses.put(video, VideoUse.asked(video, now));
    added.add(video);
  }

  /** Video được gửi: lượt tính lại từ lúc gửi. Lượt đã bị job dọn thì bỏ qua. */
  public void markSent(AttachmentId video, Instant at) {
    var use = uses.get(video);
    if (use != null) {
      use.sent(at);
      changed.add(video);
    }
  }

  @Override
  public UserId id() {
    return owner;
  }

  public List<VideoUse> added() {
    return added.stream().map(uses::get).toList();
  }

  public List<VideoUse> changed() {
    return changed.stream().map(uses::get).toList();
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof VideoQuota it && owner.equals(it.owner);
  }

  @Override
  public int hashCode() {
    return owner.hashCode();
  }
}
