-- Bộ đếm lời gọi Google theo tháng UTC (ADR-006, FR-012). Không lưu gì khác của Google (RULE-08).
create table provider_photo_quota (
  month char(7) primary key check (month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
  calls integer not null default 0 check (calls >= 0)
);
