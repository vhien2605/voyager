package vt.voyager.place_service.ingest.fixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Fixture {@code danang-mini.osm.pbf}, sinh lúc chạy test (R-B3; không commit file nhị phân).
 *
 * <p><b>Ranh giới (đơn giản hoá, không phải hình thật):</b>
 *
 * <ul>
 *   <li>Relation {@code 1891418} (Thành phố Đà Nẵng): ring outer ghép từ hai way, một way đảo chiều;
 *       một ring inner nhân tạo quanh (15.61, 107.91) để kiểm lỗ của đa giác.
 *   <li>Relation {@code 19337535} (phường Hội An): một way khép kín quanh phố cổ. Hai relation còn
 *       lại của Destination {@code HOI_AN} cố ý không có trong file.
 * </ul>
 *
 * <p><b>POI thật</b> (mã, tên, toạ độ gần đúng; dữ liệu © OpenStreetMap contributors, ODbL 1.0):
 * {@code node/4279536690} "Banh Mi Phuong" ({@code name:vi} "Bánh mì Phượng"), {@code
 * node/4889357333} Faifo Coffee, {@code way/694831926} Cầu Rồng ({@code wikidata=Q5305270}), {@code
 * node/5401363321} "Cơm Gà Bà Buội 2".
 *
 * <p><b>POI tổng hợp cho ca biên</b> (mã từ 9.000.000.001; đánh dấu [TEST] ở đây, tên giữ nguyên để
 * khớp luật):
 *
 * <ul>
 *   <li>"Bánh tráng cuốn thịt heo Trần": trùng tên seed 0115 không toạ độ → {@code SEED_NAME}.
 *   <li>"Nhà cổ Tấn Ký 2": cách seed 0004 khoảng 20 m → {@code SIMILAR_NAME}.
 *   <li>Hai "Cafe Z" (một node, một way) cách nhau khoảng 20 m → {@code DUPLICATE_IN_SOURCE}.
 *   <li>"Quán Song Sinh": test có thể đặt sẵn hai Place cùng tên hai bên → {@code
 *       MULTIPLE_MATCHES}; không có thì {@code CREATED}.
 *   <li>"[TEST] Quán Một": nhà hàng có website https, địa chỉ, giờ mở cửa, không mô tả → {@code
 *       CREATED}.
 *   <li>"[TEST] Quán JS": website {@code javascript:} → {@code CREATED} với website {@code null}.
 *   <li>Chùa không có tín hiệu văn hoá → {@code NO_CATEGORY}; quán không tên → {@code NO_NAME}.
 *   <li>POI ở Quảng Ngãi và POI trong ring inner → {@code OUT_OF_PROVINCE}.
 *   <li>Relation POI có thành viên trong Đà Nẵng → {@code UNSUPPORTED_GEOMETRY}.
 * </ul>
 *
 * Kết quả mong đợi khi nạp vào seed: đọc 16 POI; bỏ qua 5; 11 candidate: 3 {@code MERGED} (0014,
 * 0017, 0106), 4 {@code AMBIGUOUS}, 4 {@code CREATED}.
 */
public final class DanangMiniFixture {
  public static final long DA_NANG_RELATION = 1891418L;
  public static final long HOI_AN_RELATION = 19337535L;

  public static final long BANH_MI_PHUONG = 4279536690L;
  public static final long FAIFO_COFFEE = 4889357333L;
  public static final long CAU_RONG_WAY = 694831926L;
  public static final long COM_GA_BA_BUOI_2 = 5401363321L;

  public static final long BANH_TRANG_TRAN = 9_000_000_001L;
  public static final long TAN_KY_2 = 9_000_000_002L;
  public static final long CAFE_Z_NODE = 9_000_000_003L;
  public static final long CAFE_Z_WAY = 8_000_000_010L;
  public static final long SONG_SINH = 9_000_000_004L;
  public static final long QUAN_MOT = 9_000_000_005L;
  public static final long QUAN_JS = 9_000_000_006L;
  public static final long WORSHIP_NO_SIGNAL = 9_000_000_007L;
  public static final long NO_NAME = 9_000_000_008L;
  public static final long QUANG_NGAI = 9_000_000_009L;
  public static final long IN_HOLE = 9_000_000_010L;
  public static final long RELATION_POI = 7_000_000_001L;

  /** Toạ độ của "Quán Song Sinh" (test đặt hai Place cùng tên cách 50 m mỗi bên). */
  public static final double SONG_SINH_LAT = 16.0450;
  public static final double SONG_SINH_LON = 108.2100;

  private DanangMiniFixture() {}

  public static Path write(Path file) throws IOException {
    return builder().write(file);
  }

