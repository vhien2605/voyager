package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.dto.PostChange;
import vt.voyager.community_service.application.dto.PostEdit;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PostWrite;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Mỗi thao tác hai bước: {@code prepare…} ngoài giao dịch (được gọi mạng), rồi ghi trong giao dịch.
 */
public interface PostWritePort {
  PostWrite prepareCreate(UUID me, boolean moderator, NewPost request);

  /** Trong giao dịch. {@code stored} khi lần gửi song song cùng mã đã lưu trước. */
  PostWrite create(PostWrite write);

  PostEdit prepareEdit(UUID me, boolean moderator, UUID postId, PostChange change);

  /** Trong giao dịch. */
  PostWrite edit(PostEdit edit, long seenVersion);

  void authorizeDelete(UUID me, boolean moderator, UUID postId);

  /** Trong giao dịch. */
  void delete(UUID postId);

  /** Ngoài giao dịch. */
  PostView view(PostWrite write);

  /** Trong giao dịch. Dọn sổ lượt đăng đã quá 24 giờ. */
  void removeOldSends();
}
