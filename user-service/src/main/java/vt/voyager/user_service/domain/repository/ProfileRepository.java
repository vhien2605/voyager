package vt.voyager.user_service.domain.repository;

import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.value.EmailChange;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

public interface ProfileRepository extends Repository<Profile> {
  Optional<Profile> findById(UserId userId);

  Optional<String> findEmail(UserId userId);

  Optional<UserId> findUserIdByEmail(String email);

  /**
   * Áp dụng tất cả trong một giao dịch, kể cả khi hai hồ sơ đổi chỗ email cho nhau. Trả false và
   * không đổi gì nếu một hồ sơ không còn giữ email cũ hoặc địa chỉ mới đã có người lấy.
   */
  boolean changeEmails(List<EmailChange> changes);

  /** Không làm gì nếu hồ sơ đã tồn tại, kể cả khi request khác vừa tạo. */
  void createIfAbsent(Profile profile);

  /** Ghi phần sửa được của hồ sơ đã tồn tại, trả hồ sơ với phiên bản mới. */
  Profile update(Profile profile);

  /** Trả false nếu mức đang dùng đã là mức này. Không đổi phiên bản của hồ sơ. */
  boolean changeVisibility(UserId userId, ProfileVisibility visibility);

  /** Công tắc cá nhân hoá bảng tin. Không đổi phiên bản của hồ sơ. */
  void changePersonalized(UserId userId, boolean personalized);

  /** Không hiện lại thẻ mời chọn sở thích. Không đổi phiên bản của hồ sơ. */
  void dismissInvite(UserId userId);
}
