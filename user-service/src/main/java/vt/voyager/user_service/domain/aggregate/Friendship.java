package vt.voyager.user_service.domain.aggregate;

import java.util.UUID;
import vt.voyager.user_service.domain.exception.FriendRequestGoneException;
import vt.voyager.user_service.domain.value.UserId;

/** Quan hệ giữa hai User: lời mời đang chờ, hoặc đã là bạn. */
public record Friendship(UUID requestId, UserId requester, UserId addressee, boolean accepted)
    implements Aggregate<UUID> {

  public static Friendship request(UserId requester, UserId addressee) {
    return new Friendship(UUID.randomUUID(), requester, addressee, false);
  }

  public boolean pending() {
    return !accepted;
  }

  public boolean awaits(UserId user) {
    return pending() && addressee.equals(user);
  }

  /** Chỉ người được mời mới chấp nhận được, và chỉ khi lời mời còn. */
  public Friendship acceptedBy(UserId user) {
    if (!awaits(user)) {
      throw new FriendRequestGoneException();
    }
    return new Friendship(requestId, requester, addressee, true);
  }

  @Override
  public UUID id() {
    return requestId;
  }
}
