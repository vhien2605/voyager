package vt.voyager.recommend_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import vt.voyager.recommend_service.domain.aggregate.PostCopy;
import vt.voyager.recommend_service.domain.value.IndexFailure;

public interface PostCopyRepository extends Repository<PostCopy> {

  /**
   * Ghi và xoá đều bị bỏ qua khi cũ hơn bản đang có; bằng phiên bản thì nhận. {@code searchable}:
   * chỉ trả về khi đã tìm được. Trả các mã không ghi được.
   */
  Map<UUID, IndexFailure> saveAll(Collection<PostCopy> copies, boolean searchable);

  /** Xoá các bản sao không được ghi lại từ lúc {@code began}. */
  void removeWrittenBefore(Instant began);
}
