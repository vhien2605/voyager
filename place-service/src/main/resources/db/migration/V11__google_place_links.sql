-- place-coverage STORY-005: hàng đợi Google Link (ADR-022). Chỉ chạy khi có GOOGLE_PLACES_API_KEY.
create table google_place_links (
  place_id uuid primary key references places (id) on delete cascade,
  status text not null default 'PENDING' constraint google_place_links_status_check
    check (status in ('PENDING', 'LINKED', 'NO_MATCH', 'AMBIGUOUS', 'CONFLICT', 'FAILED')),
  attempts integer not null default 0 check (attempts between 0 and 5),
  next_attempt_at timestamptz not null default now(),
  google_place_id text check (length(google_place_id) between 1 and 300),
  last_error text check (length(last_error) <= 1000),
  updated_at timestamptz not null default now(),
  constraint google_place_links_linked_check check ((status = 'LINKED') = (google_place_id is not null))
);

create index google_place_links_due on google_place_links (status, next_attempt_at);

-- Place đã nạp từ OSM mà chưa có mã Google (FR-008).
insert into google_place_links (place_id)
select distinct r.place_id from place_provider_refs r
 where r.provider = 'OSM'
   and not exists (select 1 from place_provider_refs g where g.place_id = r.place_id and g.provider = 'GOOGLE');
