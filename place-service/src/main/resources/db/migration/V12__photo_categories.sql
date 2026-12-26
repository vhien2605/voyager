-- place-coverage STORY-006: category Commons cho nhiều ảnh mỗi Place (ADR-024).
create table photo_categories (
  id uuid primary key,
  place_id uuid not null references places (id) on delete cascade,
  source text not null constraint photo_categories_source_check check (source in ('WIKIDATA_P373', 'OSM_TAG')),
  -- Không có tiền tố Category:.
  title text not null check (length(title) between 1 and 240),
  status text not null default 'PENDING' constraint photo_categories_status_check
    check (status in ('PENDING', 'EXPANDED', 'NOT_FOUND', 'FAILED')),
  attempts integer not null default 0 check (attempts between 0 and 5),
  next_attempt_at timestamptz not null,
  files_found integer check (files_found >= 0),
  last_error text check (length(last_error) <= 1000),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint photo_categories_expanded_check check ((status = 'EXPANDED') = (files_found is not null)),
  unique (place_id, title)
);

create index photo_categories_due on photo_categories (status, next_attempt_at);

alter table ingest_candidates add column commons_category text check (length(commons_category) between 1 and 240);
