package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.PostPort;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class PostUseCase implements PostPort {
  private final PostAccessUseCase access;
  private final PostViewUseCase views;

  @Override
  public PostView get(UUID me, boolean moderator, UUID postId) {
    var viewer = access.viewer(new UserId(me), moderator);
    return views.of(viewer, List.of(access.requireReadable(viewer, postId))).stream()
        .findFirst()
        .orElseThrow(PostUnavailableException::new);
  }
}
