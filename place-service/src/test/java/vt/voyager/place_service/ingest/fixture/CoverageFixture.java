package vt.voyager.place_service.ingest.fixture;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Fixture của place-coverage: toàn bộ {@link DanangMiniFixture} cộng các phần tử cho bốn nhóm thẻ
 * mới (06-testcases, Strategy). Giữ nguyên fixture gốc để số đếm của test place-ingest không đổi.
 *
 * <p><b>POI thật:</b> {@code node/7962462262} "Lô Lô Chải" ({@code place=neighbourhood}; © OpenStreetMap
 * contributors, ODbL 1.0). Toạ độ là nhân tạo, đặt trong ranh giới Đà Nẵng của fixture. Thẻ {@code
 * wikimedia_commons=Category:Lô_Lô_Chải} được thêm cho TC-018 (category Commons).
 *
 * <p><b>POI tổng hợp</b> (mã từ 9.000.000.101):
 *
 * <ul>
 *   <li>"[TEST] Đỉnh Z" ({@code natural=peak}, {@code image} ở host ngoài Commons) → NATURE.
 *   <li>"[TEST] Chợ Z" ({@code amenity=marketplace} + {@code tourism=attraction}) → MARKET, ATTRACTION.
 *   <li>"[TEST] Motel Z" ({@code tourism=motel}) → HOTEL.
 *   <li>"[TEST] Hồ Z" ({@code natural=water} + {@code water=lake}) → NATURE.
 *   <li>"[TEST] Sông Z" ({@code water=river}) và "[TEST] Thị trấn Z" ({@code place=town}): không phải POI.
 * </ul>
 *
 * Kết quả mong đợi khi nạp vào seed: đọc 21 POI (16 + 5); 16 candidate; thêm 5 {@code CREATED}.
 */
public final class CoverageFixture {
  public static final long LO_LO_CHAI = 7962462262L;
  public static final long PEAK = 9_000_000_101L;
  public static final long MARKET = 9_000_000_102L;
  public static final long MOTEL = 9_000_000_103L;
  public static final long LAKE = 9_000_000_104L;
  public static final long RIVER = 9_000_000_105L;
  public static final long TOWN = 9_000_000_106L;

  private CoverageFixture() {}

  public static Path write(Path file) throws IOException {
    return builder().write(file);
  }

  public static PbfWriter builder() {
    var w = DanangMiniFixture.builder();
    w.node(
        LO_LO_CHAI, 16.020000, 108.150000, "place", "neighbourhood", "name", "Lô Lô Chải",
        "wikimedia_commons", "Category:Lô_Lô_Chải");
    w.plainNode(PEAK, 16.030000, 108.130000, "natural", "peak", "name", "[TEST] Đỉnh Z", "image", "https://example.com/a.jpg");
    w.plainNode(MARKET, 16.040000, 108.130000, "amenity", "marketplace", "tourism", "attraction", "name", "[TEST] Chợ Z");
    w.plainNode(MOTEL, 16.050000, 108.130000, "tourism", "motel", "name", "[TEST] Motel Z");
    w.plainNode(LAKE, 16.060000, 108.120000, "natural", "water", "water", "lake", "name", "[TEST] Hồ Z");
    w.plainNode(RIVER, 16.070000, 108.120000, "natural", "water", "water", "river", "name", "[TEST] Sông Z");
    w.plainNode(TOWN, 16.080000, 108.120000, "place", "town", "name", "[TEST] Thị trấn Z");
    return w;
  }
}
