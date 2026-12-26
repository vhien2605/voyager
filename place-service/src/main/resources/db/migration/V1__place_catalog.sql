-- Danh mục Place của Voyager. Chỉ place-service đọc và ghi các bảng này.

create extension if not exists unaccent;
create extension if not exists pg_trgm;

-- Chép từ user-service V8__user_search.sql: sửa một bên thì sửa cả bên kia (R-A8).
create function fold_text(value text) returns text
  language sql immutable strict parallel safe
  as $$ select lower(public.unaccent('public.unaccent'::regdictionary, normalize(value, NFC))) $$;

create function like_literal(value text) returns text
  language sql immutable strict parallel safe
  as $$ select replace(replace(replace(value, '\', '\\'), '%', '\%'), '_', '\_') $$;

create table places (
  id uuid primary key,
  name text not null check (length(name) between 1 and 200),
  name_key text generated always as (fold_text(name)) stored,
  description text not null check (length(description) between 1 and 2000),
  area text not null constraint places_area_check check (area in ('DA_NANG', 'HOI_AN')),
  address text not null check (length(address) between 1 and 300),
  latitude numeric(9, 6) check (latitude between -90 and 90),
  longitude numeric(9, 6) check (longitude between -180 and 180),
  -- Toạ độ chỉ lấy từ nguồn mở, không bao giờ từ Google (RULE-08).
  coordinates_source text check (coordinates_source in ('OSM', 'WIKIDATA')),
  ticket_price_min_vnd integer check (ticket_price_min_vnd >= 0),
  ticket_price_max_vnd integer,
  ticket_note text check (length(ticket_note) <= 200),
  suggested_duration_minutes integer check (suggested_duration_minutes > 0),
  data_updated_on date not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint places_coordinates_pair_check check ((latitude is null) = (longitude is null)),
  constraint places_coordinates_provenance_check
    check ((latitude is null) = (coordinates_source is null)),
  constraint places_ticket_price_check check (
    (ticket_price_min_vnd is null and ticket_price_max_vnd is null)
    or (ticket_price_min_vnd is not null and ticket_price_max_vnd >= ticket_price_min_vnd))
);

create index places_name_key on places using gin (name_key gin_trgm_ops);
create index places_area on places (area);

create table place_category_links (
  place_id uuid not null references places (id) on delete cascade,
  category text not null constraint place_category_links_category_check check (category in
    ('ATTRACTION', 'RESTAURANT', 'CAFE', 'BEACH', 'CULTURE', 'ENTERTAINMENT', 'HOTEL')),
  primary key (place_id, category)
);

create index place_category_links_category on place_category_links (category);

-- Không có dòng nào nghĩa là chưa có thông tin giờ, không phải đóng cửa.
-- closes < opens là khoảng qua nửa đêm, kéo sang ngày sau.
create table opening_periods (
  place_id uuid not null references places (id) on delete cascade,
  day_of_week smallint not null constraint opening_periods_day_check check (day_of_week between 1 and 7),
  opens time,
  closes time,
  all_day boolean not null default false,
  constraint opening_periods_shape_check check (
    (all_day and opens is null and closes is null)
    or (not all_day and opens is not null and closes is not null and opens <> closes))
);

create index opening_periods_place on opening_periods (place_id, day_of_week);

-- Mã của bên ngoài (Google, sau này Nuitée, Wikidata). Không bao giờ là Place ID (RULE-09).
create table place_provider_refs (
  place_id uuid not null references places (id) on delete cascade,
  provider text not null constraint place_provider_refs_provider_check check (provider in ('GOOGLE')),
  external_id text not null check (length(external_id) between 1 and 300),
  unique (provider, external_id),
  unique (place_id, provider)
);
