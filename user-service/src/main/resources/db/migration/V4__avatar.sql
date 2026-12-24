create table user_avatars (
  user_id     uuid        primary key references users (user_id),
  request_seq bigint      not null,
  status      varchar(20) not null,
  asset_id    uuid,
  url512      varchar(500),
  url128      varchar(500),
  error       varchar(100),
  version     bigint      not null default 0
);

create table upload_tickets (
  ticket_id      uuid         primary key,
  user_id        uuid         not null references users (user_id),
  content_type   varchar(30)  not null,
  content_length bigint       not null,
  object_key     varchar(200) not null,
  expires_at     timestamptz  not null,
  confirmed_seq  bigint
);

create table outbox_events (
  event_id     uuid         primary key,
  type         varchar(60)  not null,
  payload      text         not null,
  created_at   timestamptz  not null default now(),
  published_at timestamptz
);

create index outbox_events_unpublished on outbox_events (created_at) where published_at is null;

create table inbox_messages (
  event_id    uuid        primary key,
  received_at timestamptz not null default now()
);
