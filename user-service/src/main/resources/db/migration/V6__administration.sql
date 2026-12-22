-- Bản sao từ Keycloak, chỉ để tìm và lọc (ADR-004).
alter table users
  add column role_level varchar(20) not null default 'USER',
  add column locked     boolean     not null default false;

create table audit_entries (
  entry_id    uuid        primary key,
  actor_id    uuid        not null,
  target_id   uuid,
  action      varchar(20) not null,
  role        varchar(20),
  result      varchar(10) not null,
  occurred_at timestamptz not null
);
