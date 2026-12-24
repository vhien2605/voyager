package vt.voyager.community_service.domain.value;

/** {@code muted} là thiết lập riêng của người này, không cho người khác thấy. */
public record Member(
    UserId userId, MemberRole role, long deliveredSeq, long readSeq, boolean muted) {}
