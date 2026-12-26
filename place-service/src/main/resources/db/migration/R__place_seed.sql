-- Seed danh mục Place Đà Nẵng – Hội An (ADR-004). Nạp ở mọi môi trường.
-- Sinh từ gen_seed của agent ngày 2026-12-25. Dữ liệu tham khảo: project owner rà lại trước release.
-- UUID cố định, không bao giờ đổi hay dùng lại (RULE-04). Seed không xoá Place.
-- Toạ độ chỉ từ Wikidata (ghi mã Q ở cuối dòng); không có nguồn chắc chắn thì để trống.
-- Giờ mở cửa và giá vé chỉ ghi khi thông tin phổ biến và ổn định; còn lại để trống.

drop table if exists seed_place_ids;
create temporary table seed_place_ids (id uuid primary key);

insert into places (id, name, description, area, province_code, destination_code, address, latitude, longitude, coordinates_source,
                    ticket_price_min_vnd, ticket_price_max_vnd, ticket_note,
                    suggested_duration_minutes, data_updated_on)
values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 'Phố cổ Hội An', 'Khu đô thị thương cảng cổ được UNESCO công nhận là Di sản Văn hoá Thế giới năm 1999, với nhà cổ, hội quán và phố đèn lồng ven sông Hoài.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Phường Minh An, Hội An', 15.877135, 108.328631, 'WIKIDATA', 80000, 120000, 'Vé tham quan khu phố cổ; giá khác nhau cho khách trong nước và quốc tế', 180, date '2026-12-25'), -- Q5965459
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 'Chùa Cầu', 'Cây cầu mái ngói do thương nhân Nhật Bản xây dựng vào thế kỷ 17, biểu tượng của phố cổ Hội An.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Nguyễn Thị Minh Khai, Phường Minh An, Hội An', 15.87719, 108.325968, 'WIKIDATA', null, null, null, 30, date '2026-12-25'), -- Q1091054
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0003', 'Hội quán Phúc Kiến', 'Hội quán của cộng đồng người Hoa gốc Phúc Kiến, thờ Thiên Hậu Thánh Mẫu, nổi bật với cổng tam quan và kiến trúc chạm khắc.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Trần Phú, Phường Minh An, Hội An', null, null, null, null, null, null, 30, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004', 'Nhà cổ Tấn Ký', 'Ngôi nhà cổ của một gia đình thương nhân, kết hợp kiến trúc Việt, Hoa và Nhật, nay mở cửa cho khách tham quan.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Nguyễn Thái Học, Phường Minh An, Hội An', 15.876451, 108.32781, 'WIKIDATA', null, null, null, 30, date '2026-12-25'), -- Q140915999
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0005', 'Bảo tàng Văn hoá Sa Huỳnh', 'Bảo tàng trưng bày hiện vật của nền văn hoá Sa Huỳnh thời tiền sử và sơ sử tìm thấy ở Hội An.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Trần Phú, Phường Minh An, Hội An', 15.877005, 108.326415, 'WIKIDATA', null, null, null, 45, date '2026-12-25'), -- Q6941009
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 'Bãi biển An Bàng', 'Bãi biển cát trắng cách phố cổ khoảng 5 km, có nhiều quán ven biển.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Phường Cẩm An, Hội An', null, null, null, 0, 0, null, 180, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 'Bãi biển Cửa Đại', 'Bãi biển gần cửa sông Thu Bồn, nơi có bến tàu đi Cù Lao Chàm.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Phường Cửa Đại, Hội An', null, null, null, 0, 0, null, 120, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0008', 'Cù Lao Chàm', 'Cụm đảo ngoài khơi Hội An, là khu dự trữ sinh quyển thế giới, nổi tiếng với lặn ngắm san hô.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Xã Tân Hiệp, Hội An', null, null, null, null, null, null, 480, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0009', 'Làng gốm Thanh Hà', 'Làng nghề gốm truyền thống hàng trăm năm bên sông Thu Bồn, khách có thể xem và tự tay nặn gốm.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Phường Thanh Hà, Hội An', null, null, null, null, null, null, 90, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0010', 'Làng rau Trà Quế', 'Làng trồng rau thơm truyền thống, nơi khách có thể tham gia làm vườn cùng nông dân.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Xã Cẩm Hà, Hội An', null, null, null, null, null, null, 120, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0011', 'Rừng dừa Bảy Mẫu', 'Rừng dừa nước ven sông, nổi tiếng với trải nghiệm đi thuyền thúng.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Xã Cẩm Thanh, Hội An', null, null, null, null, null, null, 90, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 'Chợ đêm Nguyễn Hoàng', 'Chợ đêm bên sông Hoài với đèn lồng, đồ lưu niệm và món ăn đường phố.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Nguyễn Hoàng, Phường Minh An, Hội An', null, null, null, 0, 0, null, 60, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0013', 'Ký Ức Hội An', 'Khu biểu diễn ngoài trời với chương trình nghệ thuật tái hiện lịch sử Hội An.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Cồn Hến, Hội An', null, null, null, null, null, null, 120, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0014', 'Bánh mì Phượng', 'Tiệm bánh mì nổi tiếng của Hội An.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Phan Châu Trinh, Phường Minh An, Hội An', null, null, null, null, null, null, 30, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0015', 'Cơm gà Bà Buội', 'Quán cơm gà lâu năm, món đặc sản của Hội An.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Phan Châu Trinh, Phường Minh An, Hội An', null, null, null, null, null, null, 45, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0016', 'Nhà hàng Morning Glory', 'Nhà hàng phục vụ món ăn đường phố và đặc sản Hội An trong một ngôi nhà cổ.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Nguyễn Thái Học, Phường Minh An, Hội An', null, null, null, null, null, null, 60, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0017', 'Faifo Coffee', 'Quán cà phê có sân thượng nhìn xuống mái ngói phố cổ.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Trần Phú, Phường Minh An, Hội An', null, null, null, null, null, null, 45, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0018', 'Reaching Out Tea House', 'Quán trà yên tĩnh do người khuyết tật vận hành, khách gọi món bằng thẻ.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Nguyễn Thái Học, Phường Minh An, Hội An', null, null, null, null, null, null, 45, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0019', 'Anantara Hội An Resort', 'Khu nghỉ dưỡng bên sông Thu Bồn, gần phố cổ.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Đường Phạm Hồng Thái, Hội An', 15.8771, 108.3357, 'WIKIDATA', null, null, null, null, date '2026-12-25'), -- Q111402914
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0020', 'Victoria Hội An Beach Resort & Spa', 'Khu nghỉ dưỡng ven biển Cửa Đại.', 'HOI_AN', 'DA_NANG', 'HOI_AN', 'Bãi biển Cửa Đại, Hội An', null, null, null, null, null, null, null, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 'Bãi biển Mỹ Khê', 'Bãi biển dài cát trắng ngay trung tâm Đà Nẵng, thích hợp tắm biển và lướt sóng.', 'DA_NANG', 'DA_NANG', null, 'Quận Sơn Trà, Đà Nẵng', 16.070278, 108.246389, 'WIKIDATA', 0, 0, null, 180, date '2026-12-25'), -- Q10796763
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 'Bãi biển Non Nước', 'Bãi biển yên tĩnh dưới chân Ngũ Hành Sơn.', 'DA_NANG', 'DA_NANG', null, 'Quận Ngũ Hành Sơn, Đà Nẵng', null, null, null, 0, 0, null, 180, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0103', 'Bán đảo Sơn Trà', 'Bán đảo rừng nguyên sinh phía đông bắc thành phố, nơi sinh sống của loài voọc chà vá chân nâu.', 'DA_NANG', 'DA_NANG', null, 'Quận Sơn Trà, Đà Nẵng', null, null, null, null, null, null, 240, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104', 'Chùa Linh Ứng Sơn Trà', 'Ngôi chùa trên bán đảo Sơn Trà với tượng Phật Bà Quan Âm cao nhìn ra biển.', 'DA_NANG', 'DA_NANG', null, 'Bán đảo Sơn Trà, Đà Nẵng', 16.099, 108.277, 'WIKIDATA', null, null, null, 60, date '2026-12-25'), -- Q18277260
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 'Ngũ Hành Sơn', 'Cụm năm ngọn núi đá vôi và đá cẩm thạch với hang động, chùa chiền và làng đá mỹ nghệ Non Nước.', 'DA_NANG', 'DA_NANG', null, 'Quận Ngũ Hành Sơn, Đà Nẵng', null, null, null, 40000, 40000, null, 150, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 'Cầu Rồng', 'Cây cầu hình rồng bắc qua sông Hàn, phun lửa và phun nước vào tối cuối tuần.', 'DA_NANG', 'DA_NANG', null, 'Sông Hàn, Đà Nẵng', 16.061111, 108.226667, 'WIKIDATA', 0, 0, null, 30, date '2026-12-25'), -- Q5305270
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 'Bảo tàng Điêu khắc Chăm', 'Bảo tàng lưu giữ bộ sưu tập điêu khắc Chăm Pa lớn nhất Việt Nam.', 'DA_NANG', 'DA_NANG', null, 'Số 2 Đường 2 Tháng 9, Quận Hải Châu, Đà Nẵng', 16.059894, 108.222641, 'WIKIDATA', 60000, 60000, null, 90, date '2026-12-25'), -- Q6940790
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0108', 'Sun World Bà Nà Hills', 'Khu du lịch trên núi Bà Nà với cáp treo, Cầu Vàng và làng Pháp.', 'DA_NANG', 'DA_NANG', null, 'Xã Hoà Ninh, Huyện Hoà Vang, Đà Nẵng', null, null, null, null, null, null, 480, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0109', 'Sun World Asia Park', 'Công viên giải trí với vòng quay Mặt Trời và các khu trò chơi.', 'DA_NANG', 'DA_NANG', null, 'Quận Hải Châu, Đà Nẵng', null, null, null, null, null, null, 180, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0110', 'Công viên suối khoáng nóng Núi Thần Tài', 'Khu nghỉ dưỡng với suối khoáng nóng, tắm bùn và công viên nước.', 'DA_NANG', 'DA_NANG', null, 'Xã Hoà Phú, Huyện Hoà Vang, Đà Nẵng', null, null, null, null, null, null, 300, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 'Chợ Hàn', 'Chợ lâu đời ở trung tâm thành phố, bán đặc sản, vải vóc và đồ lưu niệm.', 'DA_NANG', 'DA_NANG', null, 'Đường Trần Phú, Quận Hải Châu, Đà Nẵng', null, null, null, null, null, null, 60, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0112', 'Nhà thờ Chính toà Đà Nẵng', 'Nhà thờ màu hồng xây thời Pháp, còn gọi là Nhà thờ Con Gà vì có tượng gà trên đỉnh tháp.', 'DA_NANG', 'DA_NANG', null, 'Đường Trần Phú, Quận Hải Châu, Đà Nẵng', 16.066685, 108.22315, 'WIKIDATA', null, null, null, 30, date '2026-12-25'), -- Q10800905
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113', 'Đèo Hải Vân', 'Con đèo ven biển hiểm trở, nổi tiếng với cảnh núi và biển.', 'DA_NANG', 'DA_NANG', null, 'Ranh giới Đà Nẵng và Thừa Thiên Huế', 16.1875, 108.130833, 'WIKIDATA', null, null, null, 120, date '2026-12-25'), -- Q1477078
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0114', 'Mì Quảng Bà Mua', 'Quán mì Quảng nổi tiếng ở Đà Nẵng.', 'DA_NANG', 'DA_NANG', null, 'Đường Trần Bình Trọng, Quận Hải Châu, Đà Nẵng', null, null, null, null, null, null, 30, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0115', 'Bánh tráng cuốn thịt heo Trần', 'Chuỗi nhà hàng đặc sản bánh tráng cuốn thịt heo của Đà Nẵng.', 'DA_NANG', 'DA_NANG', null, 'Quận Hải Châu, Đà Nẵng', null, null, null, null, null, null, 60, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0116', 'Cộng Cà Phê Bạch Đằng', 'Quán cà phê phong cách bao cấp nhìn ra sông Hàn.', 'DA_NANG', 'DA_NANG', null, 'Đường Bạch Đằng, Quận Hải Châu, Đà Nẵng', null, null, null, null, null, null, 45, date '2026-12-25'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117', 'InterContinental Danang Sun Peninsula Resort', 'Khu nghỉ dưỡng trên sườn bán đảo Sơn Trà, nhìn ra vịnh biển riêng.', 'DA_NANG', 'DA_NANG', null, 'Bán đảo Sơn Trà, Đà Nẵng', 16.120502, 108.306162, 'WIKIDATA', null, null, null, null, date '2026-12-25'), -- Q17068326
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0118', 'Furama Resort Đà Nẵng', 'Khu nghỉ dưỡng ven biển lâu năm của Đà Nẵng.', 'DA_NANG', 'DA_NANG', null, 'Đường Võ Nguyên Giáp, Quận Ngũ Hành Sơn, Đà Nẵng', 16.03947, 108.24981, 'WIKIDATA', null, null, null, null, date '2026-12-25') -- Q111402873
on conflict (id) do update set
  -- Trường đã có nguồn OSM hoặc WIKIDATA (place_field_sources) giữ giá trị đã nạp (ADR-013).
  name = case when places.id in (select place_id from place_field_sources where field = 'NAME')
    then places.name else excluded.name end,
  description = case when places.id in (select place_id from place_field_sources where field = 'DESCRIPTION')
    then places.description else excluded.description end,
  area = excluded.area,
  province_code = excluded.province_code, destination_code = excluded.destination_code,
  address = case when places.id in (select place_id from place_field_sources where field = 'ADDRESS')
    then places.address else excluded.address end,
  latitude = case when places.id in (select place_id from place_field_sources where field = 'COORDINATES')
    then places.latitude else excluded.latitude end,
  longitude = case when places.id in (select place_id from place_field_sources where field = 'COORDINATES')
    then places.longitude else excluded.longitude end,
  coordinates_source = case when places.id in (select place_id from place_field_sources where field = 'COORDINATES')
    then places.coordinates_source else excluded.coordinates_source end,
  ticket_price_min_vnd = excluded.ticket_price_min_vnd, ticket_price_max_vnd = excluded.ticket_price_max_vnd,
  ticket_note = excluded.ticket_note, suggested_duration_minutes = excluded.suggested_duration_minutes,
  data_updated_on = excluded.data_updated_on, updated_at = now();

