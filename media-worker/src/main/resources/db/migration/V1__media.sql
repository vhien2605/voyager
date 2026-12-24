create table media_assets (
  asset_id    uuid        primary key,
  owner_id    uuid        not null,
  request_seq bigint      not null,
  created_at  timestamptz not null
);

create table media_processing_jobs (
  owner_id    uuid        not null,
  request_seq bigint      not null,
  created_at  timestamptz not null default now(),
  primary key (owner_id, request_seq)
);

create table outbox_events (
  event_id     uuid        primary key,
  type         varchar(60) not null,
  payload      text        not null,
  created_at   timestamptz not null default now(),
  published_at timestamptz
);

create index outbox_events_unpublished on outbox_events (created_at) where published_at is null;

create table inbox_messages (
  event_id    uuid        primary key,
  received_at timestamptz not null default now()
);
