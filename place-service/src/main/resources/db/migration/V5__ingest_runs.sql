-- place-ingest STORY-002 (ADR-010): Ingest Run là job nền, bảng ingest_runs làm hàng đợi.

create table ingest_runs (
  id uuid primary key,
  province_code text not null references provinces (code),
  status text not null check (status in ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
  stage text not null check (stage in ('DOWNLOAD', 'SCAN', 'MERGE', 'DONE')),
  source_path text,
  source_date date,
  source_md5 text check (source_md5 ~ '^[0-9a-f]{32}$'),
  counters jsonb not null default '{}',
  error text check (length(error) <= 1000),
  requested_at timestamptz not null,
  started_at timestamptz,
  finished_at timestamptz,
  heartbeat_at timestamptz
);

-- Mỗi Province chỉ có một run đang chờ hoặc đang chạy (EC-003): request thứ hai nhận 409.
create unique index ingest_runs_one_active on ingest_runs (province_code)
  where status in ('PENDING', 'RUNNING');

create index ingest_runs_claim on ingest_runs (status, requested_at);

-- Candidate bị bỏ qua lúc SCAN chỉ được đếm, không lưu dòng (03-design.md, Dữ liệu).
create table ingest_candidates (
  run_id uuid not null references ingest_runs (id) on delete cascade,
  osm_ref text not null check (osm_ref ~ '^(node|way|relation)/[1-9][0-9]*$'),
  name text not null check (length(name) between 1 and 200),
  name_key text generated always as (fold_text(name)) stored,
  categories text[] not null,
  latitude numeric(9, 6) not null check (latitude between -90 and 90),
  longitude numeric(9, 6) not null check (longitude between -180 and 180),
  address text check (length(address) <= 300),
  opening_hours_raw text,
  website text check (length(website) <= 500),
  wikidata text check (wikidata ~ '^Q[1-9][0-9]{0,11}$'),
  destination_code text references destinations (code),
  outcome text check (outcome in ('CREATED', 'MERGED', 'AMBIGUOUS', 'SKIPPED', 'FAILED')),
  reason text,
  place_id uuid,
  matches uuid[] not null default '{}',
  error text check (length(error) <= 1000),
  primary key (run_id, osm_ref)
);

create index ingest_candidates_pending on ingest_candidates (run_id) where outcome is null;
create index ingest_candidates_outcome on ingest_candidates (run_id, outcome);