insert into seed_place_ids (id) values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0003'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0005'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0008'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0009'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0010'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0011'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0013'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0014'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0015'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0016'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0017'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0018'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0019'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0020'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0103'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0108'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0109'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0110'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0112'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0114'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0115'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0116'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0118');

-- Danh mục và giờ mở cửa của Place trong seed được thay toàn bộ theo file này.
-- Giờ mở cửa đã nhận từ OSM (nguồn OPENING_HOURS) được giữ.
delete from place_category_links where place_id in (select id from seed_place_ids);
delete from opening_periods where place_id in (select id from seed_place_ids)
  and place_id not in (select place_id from place_field_sources where field = 'OPENING_HOURS');

insert into place_category_links (place_id, category) values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0003', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0005', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 'BEACH'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 'BEACH'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0008', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0008', 'BEACH'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0009', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0009', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0010', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0011', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 'ENTERTAINMENT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0013', 'ENTERTAINMENT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0013', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0014', 'RESTAURANT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0015', 'RESTAURANT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0016', 'RESTAURANT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0017', 'CAFE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0018', 'CAFE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0019', 'HOTEL'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0020', 'HOTEL'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 'BEACH'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 'BEACH'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0103', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0108', 'ENTERTAINMENT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0108', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0109', 'ENTERTAINMENT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0110', 'ENTERTAINMENT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0112', 'CULTURE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113', 'ATTRACTION'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0114', 'RESTAURANT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0115', 'RESTAURANT'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0116', 'CAFE'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117', 'HOTEL'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0118', 'HOTEL');

