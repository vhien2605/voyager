package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.ConversationView;
import vt.voyager.community_service.application.port.inbound.ConversationPort;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotMessageableException;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Member;
import vt.voyager.community_service.domain.value.Messageable;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class ConversationUseCase implements ConversationPort {
  private final ConversationRepository conversations;
  private final MessageablePort messageable;
  private final UserDirectoryPort directory;
  private final Clock clock;

  @Override
  public Optional<UUID> existingDirect(UUID me, UUID other) {
    var mine = new UserId(me);
    var theirs = new UserId(other);
    Conversation.requireTwoPeople(mine, theirs);
    var existing = conversations.findDirect(mine, theirs);
    if (existing.isEmpty() && !messageable.between(mine, theirs).allowed()) {
      throw new NotMessageableException();
    }
    return existing;
  }

  @Override
  public UUID createDirect(UUID me, UUID other) {
    return conversations.createDirect(
        UUID.randomUUID(), new UserId(me), new UserId(other), clock.instant());
  }

  @Override
  public ConversationView view(UUID me, UUID id) {
    var mine = new UserId(me);
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(mine);
    // Không hỏi được thì để ô soạn mở: lúc gửi mới quyết.
    var answer = new Messageable(true, false);
    if (conversation.kind() == ConversationKind.DIRECT) {
      try {
        answer = messageable.between(mine, conversation.peerOf(mine));
      } catch (DependencyUnavailableException ignored) {
        // Giữ câu trả lời mặc định ở trên.
      }
    }
    var ids = conversation.members().stream().map(Member::userId).toList();
    var found = directory.find(ids);
    Map<UserId, Person> people =
        ids.stream()
            .collect(
                Collectors.toMap(it -> it, it -> found.getOrDefault(it, Person.unknown(it))));
    return new ConversationView(conversation, people, answer.allowed(), answer.blockedByMe());
  }
}
