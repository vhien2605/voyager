package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;

/** Sổ lượt đăng của từng người. */
public interface PostQuotaRepository extends Repository<PostQuota> {
  /** Khoá người này tới hết giao dịch rồi đọc. Luôn lấy trước khoá video của người đó. */
  PostQuota lock(UserId author);

  /** Ghi lượt mới của bài {@code post}, hoặc bỏ lượt của bài đó khi đã trả. */
  void save(PostQuota quota, PostId post);

  void removeOld(Instant before);
}
