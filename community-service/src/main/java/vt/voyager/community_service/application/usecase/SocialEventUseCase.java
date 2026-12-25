package vt.voyager.community_service.application.usecase;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.inbound.SocialEventPort;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class SocialEventUseCase implements SocialEventPort {
  private final MessageablePort messageable;
  private final CirclePort circles;

  // Cả hai việc chỉ xoá cache, nên lặp lại hay sai thứ tự đều vô hại, không cần inbox.

  @Override
  public void relationshipBegan(UUID one, UUID other) {
    circles.forget(new UserId(one));
    circles.forget(new UserId(other));
  }

  @Override
  public void relationshipEnded(UUID one, UUID other) {
    messageable.forget(new UserId(one), new UserId(other));
    relationshipBegan(one, other);
  }
}
