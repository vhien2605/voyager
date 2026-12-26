package vt.voyager.community_service.application.port.outbound;

import java.util.Map;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostPosition;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

/** Đọc bài cho màn hình; bài đọc ra ở đây không ghi lại. */
public interface PostQueryPort {
  /** Trong các mã này, những bài người xem thấy được ở danh sách, mới nhất trước. */
  List<Post> findVisible(Viewer viewer, Collection<UUID> ids);

  /**
   * File đang hiện của chính các bài (không gồm file của bình luận hay của Draft), theo mã bài, theo
   * thứ tự hiện.
   */
  Map<UUID, List<AttachmentView>> files(Collection<UUID> postIds);

  /** Các file theo mã, cho Draft của người đăng. */
  Map<UUID, AttachmentView> filesById(Collection<UUID> ids);

  /** Bài có thẻ này (đã bỏ hoa thường và dấu) mà người xem thấy được ở danh sách, mới nhất trước. */
  List<Post> tagged(Viewer viewer, String tag, PostPosition after, int limit);

  /** Người được nhắc theo mã bài hoặc bình luận; nguồn không nhắc ai thì vắng. */
  Map<UUID, List<Mention>> mentions(Collection<UUID> sourceIds);
}
