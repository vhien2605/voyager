-- trip-core (03-design.md, ADR-027): Trip, điểm đến, thành viên, lời mời, lịch trình, phiên bản và
-- cache tuyến đường. Mọi bảng con xoá theo Trip.

create table trips (
  id uuid primary key,
  name text not null check (char_length(name) between 1 and 120),
  description text check (char_length(description) <= 2000),
  start_date date,
  end_date date,
  travelers int not null default 1 check (travelers between 1 and 50),
  budget_vnd bigint check (budget_vnd between 0 and 100000000000),
  goals text[] not null default '{}'
    check (goals <@ array['RELAXATION','FOOD','ADVENTURE','CULTURE','NATURE','SHOPPING','FAMILY','PHOTOGRAPHY']),
  goal_note text check (char_length(goal_note) <= 500),
  status text not null
    check (status in ('DRAFT','PLANNING','CONFIRMED','IN_PROGRESS','COMPLETED','CANCELLED')),
  revision bigint not null default 1,
  created_by uuid not null,
  created_at timestamptz not null,
  updated_at timestamptz not null,
  check ((start_date is null) = (end_date is null)),
  check (start_date is null or (end_date >= start_date and end_date - start_date <= 29))
);
create index trips_status_start on trips (status, start_date);
create index trips_status_end on trips (status, end_date);

create table trip_destinations (
  trip_id uuid not null references trips (id) on delete cascade,
  position int not null check (position between 0 and 19),
  kind text not null check (kind in ('PROVINCE','DESTINATION')),
  code text not null,
  name text not null,
  primary key (trip_id, position),
  unique (trip_id, kind, code)
);

create table trip_members (
  trip_id uuid not null references trips (id) on delete cascade,
  user_id uuid not null,
  role text not null check (role in ('OWNER','EDITOR','VIEWER')),
  joined_at timestamptz not null,
  primary key (trip_id, user_id)
);
create unique index trip_members_one_owner on trip_members (trip_id) where role = 'OWNER';
create index trip_members_user on trip_members (user_id);

create table trip_invitations (
  id uuid primary key,
  trip_id uuid not null references trips (id) on delete cascade,
  user_id uuid not null,
  role text not null check (role in ('EDITOR','VIEWER')),
  status text not null check (status in ('PENDING','ACCEPTED','DECLINED','CANCELLED')),
  invited_by uuid not null,
  created_at timestamptz not null,
  responded_at timestamptz
);
create unique index trip_invitations_one_pending on trip_invitations (trip_id, user_id)
  where status = 'PENDING';
create index trip_invitations_user on trip_invitations (user_id, status);

create table itinerary_activities (
  id uuid primary key,
  trip_id uuid not null references trips (id) on delete cascade,
  day_index int check (day_index between 1 and 30),
  position int not null check (position >= 0),
  kind text not null check (kind in ('PLACE','CUSTOM')),
  title text,
  place_id uuid,
  start_time time,
  end_time time,
  note text check (char_length(note) <= 500),
  place_name text,
  place_categories text[],
  place_lat double precision,
  place_lng double precision,
  place_opening jsonb,
  place_duration_min int,
  place_photo jsonb,
  place_missing boolean not null default false,
  place_refreshed_at timestamptz,
  -- Unscheduled có day_index null; cột sinh cho phép một unique chung cho mọi nhóm.
  day_key int generated always as (coalesce(day_index, 0)) stored,
  check (kind <> 'PLACE' or (place_id is not null and place_name is not null)),
  check (kind <> 'CUSTOM' or (place_id is null and char_length(title) between 1 and 120)),
  check ((start_time is null) = (end_time is null)),
  check (start_time is null or end_time > start_time),
  check (day_index is not null or start_time is null),
  constraint itinerary_activities_slot unique (trip_id, day_key, position)
    deferrable initially deferred
);
create index itinerary_activities_trip on itinerary_activities (trip_id);
create index itinerary_activities_place on itinerary_activities (place_id);
create index itinerary_activities_refreshed on itinerary_activities (place_refreshed_at);

create table itinerary_versions (
  trip_id uuid not null references trips (id) on delete cascade,
  number int not null,
  kind text not null check (kind in ('MANUAL','BEFORE_RESTORE')),
  note text check (char_length(note) <= 200),
  created_by uuid not null,
  created_at timestamptz not null,
  activity_count int not null,
  snapshot jsonb not null,
  primary key (trip_id, number)
);

create table route_cache (
  from_lat numeric(8,5) not null,
  from_lng numeric(8,5) not null,
  to_lat numeric(8,5) not null,
  to_lng numeric(8,5) not null,
  duration_s int not null,
  distance_m int not null,
  geometry text not null,
  fetched_at timestamptz not null,
  primary key (from_lat, from_lng, to_lat, to_lng)
);
