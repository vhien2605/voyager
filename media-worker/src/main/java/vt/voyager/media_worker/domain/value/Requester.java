package vt.voyager.media_worker.domain.value;

/** Service đã xin xử lý một file của tin nhắn, bài viết hay đánh giá; kết quả chỉ trả về đúng service đó. */
public enum Requester {
  COMMUNITY_SERVICE,
  MESSAGING_SERVICE,
  PLACE_SERVICE
}
