-- place-coverage ADR-021: ảnh tự soạn cho điểm nổi tiếng không có ảnh qua thẻ OSM hay Wikidata.
-- Ghi lại toàn bộ danh sách mỗi lần file đổi. Bỏ một dòng không xoá ảnh đã lưu (gỡ tay, 09-ship).
-- Giấy phép và tác giả đã kiểm trên Commons ngày 2026-12-26; resolver vẫn kiểm lại khi đọc metadata.
delete from curated_place_photos;

insert into curated_place_photos (osm_ref, file_title, position, note) values
  ('way/504649258', 'Lung Cu flag tower of Ha Giang in 2014 03.jpg', 0, 'Cột cờ Lũng Cú; CC BY-SA 4.0, Vuong Tri Binh'),
  ('node/7962462262', 'Lô Lô Chải 2022 - NKS.jpg', 0, 'Lô Lô Chải; CC BY-SA 4.0, NKSTTSSHNVN'),
  ('node/4948016990', 'Mã Pí Lèng Pass, Vietnam.jpg', 0, 'Đèo Mã Pí Lèng; CC0, Hoach Le Dinh'),
  ('node/7961606192', 'Cho Pho Co Dong Van in 2014.jpg', 0, 'Phố cổ Đồng Văn; CC BY-SA 4.0, Vuong Tri Binh'),
  ('way/853584056', 'Covered market of Dong Van in 2014.jpg', 0, 'Chợ Đồng Văn; CC BY-SA 4.0, Vuong Tri Binh'),
  ('way/855231823', 'Nhà trình tường ở Lũng Cẩm - NKS.jpg', 0, 'Thung lũng Lũng Cẩm; CC BY-SA 4.0, NKSTTSSHNVN'),
  ('node/5388531822', 'Quản Bạ, Vietnam - 1.jpg', 0, 'Cổng Trời Quản Bạ; CC BY-SA 4.0, Benjamin Smith'),
  ('way/466418347', 'Fortress on top of the Hai Van Pass - Hải Vân Quan (2024) - img 17.jpg', 0, 'Hải Vân Quan; CC BY 4.0, Chainwit.');
