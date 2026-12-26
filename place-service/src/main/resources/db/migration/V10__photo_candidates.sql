-- place-coverage STORY-002/003/004: hàng đợi Photo Candidate (ADR-019…ADR-021).
-- Tên file Commons gắn với Place; CommonsPhotoResolver đọc metadata rồi chèn place_photos PENDING.
create table photo_candidates (
  id uuid primary key,
  place_id uuid not null references places (id) on delete cascade,
  -- COMMONS_CATEGORY có sẵn để V12 không phải sửa CHECK.
  source text not null constraint photo_candidates_source_check
    check (source in ('CURATED', 'WIKIDATA_P18', 'OSM_TAG', 'COMMONS_CATEGORY')),
  file_title text not null check (length(file_title) between 1 and 240),
  position_hint integer check (position_hint between 0 and 2),
  status text not null default 'PENDING' constraint photo_candidates_status_check
    check (status in ('PENDING', 'RESOLVED', 'REJECTED', 'FAILED')),
  -- REJECTED: một trong 7 lý do; PENDING/FAILED: lỗi gần nhất, bắt đầu bằng ERROR hoặc RATE_LIMITED.
  reason text check (length(reason) <= 1000),
  attempts integer not null default 0 check (attempts between 0 and 5),
  next_attempt_at timestamptz not null,
  photo_id uuid references place_photos (id) on delete cascade,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint photo_candidates_resolved_check check ((status = 'RESOLVED') = (photo_id is not null)),
  constraint photo_candidates_rejected_reason_check check (status <> 'REJECTED' or reason in (
    'LICENSE', 'NO_AUTHOR', 'NOT_FOUND', 'UNSUPPORTED_MEDIA', 'HOST', 'DUPLICATE', 'LIMIT')),
  unique (place_id, file_title)
);

create index photo_candidates_due on photo_candidates (status, next_attempt_at);

-- Nguồn A: tên file từ thẻ OSM của candidate (ADR-020).
alter table ingest_candidates add column commons_file text check (length(commons_file) between 1 and 240);

-- Nguồn D: ảnh tự soạn; R__curated_place_photos.sql ghi lại toàn bộ danh sách (ADR-021).
create table curated_place_photos (
  osm_ref text not null check (osm_ref ~ '^(node|way|relation)/[1-9][0-9]*$'),
  file_title text not null check (length(file_title) between 1 and 240),
  position integer not null check (position between 0 and 2),
  note text,
  primary key (osm_ref, file_title)
);

-- Enrichment chạy lại một lần để Place đã DONE lấy P18 (ADR-020).
update wikidata_enrichment
   set status = 'PENDING', attempts = 0, next_attempt_at = now(), updated_at = now()
 where status = 'DONE';
