package vt.voyager.user_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.application.dto.PublicProfile;
import vt.voyager.user_service.application.dto.UserCopy;
import vt.voyager.user_service.application.dto.UserSummary;
import vt.voyager.user_service.domain.value.Connection;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;

/** Truy vấn nào nhận {@code viewer} thì chỉ trả người họ được phép tìm thấy. */
public interface PublicProfileQueryPort {
  Optional<PublicProfile> findById(UserId viewer, UserId target);

  /** {@code key} là tên đang dùng, viết thường. */
  Optional<PublicProfile> findByUsername(UserId viewer, String key);

  /**
   * Tên hiển thị chứa {@code text} hoặc username bắt đầu bằng {@code text}, không phân biệt hoa
   * thường và dấu; không có chính {@code viewer}. Username trùng hẳn đứng đầu, rồi theo tên.
   */
  List<PublicProfile> search(UserId viewer, String text, long offset, int limit);

  /** Trong các mã này, những người {@code viewer} tìm thấy được, không theo thứ tự nào. */
  List<PublicProfile> findAll(UserId viewer, Collection<UserId> users);

  /** Người có username trong các mã này, kể cả đang bị khoá. */
  List<UserCopy> copies(Collection<UserId> users);

  /** Như {@link #copies}, theo mã User sau {@code after} nếu có. */
  List<UserCopy> copiesAfter(UserId after, int limit);

  /** Lời mời đang chờ, mới nhất trước; {@code direction} là INCOMING hoặc OUTGOING. */
  List<PublicProfile> requests(UserId viewer, Relationship direction, long offset, int limit);

  long countRequests(UserId viewer, Relationship direction);

  /** Bạn bè, người theo dõi hoặc đang theo dõi của {@code owner}, mới nhất trước. */
  List<PublicProfile> connections(
      UserId viewer, UserId owner, Connection kind, long offset, int limit);

  long countConnections(UserId viewer, UserId owner, Connection kind);

  /** Bỏ người bị khoá; không xét chặn vì không có người xem. */
  List<UserSummary> summaries(Collection<UserId> users);

  /** Có tài khoản này và không bị khoá, kể cả khi hai bên đang chặn nhau. */
  boolean exists(UserId user);

  /** Những người {@code blocker} đang chặn, mới nhất trước. */
  List<PublicProfile> blockedBy(UserId blocker, long offset, int limit);

  long countBlockedBy(UserId blocker);

  /** Chuỗi sau khi bỏ dấu và chữ hoa, đúng như lúc đem tìm. */
  String fold(String text);
}
