package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.READ_STATES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.REMOVED_CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.date;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.putIfPresent;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.read;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.domain.aggregate.Conversation;
import vt.voyager.messaging_service.domain.aggregate.Member;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.ConversationKind;
import vt.voyager.messaging_service.domain.value.MemberRole;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Thành viên nằm trong document của cuộc trò chuyện; Đã nhận, Đã xem, tắt thông báo nằm ở {@code
 * read_states}, mỗi người một document để không đụng người đang gửi.
 */
@Repository
@RequiredArgsConstructor
public class ConversationRepositoryImpl implements ConversationRepository {
  /** Thứ tự vào nhóm; UUID so theo chuỗi vì Java so UUID có dấu. */
  static final Comparator<Document> JOIN_ORDER =
      Comparator.<Document>comparingLong(it -> number(it, "joinedSeq"))
          .thenComparingLong(it -> number(it, "joinedPosition"))
          .thenComparing(it -> it.get("userId", UUID.class).toString());

  private final MongoTemplate mongo;
  private final TransactionTemplate transaction;
  private final Clock clock;

  @Override
  public Optional<Conversation> find(ConversationId id) {
    // Document và read_states phải cùng một thời điểm: một giao dịch đọc, hoặc nhập vào giao dịch
    // đang có.
    return read(
        transaction,
        () ->
            Optional.ofNullable(mongo.findOne(byId(id), Document.class, CONVERSATIONS))
                .map(it -> conversation(id, it)));
  }

  @Override
  public Optional<Conversation> lock(ConversationId id) {
    // Hai giao dịch cùng ghi một cuộc (trùng số, write skew): tăng rev ngay đầu, bên đến sau bị
    // MongoDB từ chối và chạy lại.
    return Optional.ofNullable(
            mongo.findAndModify(
                byId(id),
                new Update().inc("rev", 1),
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                CONVERSATIONS))
        .map(it -> conversation(id, it));
  }

  private Conversation conversation(ConversationId id, Document it) {
    Map<UUID, Document> states =
        mongo
            .find(query(where("conversationId").is(id.value())), Document.class, READ_STATES)
            .stream()
            .collect(Collectors.toMap(s -> s.get("userId", UUID.class), Function.identity()));
    var members =
        it.getList("members", Document.class).stream()
            .sorted(JOIN_ORDER)
            .map(
                member -> {
                  var user = member.get("userId", UUID.class);
                  var state = states.getOrDefault(user, new Document());
                  return Member.reconstitute(
                      new UserId(user),
                      MemberRole.valueOf(member.getString("role")),
                      number(state, "deliveredSeq"),
                      number(state, "readSeq"),
                      state.getBoolean("muted", false),
                      number(member, "joinedSeq"),
                      (int) number(member, "joinedPosition"),
                      instant(member, "joinedAt"));
                })
            .toList();
    return Conversation.reconstitute(
        id,
        ConversationKind.valueOf(it.getString("kind")),
        it.getString("name"),
        number(it, "version"),
        number(it, "lastSeq"),
        instant(it, "lastMessageAt"),
        members);
  }

  @Override
  public Optional<ConversationId> findDirect(UserId one, UserId other) {
    return findId(query(where("directKey").is(directKey(one, other))));
  }

  @Override
  public ConversationId add(Conversation direct) {
    var one = direct.members().getFirst();
    var other = direct.members().getLast();
    // Hai người cùng mở lần đầu (hai cuộc cho một cặp): unique directKey; bên thua ném lỗi trùng,
    // ConversationTurns chạy lại và thấy cuộc đã có.
    var existing = findDirect(one.userId(), other.userId());
    if (existing.isPresent()) {
      return existing.get();
    }
    var document =
        document(direct).append("directKey", directKey(one.userId(), other.userId()));
    insert(direct, document.append("createdAt", date(one.joinedAt())));
    return direct.id();
  }

  @Override
  public Optional<ConversationId> findGroup(UserId creator, UUID clientRequestId) {
    return findId(
        query(where("createdBy").is(creator.value()).and("clientRequestId").is(clientRequestId)));
  }

  @Override
  public boolean add(Conversation group, UserId creator, UUID clientRequestId) {
    // Cùng một yêu cầu gửi song song (hai nhóm): unique (createdBy, clientRequestId); bên thua ném
    // lỗi trùng, chạy lại thì thấy nhóm đã có.
    if (findGroup(creator, clientRequestId).isPresent()) {
      return false;
    }
    insert(
        group,
        document(group)
            .append("createdBy", creator.value())
            .append("clientRequestId", clientRequestId)
            .append("createdAt", date(group.joined().getFirst().joinedAt())));
    return true;
  }

  private void insert(Conversation conversation, Document document) {
    mongo.insert(document.append("rev", 0L), CONVERSATIONS);
    insertStates(conversation);
  }

  private static Document document(Conversation it) {
    var document =
        new Document("_id", it.id().value())
            .append("kind", it.kind().name())
            .append("version", it.version())
            .append("lastSeq", it.lastSeq())
            .append("members", members(it));
    putIfPresent(document, "name", it.name());
    putIfPresent(document, "lastMessageAt", date(it.lastMessageAt()));
    return document;
  }

  private static List<Document> members(Conversation conversation) {
    return conversation.members().stream()
        .map(
            it ->
                new Document("userId", it.userId().value())
                    .append("role", it.role().name())
                    .append("joinedSeq", it.joinedSeq())
                    .append("joinedPosition", it.joinedPosition())
                    .append("joinedAt", date(it.joinedAt())))
        .toList();
  }

