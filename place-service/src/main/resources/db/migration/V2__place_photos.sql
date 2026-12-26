-- Ảnh CC của Place (ADR-005). Seed khai báo nguồn và ghi công; PhotoImportJob tải hai cỡ ảnh về
-- bucket voyager-places rồi đặt STORED. API chỉ trả ảnh STORED (RULE-05).

create table place_photos (
  id uuid primary key,
  place_id uuid not null references places (id) on delete cascade,
  position integer not null check (position >= 0),
  source text not null constraint place_photos_source_check
    check (source in ('WIKIMEDIA_COMMONS', 'FLICKR')),
  source_page_url text not null check (length(source_page_url) > 0),
  thumb_source_url text not null check (length(thumb_source_url) > 0),
  display_source_url text not null check (length(display_source_url) > 0),
  author text not null check (length(author) between 1 and 200),
  -- Chỉ giấy phép cho phép dùng thương mại và sửa đổi: không NC, không ND (US-005 tiêu chí 3).
  license text not null constraint place_photos_license_check check (license in (
    'CC0-1.0', 'CC-BY-2.0', 'CC-BY-3.0', 'CC-BY-4.0', 'CC-BY-SA-2.0', 'CC-BY-SA-3.0', 'CC-BY-SA-4.0')),
  license_url text not null check (length(license_url) > 0),
  status text not null default 'PENDING' constraint place_photos_status_check
    check (status in ('PENDING', 'STORED', 'FAILED', 'REMOVED')),
  thumb_key text,
  display_key text,
  attempts integer not null default 0 check (attempts >= 0),
  last_error text check (length(last_error) <= 500),
  updated_at timestamptz not null default now(),
  constraint place_photos_stored_keys_check
    check (status <> 'STORED' or (thumb_key is not null and display_key is not null)),
  unique (place_id, position)
);

-- Job tìm ảnh cần xử lý theo trạng thái, cũ nhất trước.
create index place_photos_work on place_photos (status, updated_at);
