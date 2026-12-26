package vt.voyager.community_service.adapter.outbound.client;

import jakarta.annotation.PreDestroy;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.port.outbound.BackgroundRankingPort;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Tính đề xuất ở nền (ADR-011). Executor không đăng ký làm bean: có thêm một bean Executor thì Spring
 * Boot thôi tự tạo executor chung.
 */
@Slf4j
@Component
public class BackgroundRankingExecutor implements BackgroundRankingPort {
  private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

  /** Người đang có việc chờ hoặc đang chạy. */
  private final Set<UserId> pending = ConcurrentHashMap.newKeySet();

  public BackgroundRankingExecutor() {
    executor.setCorePoolSize(4);
    executor.setMaxPoolSize(4);
    executor.setQueueCapacity(2_000);
    executor.setThreadNamePrefix("feed-ranking-");
    // Mất việc nền chỉ làm lần mở sau phải tính ngay: tắt máy thì bỏ, không chờ.
    executor.initialize();
  }

  @Override
  public void run(UserId user, Runnable work) {
    if (!pending.add(user)) {
      return;
    }
    try {
      executor.execute(
          () -> {
            try {
              work.run();
            } catch (RuntimeException e) {
              // Chỉ loại lỗi: nội dung có thể mang mã người dùng hay từ khoá.
              log.debug("Không tính được đề xuất ở nền: {}", e.getClass().getSimpleName());
            } finally {
              pending.remove(user);
            }
          });
    } catch (TaskRejectedException e) {
      pending.remove(user);
    }
  }

  @PreDestroy
  void stop() {
    executor.shutdown();
  }
}