insert into opening_periods (place_id, day_of_week, opens, closes, all_day)
select v.place_id::uuid, v.day_of_week, v.opens::time, v.closes::time, v.all_day from (values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 1, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 2, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 3, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 4, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 5, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 6, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 7, '07:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 1, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 2, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 3, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 4, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 5, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 6, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0006', 7, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 1, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 2, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 3, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 4, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 5, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 6, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0007', 7, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 1, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 2, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 3, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 4, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 5, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 6, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0012', 7, '17:00', '22:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 1, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 2, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 3, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 4, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 5, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 6, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 7, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 1, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 2, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 3, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 4, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 5, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 6, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 7, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 1, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 2, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 3, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 4, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 5, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 6, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 7, '07:00', '17:30', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 1, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 2, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 3, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 4, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 5, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 6, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 7, null, null, true),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 1, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 2, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 3, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 4, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 5, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 6, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 7, '07:30', '17:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 1, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 2, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 3, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 4, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 5, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 6, '06:00', '19:00', false),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 7, '06:00', '19:00', false)) as v (place_id, day_of_week, opens, closes, all_day)
where v.place_id::uuid not in (select place_id from place_field_sources where field = 'OPENING_HOURS');

drop table seed_place_ids;

-- Liên kết seed với OSM và Wikidata (bảng "Liên kết seed" của place-ingest 03-design.md, đã duyệt
-- 2026-12-26). Seed có ref OSM được gộp theo luật REF thay vì tạo Place trùng (ADR-012).
-- 0015, 0016, 0006, 0007 cố ý không liên kết: chỉ được bảo vệ bằng luật SEED_NAME.
insert into place_provider_refs (place_id, provider, external_id) values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 'OSM', 'node/4601279489'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 'WIKIDATA', 'Q5965459'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 'OSM', 'way/39268284'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 'WIKIDATA', 'Q1091054'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0003', 'OSM', 'way/320722329'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004', 'OSM', 'way/595299310'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004', 'WIKIDATA', 'Q140915999'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0008', 'OSM', 'relation/10354855'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0014', 'OSM', 'node/4279536690'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0017', 'OSM', 'node/4889357333'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0018', 'OSM', 'way/632030501'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0019', 'OSM', 'node/2271214793'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0019', 'WIKIDATA', 'Q111402914'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0020', 'OSM', 'way/514065082'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 'OSM', 'relation/19000664'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 'WIKIDATA', 'Q10796763'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0102', 'OSM', 'way/1204900824'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 'OSM', 'relation/8552348'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0105', 'WIKIDATA', 'Q6755207'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 'OSM', 'way/694831926'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 'WIKIDATA', 'Q5305270'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 'OSM', 'way/302872188'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 'WIKIDATA', 'Q6940790'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0108', 'OSM', 'way/359114064'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0111', 'OSM', 'way/204885903'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0112', 'OSM', 'way/404714309'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0112', 'WIKIDATA', 'Q10800905'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113', 'OSM', 'node/1036552571'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113', 'WIKIDATA', 'Q1477078'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0114', 'OSM', 'node/10600872413'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117', 'OSM', 'way/360113559'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0117', 'WIKIDATA', 'Q17068326'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0118', 'OSM', 'way/485212452'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0118', 'WIKIDATA', 'Q111402873'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104', 'WIKIDATA', 'Q18277260')
on conflict do nothing;

