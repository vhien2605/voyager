package vt.voyager.community_service.application.usecase;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.inbound.SocialEventPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class SocialEventUseCase implements SocialEventPort {
  private final MessageablePort messageable;

  /** Lặp lại hay sai thứ tự đều vô hại (chỉ xoá cache), nên không cần inbox. */
  @Override
  public void relationshipEnded(UUID one, UUID other) {
    messageable.forget(new UserId(one), new UserId(other));
  }
}
