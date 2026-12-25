package vt.voyager.user_service.domain.aggregate;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.user_service.domain.value.AvatarStatus;
import vt.voyager.user_service.domain.value.UserId;

/** Số thứ tự yêu cầu chỉ tăng: kết quả của yêu cầu cũ không được ghi đè yêu cầu mới. */
public record Avatar(
    UserId userId,
    long requestSeq,
    AvatarStatus status,
    UUID assetId,
    String url512,
    String url128,
    String error)
    implements Aggregate<UserId> {

  public static Avatar none(UserId userId) {
    return new Avatar(userId, 0, AvatarStatus.NONE, null, null, null, null);
  }

  public Avatar requestNew() {
    return new Avatar(
        userId, requestSeq + 1, AvatarStatus.PROCESSING, assetId, url512, url128, null);
  }

  public boolean isLatest(long seq) {
    return seq == requestSeq;
  }

  public Avatar ready(UUID newAsset, String newUrl512, String newUrl128) {
    return new Avatar(
        userId, requestSeq, AvatarStatus.READY, newAsset, newUrl512, newUrl128, null);
  }

  /** Ảnh cũ giữ nguyên. */
  public Avatar failed(String reason) {
    return new Avatar(userId, requestSeq, AvatarStatus.FAILED, assetId, url512, url128, reason);
  }

  /** Asset bị thay khi nhận {@code newAsset}. */
  public Optional<UUID> replacedBy(UUID newAsset) {
    return Optional.ofNullable(assetId).filter(current -> !current.equals(newAsset));
  }

  @Override
  public UserId id() {
    return userId;
  }
}
