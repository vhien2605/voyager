alter table users
  add column bio        varchar(500),
  add column location   varchar(200),
  add column phone      varchar(16),
  add column birth_date date,
  add column version    bigint not null default 0;

create table activity_entries (
  entry_id    uuid        primary key,
  user_id     uuid        not null references users (user_id),
  type        varchar(40) not null,
  occurred_at timestamptz not null
);

create index activity_entries_by_user on activity_entries (user_id, occurred_at desc);
