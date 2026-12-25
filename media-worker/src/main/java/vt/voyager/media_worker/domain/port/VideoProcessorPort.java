package vt.voyager.media_worker.domain.port;

import java.nio.file.Path;
import java.time.Duration;
import vt.voyager.media_worker.domain.value.VideoInfo;

/**
 * Mỗi lời gọi chạy không quá {@code timeLimit}. Lỗi do file: {@code InvalidVideoException}; quá
 * giờ: {@code VideoTimeoutException}; service đang dừng: {@code ProcessingStoppedException}; còn
 * lại là lỗi của máy.
 */
public interface VideoProcessorPort {
  /** Thư mục riêng cho một video. */
  Path openWorkspace();

  /** Xoá thư mục và mọi file trong đó. */
  void closeWorkspace(Path workspace);

  VideoInfo inspect(Path file, Duration timeLimit);

  /** Ghi MP4 H.264 cạnh ngắn tối đa 720 từ luồng hình đã chọn trong {@code info}. */
  void convert(Path source, VideoInfo info, Path target, Duration timeLimit);

  /** Một khung hình của {@code video} tại giây {@code atSecond} thành JPEG. */
  void poster(Path video, int atSecond, Path target, Duration timeLimit);
}