  private void insertStates(Conversation conversation) {
    var states = new ArrayList<Document>();
    for (var it : conversation.joined()) {
      states.add(
          new Document("conversationId", conversation.id().value())
              .append("userId", it.userId().value())
              .append("deliveredSeq", it.deliveredSeq())
              .append("readSeq", it.readSeq())
              .append("muted", it.muted()));
    }
    mongo.insert(states, READ_STATES);
  }

  @Override
  public void save(Conversation conversation) {
    // Lost update ở số tin, phiên bản và người vào ra: người gọi đã khoá document bằng lock().
    var id = conversation.id().value();
    var update =
        new Update()
            .set("version", conversation.version())
            .set("lastSeq", conversation.lastSeq())
            .set("lastMessageAt", date(conversation.lastMessageAt()));
    if (conversation.name() != null) {
      update.set("name", conversation.name());
    }
    // Vai trò chỉ đổi khi Group admin rời, nên chỉ ghi lại members khi có người vào hoặc ra.
    if (!conversation.joined().isEmpty() || !conversation.left().isEmpty()) {
      update.set("members", members(conversation));
    }
    mongo.updateFirst(byId(conversation.id()), update, CONVERSATIONS);
    if (!conversation.left().isEmpty()) {
      var gone = conversation.left().stream().map(UserId::value).toList();
      mongo.remove(query(where("conversationId").is(id).and("userId").in(gone)), READ_STATES);
    }
    // Đã xem, tắt thông báo ghi các document này ngoài hàng: $max nên con trỏ không lùi, không ghi
    // muted.
    for (var it : conversation.changed()) {
      mongo.updateFirst(
          state(conversation.id(), it.userId()),
          new Update().max("deliveredSeq", it.deliveredSeq()).max("readSeq", it.readSeq()),
          READ_STATES);
    }
    if (!conversation.joined().isEmpty()) {
      insertStates(conversation);
    }
  }

  @Override
  public void remove(ConversationId id) {
    mongo.remove(query(where("conversationId").is(id.value())), READ_STATES);
    mongo.remove(byId(id), CONVERSATIONS);
    mongo.upsert(
        query(where("_id").is(id.value())),
        new Update().set("removedAt", date(clock.instant())),
        REMOVED_CONVERSATIONS);
  }

  @Override
  public boolean markDelivered(ConversationId id, UserId member, long seq) {
    // Không qua aggregate: ai cũng ghi document của chính mình, không chờ người đang gửi.
    // Hai tab đọc hai trang cùng lúc (lost update): một lệnh ghi có điều kiện, chỉ tiến.
    var behind = where("conversationId").is(id.value()).and("userId").is(member.value());
    return mongo
            .updateFirst(
                query(behind.and("deliveredSeq").lt(seq)),
                new Update().set("deliveredSeq", seq),
                READ_STATES)
            .getModifiedCount()
        > 0;
  }

  @Override
  public List<ConversationId> markDelivered(UserId member, Map<ConversationId, Long> seqs) {
    // Như markDelivered một cuộc: mỗi document một lệnh ghi có điều kiện, không khoá nhiều document
    // cùng lúc nên không deadlock.
    return seqs.entrySet().stream()
        .filter(it -> markDelivered(it.getKey(), member, it.getValue()))
        .map(Map.Entry::getKey)
        .toList();
  }

  @Override
  public boolean markRead(ConversationId id, UserId member, long seq) {
    // Không qua aggregate, cùng lý do với markDelivered: chỉ ghi document của chính người đọc.
    // lastSeq chỉ tăng, nên đọc riêng rồi lấy số nhỏ hơn vẫn đúng.
    var mine = byId(id);
    mine.fields().include("lastSeq");
    var conversation = mongo.findOne(mine, Document.class, CONVERSATIONS);
    if (conversation == null) {
      return false;
    }
    long target = Math.min(seq, number(conversation, "lastSeq"));
    // Hai thiết bị cùng báo Đã xem (lost update): một lệnh ghi có điều kiện, chỉ tiến; $max giữ
    // readSeq <= deliveredSeq.
    var behind = where("conversationId").is(id.value()).and("userId").is(member.value());
    return mongo
            .updateFirst(
                query(behind.and("readSeq").lt(target)),
                new Update().max("readSeq", target).max("deliveredSeq", target),
                READ_STATES)
            .getModifiedCount()
        > 0;
  }

  @Override
  public boolean mute(ConversationId id, UserId member, boolean muted) {
    // Không qua aggregate, cùng lý do với markDelivered: chỉ ghi document của chính người bấm.
    // Hai tab cùng bấm: điều kiện muted khác giá trị mới nên chỉ một lần được tính là đổi.
    var other = where("conversationId").is(id.value()).and("userId").is(member.value());
    return mongo
            .updateFirst(
                query(other.and("muted").ne(muted)), new Update().set("muted", muted), READ_STATES)
            .getModifiedCount()
        > 0;
  }

  @Override
  public boolean isMember(ConversationId id, UserId user) {
    return mongo.exists(
        query(where("_id").is(id.value()).and("members.userId").is(user.value())), CONVERSATIONS);
  }

  private Optional<ConversationId> findId(Query query) {
    query.fields().include("_id");
    return Optional.ofNullable(mongo.findOne(query, Document.class, CONVERSATIONS))
        .map(it -> new ConversationId(it.get("_id", UUID.class)));
  }

  private static Query byId(ConversationId id) {
    return query(where("_id").is(id.value()));
  }

  private static Query state(ConversationId id, UserId member) {
    return query(where("conversationId").is(id.value()).and("userId").is(member.value()));
  }

  private static String directKey(UserId one, UserId other) {
    var first = one.value().toString();
    var second = other.value().toString();
    return first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first;
  }
}
