package vt.voyager.recommend_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.application.dto.IndexCommand;
import vt.voyager.recommend_service.application.dto.PostChange;
import vt.voyager.recommend_service.application.port.inbound.PostSyncPort;

@Component
@RequiredArgsConstructor
public class PostSyncFacade {
  private final PostSyncPort posts;

  /** {@code retried}: lệnh đã hỏng ít nhất một lần. */
  public record Command(UUID postId, long version, boolean retried) {}

  /** {@code removedVersion} chỉ có ở {@code post.index.changed}. */
  public record Change(UUID postId, Long removedVersion) {}

  public List<Integer> publish(List<Command> commands) {
    return posts.publish(
        commands.stream()
            .map(it -> new IndexCommand(it.postId(), it.version(), it.retried()))
            .toList());
  }

  public void refresh(List<Change> changes) {
    posts.refresh(
        changes.stream().map(it -> new PostChange(it.postId(), it.removedVersion())).toList());
  }

  public void requestReread() {
    posts.requestReread();
  }

  public int reconcile() {
    return posts.reconcile();
  }

  public long purgeDeleted() {
    return posts.purgeDeleted();
  }
}
