package vt.voyager.community_service.domain.value;

public record Member(UserId userId, MemberRole role, long deliveredSeq, long readSeq) {}
