-- place-ingest STORY-005: hàng đợi Wikidata Enrichment (ADR-016, FR-011).
create table wikidata_enrichment (
  place_id uuid primary key references places (id) on delete cascade,
  qid text not null check (qid ~ '^Q[1-9][0-9]{0,11}$'),
  status text not null default 'PENDING' check (status in ('PENDING', 'DONE', 'FAILED')),
  attempts integer not null default 0 check (attempts between 0 and 5),
  next_attempt_at timestamptz not null,
  last_error text check (length(last_error) <= 1000),
  updated_at timestamptz not null default now()
);

create index wikidata_enrichment_due on wikidata_enrichment (status, next_attempt_at);
