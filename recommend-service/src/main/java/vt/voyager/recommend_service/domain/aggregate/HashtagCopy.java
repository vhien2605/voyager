package vt.voyager.recommend_service.domain.aggregate;

/** Một hashtag trong chỉ mục; số người và điểm được thay ở mỗi lượt tính của community-service. */
public record HashtagCopy(String id, int people, double score) implements Aggregate<String> {}
