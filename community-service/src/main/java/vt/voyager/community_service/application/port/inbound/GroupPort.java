package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.application.dto.CreatedGroup;

public interface GroupPort {
  /**
   * Nhóm mà yêu cầu này đã tạo; rỗng nghĩa là chưa có và mọi người được chọn đều nhắn được. Gọi
   * ngoài giao dịch.
   */
  Optional<UUID> existing(UUID me, UUID clientRequestId, String name, List<UUID> memberIds);

  /** Gọi trong giao dịch, sau {@link #existing}. */
  CreatedGroup create(UUID me, UUID clientRequestId, String name, List<UUID> memberIds);

  /** Gọi trong giao dịch. */
  void rename(UUID me, UUID conversation, String name, long version);

  /** Các phép kiểm trước khi thêm, có hỏi user-service: gọi ngoài giao dịch. */
  void checkAdd(UUID me, UUID conversation, List<UUID> userIds);

  /** Gọi trong giao dịch, sau {@link #checkAdd}. */
  void add(UUID me, UUID conversation, List<UUID> userIds);

  /** Xoá một người, hoặc tự rời khi là chính mình. Gọi trong giao dịch. */
  void remove(UUID me, UUID conversation, UUID user);
}
