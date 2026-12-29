-- Ảnh của đánh giá (M20). Dòng có trước đánh giá: xin link xong là có, gửi đánh giá mới được gắn.
create table review_photos (
  id uuid primary key,
  owner_id uuid not null,
  -- Không cascade: xoá đánh giá phải xoá ảnh trước để còn yêu cầu xoá file.
  review_id uuid references reviews (id),
  position smallint,
  status varchar(10) not null check (status in ('UPLOADING', 'PROCESSING', 'READY', 'FAILED')),
  object_key varchar(60) not null,
  asset_id uuid,
  width integer,
  height integer,
  error varchar(20),
  created_at timestamptz not null,
  -- Mốc tính 24 giờ chờ xử lý.
  processing_at timestamptz,
  check ((status = 'UPLOADING') = (review_id is null))
);

create index review_photos_review on review_photos (review_id);
create index review_photos_uploading on review_photos (created_at) where status = 'UPLOADING';
create index review_photos_processing on review_photos (processing_at) where status = 'PROCESSING';
