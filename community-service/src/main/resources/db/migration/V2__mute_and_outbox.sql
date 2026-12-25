alter table conversation_members add column muted boolean not null default false;

-- Dòng bị xoá ngay khi broker xác nhận, nên bảng chỉ giữ phần chưa phát.
create table outbox_events (
  event_id   uuid        primary key,
  type       varchar(60) not null,
  payload    text        not null,
  created_at timestamptz not null
);
create index outbox_events_created on outbox_events (created_at);
