package vt.voyager.messaging_service.adapter;

import static org.mockito.Mockito.mock;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.bson.Document;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.messaging_service.adapter.inbound.facade.ConversationTurns;
import vt.voyager.messaging_service.adapter.outbound.messaging.OutboxEventPublisherAdapter;
import vt.voyager.messaging_service.adapter.outbound.messaging.RabbitOutboxRelay;
import vt.voyager.messaging_service.application.dto.SentMessage;
import vt.voyager.messaging_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.application.usecase.AttachmentUseCase;
import vt.voyager.messaging_service.application.usecase.ConversationUseCase;
import vt.voyager.messaging_service.application.usecase.GroupUseCase;
import vt.voyager.messaging_service.application.usecase.MessageUseCase;
import vt.voyager.messaging_service.domain.port.EventPublisherPort;
import vt.voyager.messaging_service.domain.port.MessageablePort;
import vt.voyager.messaging_service.domain.port.ObjectStoragePort;
import vt.voyager.messaging_service.domain.port.UserDirectoryPort;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.repository.VideoQuotaRepository;
import vt.voyager.messaging_service.domain.value.Messageable;
import vt.voyager.messaging_service.domain.value.NewFile;
import vt.voyager.messaging_service.domain.value.Upload;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Use case thật trên repository thật, cổng ra ngoài là bản giả. Mỗi thao tác bọc giao dịch như facade
 * làm; {@code turns} đại diện một bản của service.
 */
final class MongoFixture {
  final MongoTemplate mongo;
  final ConversationUseCase conversations;
  final MessageUseCase messages;
  final GroupUseCase groups;
  final AttachmentUseCase attachments;

  MongoFixture(ApplicationContext context) {
    mongo = context.getBean(MongoTemplate.class);
    var clock = Clock.systemUTC();
    EventPublisherPort events =
        new OutboxEventPublisherAdapter(
            mongo, JsonMapper.builder().build(), clock, mock(RabbitOutboxRelay.class));
    var talks = context.getBean(ConversationRepository.class);
    var list = context.getBean(ConversationQueryPort.class);
    var stored = context.getBean(MessageRepository.class);
    var shown = context.getBean(MessageQueryPort.class);
    var files = context.getBean(AttachmentRepository.class);
    var videos = context.getBean(VideoQuotaRepository.class);
    MessageablePort everyone =
        new MessageablePort() {
          @Override
          public Messageable between(UserId me, UserId other) {
            return new Messageable(true, false);
          }

          @Override
          public List<UserId> refused(UserId me, List<UserId> others) {
            return List.of();
          }

          @Override
          public void forget(UserId one, UserId other) {}
        };
    ObjectStoragePort storage = mock(ObjectStoragePort.class, it -> {
      if (it.getMethod().getName().equals("hasUpload")) {
        return true;
      }
      if (it.getMethod().getName().equals("presignUploads")) {
        List<Upload> uploads = it.getArgument(0);
        return uploads.stream().map(u -> URI.create("http://files.test/" + u.objectKey())).toList();
      }
      return null;
    });
    conversations =
        new ConversationUseCase(
            talks, list, everyone, mock(UserDirectoryPort.class), events, (c, m) -> {}, clock);
    messages =
        new MessageUseCase(
            talks,
            list,
            stored,
            shown,
            everyone,
            mock(UserDirectoryPort.class),
            (limit, user, now) -> Optional.empty(),
            events,
            (c, m) -> {},
            files,
            storage,
            videos,
            (sender, post) -> post,
            clock);
    groups = new GroupUseCase(talks, stored, files, everyone, events, clock);
    attachments =
        new AttachmentUseCase(
            talks,
            files,
            context.getBean(AttachmentQueryPort.class),
            storage,
            everyone,
            events,
            videos,
            clock);
  }

  static ConversationTurns turns(ApplicationContext context) {
    return new ConversationTurns(context.getBean(TransactionTemplate.class));
  }

  SentMessage send(
      ConversationTurns turns,
      UUID sender,
      UUID conversation,
      UUID client,
      String text,
      Long replyTo,
      List<UUID> files) {
    var check = messages.check(sender, conversation, client, text, replyTo, files, null);
    return check.stored() != null
        ? new SentMessage(check.stored(), false)
        : turns.call(conversation, () -> messages.store(check.draft()));
  }

  SentMessage send(ConversationTurns turns, UUID sender, UUID conversation, String text) {
    return send(turns, sender, conversation, UUID.randomUUID(), text, null, List.of());
  }

  UUID direct(ConversationTurns turns, UUID me, UUID other) {
    return conversations
        .existingDirect(me, other)
        .orElseGet(() -> turns.call(() -> conversations.createDirect(me, other)));
  }

  /** Nhóm của {@code size} người, người đầu là Group admin; tin số 1 là System line. */
  UUID group(ConversationTurns turns, List<UUID> people) {
    return turns
        .call(
            () ->
                groups.create(
                    people.getFirst(), UUID.randomUUID(), "Nhóm", people.subList(1, people.size())))
        .id();
  }

  List<UUID> upload(ConversationTurns turns, UUID owner, UUID conversation, String kind, int count) {
    var files = new ArrayList<NewFile>();
    for (int i = 0; i < count; i++) {
      files.add(
          new NewFile(
              kind, kind.equals("VIDEO") ? "video/mp4" : "image/png", 1000L));
    }
    var batch = attachments.prepareUploads(owner, conversation, files);
    turns.run(() -> attachments.storeUploads(batch));
    return batch.slots().stream().map(it -> it.attachmentId()).toList();
  }

  static List<UUID> people(int count) {
    var people = new ArrayList<UUID>();
    for (int i = 0; i < count; i++) {
      people.add(UUID.randomUUID());
    }
    return people;
  }

  /** Cùng lúc thật; trả kết quả hoặc exception của từng việc, theo thứ tự. */
  static List<Object> together(List<Callable<Object>> calls) {
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var start = new CountDownLatch(1);
      var futures =
          calls.stream()
              .map(
                  call ->
                      pool.submit(
                          () -> {
                            start.await();
                            try {
                              return call.call();
                            } catch (Exception e) {
                              return e;
                            }
                          }))
              .toList();
      start.countDown();
      return futures.stream()
          .map(
              it -> {
                try {
                  return it.get(Duration.ofSeconds(30).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (Exception e) {
                  throw new AssertionError(e);
                }
              })
          .toList();
    }
  }

  List<Document> find(String collection, String field, Object value) {
    return mongo.find(new Query(Criteria.where(field).is(value)), Document.class, collection);
  }

  Document one(String collection, UUID id) {
    return mongo.findOne(new Query(Criteria.where("_id").is(id)), Document.class, collection);
  }

  /** Số tin của một cuộc, tăng dần. */
  List<Long> seqs(UUID conversation) {
    return find("messages", "conversationId", conversation).stream()
        .map(it -> ((Number) it.get("seq")).longValue())
        .sorted()
        .toList();
  }

  /** Các event đã ghi outbox có loại này và chứa chuỗi này. */
  long events(String type, String part) {
    return find("outbox", "type", type).stream()
        .filter(it -> it.getString("payload").contains(part))
        .count();
  }
}
