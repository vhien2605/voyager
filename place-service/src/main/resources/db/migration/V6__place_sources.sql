-- place-ingest STORY-004 (ADR-013, ADR-014): Place nạp từ OSM, nguồn theo từng trường.

alter table places
  add column origin text not null default 'SEED' check (origin in ('SEED', 'INGEST')),
  add column website text check (length(website) <= 500 and website ~ '^https?://\S+$'),
  alter column description drop not null,
  alter column address drop not null;

create index places_coords on places (latitude, longitude);
create index places_origin on places (origin);

alter table place_provider_refs drop constraint place_provider_refs_provider_check;
alter table place_provider_refs add constraint place_provider_refs_provider_check
  check (provider in ('GOOGLE', 'OSM', 'WIKIDATA'));

-- Không có dòng nào cho một trường nghĩa là nguồn của trường đó là SEED (ADR-013).
create table place_field_sources (
  place_id uuid not null references places (id) on delete cascade,
  field text not null check (field in
    ('NAME', 'DESCRIPTION', 'ADDRESS', 'COORDINATES', 'OPENING_HOURS', 'WEBSITE', 'CATEGORIES')),
  source text not null check (source in ('OSM', 'WIKIDATA')),
  primary key (place_id, field)
);
