-- place-ingest STORY-001 (ADR-009): Province và Destination là bảng tham chiếu.
-- 34 đơn vị cấp tỉnh theo Quyết định 19/2025/QĐ-TTg. Lát này chỉ Đà Nẵng có ranh giới OSM.

create table provinces (
  code text primary key check (code ~ '^[A-Z][A-Z_]{1,29}$'),
  admin_code char(2) not null unique,
  name text not null check (length(name) between 1 and 100),
  kind text not null check (kind in ('CITY', 'PROVINCE')),
  osm_relation_id bigint check (osm_relation_id > 0)
);

insert into provinces (code, admin_code, name, kind, osm_relation_id) values
  ('HA_NOI', '01', 'Thành phố Hà Nội', 'CITY', null),
  ('CAO_BANG', '04', 'Tỉnh Cao Bằng', 'PROVINCE', null),
  ('TUYEN_QUANG', '08', 'Tỉnh Tuyên Quang', 'PROVINCE', null),
  ('DIEN_BIEN', '11', 'Tỉnh Điện Biên', 'PROVINCE', null),
  ('LAI_CHAU', '12', 'Tỉnh Lai Châu', 'PROVINCE', null),
  ('SON_LA', '14', 'Tỉnh Sơn La', 'PROVINCE', null),
  ('LAO_CAI', '15', 'Tỉnh Lào Cai', 'PROVINCE', null),
  ('THAI_NGUYEN', '19', 'Tỉnh Thái Nguyên', 'PROVINCE', null),
  ('LANG_SON', '20', 'Tỉnh Lạng Sơn', 'PROVINCE', null),
  ('QUANG_NINH', '22', 'Tỉnh Quảng Ninh', 'PROVINCE', null),
  ('BAC_NINH', '24', 'Tỉnh Bắc Ninh', 'PROVINCE', null),
  ('PHU_THO', '25', 'Tỉnh Phú Thọ', 'PROVINCE', null),
  ('HAI_PHONG', '31', 'Thành phố Hải Phòng', 'CITY', null),
  ('HUNG_YEN', '33', 'Tỉnh Hưng Yên', 'PROVINCE', null),
  ('NINH_BINH', '37', 'Tỉnh Ninh Bình', 'PROVINCE', null),
  ('THANH_HOA', '38', 'Tỉnh Thanh Hóa', 'PROVINCE', null),
  ('NGHE_AN', '40', 'Tỉnh Nghệ An', 'PROVINCE', null),
  ('HA_TINH', '42', 'Tỉnh Hà Tĩnh', 'PROVINCE', null),
  ('QUANG_TRI', '44', 'Tỉnh Quảng Trị', 'PROVINCE', null),
  ('HUE', '46', 'Thành phố Huế', 'CITY', null),
  ('DA_NANG', '48', 'Thành phố Đà Nẵng', 'CITY', 1891418),
  ('QUANG_NGAI', '51', 'Tỉnh Quảng Ngãi', 'PROVINCE', null),
  ('GIA_LAI', '52', 'Tỉnh Gia Lai', 'PROVINCE', null),
  ('KHANH_HOA', '56', 'Tỉnh Khánh Hòa', 'PROVINCE', null),
  ('DAK_LAK', '66', 'Tỉnh Đắk Lắk', 'PROVINCE', null),
  ('LAM_DONG', '68', 'Tỉnh Lâm Đồng', 'PROVINCE', null),
  ('DONG_NAI', '75', 'Tỉnh Đồng Nai', 'PROVINCE', null),
  ('HO_CHI_MINH', '79', 'Thành phố Hồ Chí Minh', 'CITY', null),
  ('TAY_NINH', '80', 'Tỉnh Tây Ninh', 'PROVINCE', null),
  ('DONG_THAP', '82', 'Tỉnh Đồng Tháp', 'PROVINCE', null),
  ('VINH_LONG', '86', 'Tỉnh Vĩnh Long', 'PROVINCE', null),
  ('AN_GIANG', '91', 'Tỉnh An Giang', 'PROVINCE', null),
  ('CAN_THO', '92', 'Thành phố Cần Thơ', 'CITY', null),
  ('CA_MAU', '96', 'Tỉnh Cà Mau', 'PROVINCE', null);

create table destinations (
  code text primary key check (code ~ '^[A-Z][A-Z_]{1,29}$'),
  province_code text not null references provinces (code),
  name text not null check (length(name) between 1 and 100),
  osm_relation_ids bigint[] not null,
  unique (code, province_code)
);

-- Phường Hội An, Hội An Đông, Hội An Tây (sau sáp nhập 2025).
insert into destinations (code, province_code, name, osm_relation_ids) values
  ('HOI_AN', 'DA_NANG', 'Hội An', '{19337535,19337534,19337533}');

alter table places
  add column province_code text references provinces (code),
  add column destination_code text,
  add constraint places_destination_province
    foreign key (destination_code, province_code) references destinations (code, province_code);

-- Mở rộng trước, thu hẹp sau: cột area cũ thành tuỳ chọn và không còn được đọc. Người ghi cũ chỉ
-- đặt area (seed bản trước, dữ liệu test) vẫn có vùng đúng nhờ trigger này.
create function places_region_from_legacy_area() returns trigger language plpgsql as $$
begin
  if new.province_code is null and new.area is not null then
    new.province_code := 'DA_NANG';
    if new.area = 'HOI_AN' then
      new.destination_code := 'HOI_AN';
    end if;
  end if;
  return new;
end $$;

create trigger places_region_from_legacy_area
  before insert or update on places
  for each row execute function places_region_from_legacy_area();

update places
set province_code = 'DA_NANG',
    destination_code = case when area = 'HOI_AN' then 'HOI_AN' end;

alter table places
  alter column province_code set not null,
  alter column area drop not null;

create index places_province on places (province_code);
create index places_destination on places (destination_code);
