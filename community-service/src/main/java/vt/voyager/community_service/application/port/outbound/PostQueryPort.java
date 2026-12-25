package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.community_service.application.dto.AttachmentView;

/** Đọc bài cho màn hình. */
public interface PostQueryPort {
  /** File của chính các bài (không gồm file của bình luận), theo mã bài, theo thứ tự hiện. */
  Map<UUID, List<AttachmentView>> files(Collection<UUID> postIds);
}
