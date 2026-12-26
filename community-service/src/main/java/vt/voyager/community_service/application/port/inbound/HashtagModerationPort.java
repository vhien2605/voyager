package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;

/** Người gọi đã qua kiểm role MODERATOR trở lên. */
public interface HashtagModerationPort {
  /** Trong giao dịch. */
  void hide(UUID moderator, String tag);

  /** Trong giao dịch. */
  void show(UUID moderator, String tag);

  boolean hidden(String tag);
}
