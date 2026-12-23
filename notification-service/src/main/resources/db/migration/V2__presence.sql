-- Không có dòng nghĩa là đang bật hiện trạng thái online.
create table notification_settings (
  user_id        uuid    primary key,
  online_visible boolean not null
);
