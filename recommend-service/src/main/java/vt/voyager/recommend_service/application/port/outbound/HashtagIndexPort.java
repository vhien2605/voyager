package vt.voyager.recommend_service.application.port.outbound;

/** Chỉ mục hashtag chỉ trả lời được sau lượt đầu chạy xong. */
public interface HashtagIndexPort {

  boolean ready();

  /** Tạo chỉ mục nếu chưa có. */
  void prepare();

  /** Cho phép tìm, sau một lượt đã ghi đủ. */
  void publish();
}
