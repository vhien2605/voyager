package vt.voyager.community_service.application.port.outbound;

import vt.voyager.community_service.domain.value.UserId;

public interface BackgroundRankingPort {
  /**
   * Làm sau, không giữ người gọi. Mỗi người nhiều nhất một việc đang chờ hoặc đang chạy; đầy hàng
   * thì bỏ việc.
   */
  void run(UserId user, Runnable work);
}