  /** Nội dung đầy đủ của fixture; test có thể ghi thêm phần tử trước khi ghi file. */
  public static PbfWriter builder() {
    var w = new PbfWriter();
    // Ranh giới Đà Nẵng: outer A (đi theo chiều) + outer B (ghi đảo chiều), inner nhân tạo.
    long[] outer = {1_000_001, 1_000_002, 1_000_003, 1_000_004, 1_000_005, 1_000_006};
    double[][] outerPoints = {
      {16.25, 107.80}, {16.25, 108.35}, {15.75, 108.50}, {15.35, 108.75}, {15.35, 107.60}, {15.90, 107.40}
    };
    for (int i = 0; i < outer.length; i++) {
      w.node(outer[i], outerPoints[i][0], outerPoints[i][1]);
    }
    w.way(8_000_000_001L, new long[] {1_000_001, 1_000_002, 1_000_003, 1_000_004});
    // Way B đi ngược: 1 ← 6 ← 5 ← 4 được ghi thành 1, 6, 5, 4.
    w.way(8_000_000_002L, new long[] {1_000_001, 1_000_006, 1_000_005, 1_000_004});
    long[] hole = {1_000_101, 1_000_102, 1_000_103, 1_000_104};
    w.node(hole[0], 15.60, 107.90).node(hole[1], 15.60, 107.92).node(hole[2], 15.62, 107.92).node(hole[3], 15.62, 107.90);
    w.way(8_000_000_003L, new long[] {hole[0], hole[1], hole[2], hole[3], hole[0]});
    w.relation(
        DA_NANG_RELATION,
        List.of(
            new PbfWriter.Member("way", 8_000_000_001L, "outer"),
            new PbfWriter.Member("way", 8_000_000_002L, "outer"),
            new PbfWriter.Member("way", 8_000_000_003L, "inner")),
        "type", "boundary", "boundary", "administrative", "admin_level", "4", "name", "Thành phố Đà Nẵng");
    // Phường Hội An quanh phố cổ.
    long[] hoiAn = {1_000_201, 1_000_202, 1_000_203, 1_000_204};
    w.node(hoiAn[0], 15.860, 108.310).node(hoiAn[1], 15.860, 108.345).node(hoiAn[2], 15.890, 108.345).node(hoiAn[3], 15.890, 108.310);
    w.way(8_000_000_004L, new long[] {hoiAn[0], hoiAn[1], hoiAn[2], hoiAn[3], hoiAn[0]});
    w.relation(
        HOI_AN_RELATION,
        List.of(new PbfWriter.Member("way", 8_000_000_004L, "outer")),
        "type", "boundary", "boundary", "administrative", "admin_level", "6", "name", "Phường Hội An");

    // POI thật (dense node).
    w.node(BANH_MI_PHUONG, 15.879500, 108.331300,
        "amenity", "restaurant", "name", "Banh Mi Phuong", "name:vi", "Bánh mì Phượng",
        "opening_hours", "06:30-21:30");
    w.node(FAIFO_COFFEE, 15.877100, 108.327400, "amenity", "cafe", "name", "Faifo Coffee");
    w.node(COM_GA_BA_BUOI_2, 15.881500, 108.334500, "amenity", "restaurant", "name", "Cơm Gà Bà Buội 2");
    // Cầu Rồng là way; node của nó ở trung tâm Đà Nẵng.
    long[] bridge = {1_000_301, 1_000_302};
    w.node(bridge[0], 16.061100, 108.226000).node(bridge[1], 16.061100, 108.228400);
    w.way(CAU_RONG_WAY, bridge, "man_made", "bridge", "tourism", "attraction", "name", "Cầu Rồng", "wikidata", "Q5305270",
        "wikimedia_commons", "File:Cau Rong.jpg");

    // POI tổng hợp (node thường, không dense).
    w.plainNode(BANH_TRANG_TRAN, 16.068000, 108.215000, "amenity", "restaurant", "name", "Bánh tráng cuốn thịt heo Trần");
    w.plainNode(TAN_KY_2, 15.876631, 108.327810, "tourism", "museum", "name", "Nhà cổ Tấn Ký 2");
    w.plainNode(CAFE_Z_NODE, 16.050000, 108.220000, "amenity", "cafe", "name", "Cafe Z");
    w.plainNode(SONG_SINH, SONG_SINH_LAT, SONG_SINH_LON, "amenity", "restaurant", "name", "Quán Song Sinh");
    w.plainNode(QUAN_MOT, 16.040000, 108.240000,
        "amenity", "restaurant", "name", "[TEST] Quán Một", "website", "https://quanmot.example.vn",
        "opening_hours", "Mo-Su 07:00-22:00", "addr:housenumber", "12", "addr:street", "Trần Phú",
        "addr:subdistrict", "Hải Châu");
    w.plainNode(QUAN_JS, 16.030000, 108.200000, "amenity", "cafe", "name", "[TEST] Quán JS", "website", "javascript:alert(1)");
    w.plainNode(WORSHIP_NO_SIGNAL, 16.020000, 108.190000, "amenity", "place_of_worship", "name", "Chùa Thử");
    w.plainNode(NO_NAME, 16.010000, 108.180000, "amenity", "cafe");
    w.plainNode(QUANG_NGAI, 15.120000, 108.800000, "amenity", "cafe", "name", "Cà phê Quảng Ngãi");
    w.plainNode(IN_HOLE, 15.610000, 107.910000, "amenity", "cafe", "name", "[TEST] Quán Trong Lỗ");

    // "Cafe Z" thứ hai là way cách node khoảng 20 m.
    long[] cafeZ = {1_000_401, 1_000_402, 1_000_403, 1_000_404};
    w.node(cafeZ[0], 16.050150, 108.219950).node(cafeZ[1], 16.050150, 108.220050)
        .node(cafeZ[2], 16.050210, 108.220050).node(cafeZ[3], 16.050210, 108.219950);
    w.way(CAFE_Z_WAY, new long[] {cafeZ[0], cafeZ[1], cafeZ[2], cafeZ[3], cafeZ[0]}, "amenity", "cafe", "name", "Cafe Z");

    // Relation POI: thành viên là một way trong Đà Nẵng.
    long[] park = {1_000_501, 1_000_502, 1_000_503};
    w.node(park[0], 16.000000, 108.100000).node(park[1], 16.000000, 108.101000).node(park[2], 16.001000, 108.101000);
    w.way(8_000_000_020L, new long[] {park[0], park[1], park[2], park[0]});
    w.relation(
        RELATION_POI,
        new ArrayList<>(List.of(new PbfWriter.Member("way", 8_000_000_020L, "outer"))),
        "type", "multipolygon", "tourism", "attraction", "name", "[TEST] Khu Đa Giác");
    return w;
  }
}