-- Ảnh CC (ADR-005). Agent đã mở trang nguồn của từng ảnh ngày 2026-12-25 để đối chiếu tác giả và
-- giấy phép; project owner rà lại trước release (R-04). Gỡ ảnh: đổi status thành 'REMOVED'.
-- Đổi link nguồn thì ảnh về PENDING và được nhập lại (TC-019 b). Seed không xoá dòng ảnh.
insert into place_photos (id, place_id, position, source, source_page_url, thumb_source_url,
                          display_source_url, author, license, license_url, status) values
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0001', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Boat_by_the_water_-_Hoi_An_(16922189291).jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/d/d5/Boat_by_the_water_-_Hoi_An_%2816922189291%29.jpg/500px-Boat_by_the_water_-_Hoi_An_%2816922189291%29.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/d/d5/Boat_by_the_water_-_Hoi_An_%2816922189291%29.jpg/1280px-Boat_by_the_water_-_Hoi_An_%2816922189291%29.jpg',
   'Ryan Milani', 'CC-BY-SA-2.0', 'https://creativecommons.org/licenses/by-sa/2.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0002', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:2024_H%E1%BB%99i_An_-_Japanese_Covered_Bridge_(Ch%C3%B9a_C%E1%BA%A7u)_after_renovation_-_img_11.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/b/b8/2024_H%E1%BB%99i_An_-_Japanese_Covered_Bridge_%28Ch%C3%B9a_C%E1%BA%A7u%29_after_renovation_-_img_11.jpg/500px-2024_H%E1%BB%99i_An_-_Japanese_Covered_Bridge_%28Ch%C3%B9a_C%E1%BA%A7u%29_after_renovation_-_img_11.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/b/b8/2024_H%E1%BB%99i_An_-_Japanese_Covered_Bridge_%28Ch%C3%B9a_C%E1%BA%A7u%29_after_renovation_-_img_11.jpg/1280px-2024_H%E1%BB%99i_An_-_Japanese_Covered_Bridge_%28Ch%C3%B9a_C%E1%BA%A7u%29_after_renovation_-_img_11.jpg',
   'Chainwit.', 'CC-BY-4.0', 'https://creativecommons.org/licenses/by/4.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0003', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0004', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Hoi_An_-_Tan_Ky_Old_House.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/c1/Hoi_An_-_Tan_Ky_Old_House.jpg/500px-Hoi_An_-_Tan_Ky_Old_House.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/c1/Hoi_An_-_Tan_Ky_Old_House.jpg/1280px-Hoi_An_-_Tan_Ky_Old_House.jpg',
   'P. Hughes', 'CC-BY-4.0', 'https://creativecommons.org/licenses/by/4.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0004', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0005', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Sa_Huynh_Museum,_Hoi_An.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/ce/Sa_Huynh_Museum%2C_Hoi_An.jpg/500px-Sa_Huynh_Museum%2C_Hoi_An.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/ce/Sa_Huynh_Museum%2C_Hoi_An.jpg/1280px-Sa_Huynh_Museum%2C_Hoi_An.jpg',
   'librarianidol', 'CC-BY-SA-3.0', 'https://creativecommons.org/licenses/by-sa/3.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0005', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:My_Khe_Beach,_Da_Nang,_Vietnam.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/c0/My_Khe_Beach%2C_Da_Nang%2C_Vietnam.jpg/500px-My_Khe_Beach%2C_Da_Nang%2C_Vietnam.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/c/c0/My_Khe_Beach%2C_Da_Nang%2C_Vietnam.jpg/1280px-My_Khe_Beach%2C_Da_Nang%2C_Vietnam.jpg',
   '. Ray in Manila', 'CC-BY-2.0', 'https://creativecommons.org/licenses/by/2.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0006', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0104', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Son-Tra-Peninsula_Da-Nang_Vietnam_Linh-Ung-Pagoda-01.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/f/fe/Son-Tra-Peninsula_Da-Nang_Vietnam_Linh-Ung-Pagoda-01.jpg/500px-Son-Tra-Peninsula_Da-Nang_Vietnam_Linh-Ung-Pagoda-01.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/f/fe/Son-Tra-Peninsula_Da-Nang_Vietnam_Linh-Ung-Pagoda-01.jpg/1280px-Son-Tra-Peninsula_Da-Nang_Vietnam_Linh-Ung-Pagoda-01.jpg',
   'CEphoto, Uwe Aranas', 'CC-BY-SA-3.0', 'https://creativecommons.org/licenses/by-sa/3.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0007', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:C%E1%BA%A7u_R%E1%BB%93ng.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/4/4a/C%E1%BA%A7u_R%E1%BB%93ng.jpg/500px-C%E1%BA%A7u_R%E1%BB%93ng.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/4/4a/C%E1%BA%A7u_R%E1%BB%93ng.jpg/1280px-C%E1%BA%A7u_R%E1%BB%93ng.jpg',
   'Bùi Thụy Đào Nguyên', 'CC-BY-SA-3.0', 'https://creativecommons.org/licenses/by-sa/3.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0008', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0107', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Le_mus%C3%A9e_Cham_(Da_Nang)_(4395751687).jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/b/be/Le_mus%C3%A9e_Cham_%28Da_Nang%29_%284395751687%29.jpg/500px-Le_mus%C3%A9e_Cham_%28Da_Nang%29_%284395751687%29.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/b/be/Le_mus%C3%A9e_Cham_%28Da_Nang%29_%284395751687%29.jpg/1280px-Le_mus%C3%A9e_Cham_%28Da_Nang%29_%284395751687%29.jpg',
   'Jean-Pierre Dalbéra from Paris, France', 'CC-BY-2.0', 'https://creativecommons.org/licenses/by/2.0/', 'PENDING'),
  ('3f6c1a52-0d1e-4c52-9a51-6b1d2e7b0009', '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0113', 0, 'WIKIMEDIA_COMMONS',
   'https://commons.wikimedia.org/wiki/File:Hai_Van_Pass.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/7/7f/Hai_Van_Pass.jpg/500px-Hai_Van_Pass.jpg',
   'https://upload.wikimedia.org/wikipedia/commons/thumb/7/7f/Hai_Van_Pass.jpg/1280px-Hai_Van_Pass.jpg',
   'Andre Hospers', 'CC-BY-4.0', 'https://creativecommons.org/licenses/by/4.0/', 'PENDING')
on conflict (id) do update set
  place_id = excluded.place_id, position = excluded.position, source = excluded.source,
  source_page_url = excluded.source_page_url, author = excluded.author,
  license = excluded.license, license_url = excluded.license_url,
  status = case
    when excluded.status = 'REMOVED' then 'REMOVED'
    when (place_photos.status = 'REMOVED'
      or place_photos.thumb_source_url <> excluded.thumb_source_url
      or place_photos.display_source_url <> excluded.display_source_url) then 'PENDING'
    else place_photos.status end,
  attempts = case
    when excluded.status <> 'REMOVED' and (place_photos.status = 'REMOVED'
      or place_photos.thumb_source_url <> excluded.thumb_source_url
      or place_photos.display_source_url <> excluded.display_source_url) then 0
    else place_photos.attempts end,
  updated_at = case
    when excluded.status <> 'REMOVED' and (place_photos.status = 'REMOVED'
      or place_photos.thumb_source_url <> excluded.thumb_source_url
      or place_photos.display_source_url <> excluded.display_source_url) then now()
    else place_photos.updated_at end,
  thumb_source_url = excluded.thumb_source_url,
  display_source_url = excluded.display_source_url;
