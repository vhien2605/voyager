package vt.voyager.place_service.domain.port;

import java.time.YearMonth;

/** Bộ đếm lời gọi provider theo tháng (FR-012). */
public interface ProviderPhotoQuota {

  /** Giữ trước {@code calls} lời gọi; sai khi việc giữ làm vượt giới hạn của tháng. */
  boolean tryReserve(YearMonth month, int calls);
}
