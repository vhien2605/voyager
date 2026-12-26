package vt.voyager.messaging_service.application.usecase;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.port.inbound.SocialEventPort;
import vt.voyager.messaging_service.domain.port.MessageablePort;
import vt.voyager.messaging_service.domain.value.UserId;

@RequiredArgsConstructor
public class SocialEventUseCase implements SocialEventPort {
  private final MessageablePort messageable;

  // Chỉ xoá cache, nên lặp lại hay sai thứ tự đều vô hại, không cần inbox. Không nhớ lời từ chối
  // nào, nên hai người thành bạn thì không có gì phải quên.
  @Override
  public void relationshipEnded(UUID one, UUID other) {
    messageable.forget(new UserId(one), new UserId(other));
  }
}
