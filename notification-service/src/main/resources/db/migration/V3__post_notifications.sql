-- Sáu loại dòng của bài viết. Id của dòng không đổi nữa; vị trí trong chuông là position.
alter table notifications drop constraint notifications_kind_check;
alter table notifications add constraint notifications_kind_check check (kind in
  ('FRIEND_REQUEST', 'FRIEND_ACCEPTED', 'NEW_FOLLOWERS', 'POST_REACTION', 'COMMENT_REACTION',
   'POST_COMMENT', 'COMMENT_REPLY', 'MENTION', 'CONTENT_REMOVED'));
alter table notifications
  add column position     bigint,
  -- Chỗ để gom; mỗi chỗ một dòng chưa đọc. Trống thì mỗi việc một dòng.
  add column group_key    varchar(60),
  add column post_id      uuid,
  add column comment_id   uuid,
  add column content_kind varchar(10),
  add column content_at   timestamptz;
update notifications
  set position = id, group_key = case when kind = 'NEW_FOLLOWERS' then 'NEW_FOLLOWERS' end;
alter table notifications
  alter column position set default nextval('notifications_id_seq'),
  alter column position set not null;
drop index notifications_one_unread_group;
drop index notifications_by_recipient;
drop index notifications_unread;
create unique index notifications_one_unread_per_group on notifications (recipient_id, group_key)
  where read_at is null;
create index notifications_by_position on notifications (recipient_id, position desc);
create index notifications_unread on notifications (recipient_id, position desc)
  where read_at is null;

-- cause: bình luận sinh ra việc, để xoá bình luận thì rút đúng việc đó; việc khác là uuid rỗng.
alter table notification_actors
  add column cause uuid not null default '00000000-0000-0000-0000-000000000000';
alter table notification_actors
  drop constraint notification_actors_pkey,
  add primary key (notification_id, actor_id, cause);
create index notification_actors_by_cause on notification_actors (cause);

-- Revision mới nhất theo chỗ và người, để event cảm xúc tới muộn không ghi đè.
create table actor_marks (
  place     varchar(60) not null,
  actor_id  uuid        not null,
  revision  bigint      not null,
  marked_at timestamptz not null,
  primary key (place, actor_id)
);
-- Bình luận đã xoá, phòng khi event tạo tới sau event xoá.
create table deleted_causes (
  cause      uuid        primary key,
  deleted_at timestamptz not null
);
