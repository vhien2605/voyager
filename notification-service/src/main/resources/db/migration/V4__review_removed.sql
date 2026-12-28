-- Dòng báo đánh giá bị gỡ: thêm một loại dòng và tên, mã địa điểm; dòng cũ giữ nguyên.
alter table notifications drop constraint notifications_kind_check;
alter table notifications add constraint notifications_kind_check check (kind in
  ('FRIEND_REQUEST', 'FRIEND_ACCEPTED', 'NEW_FOLLOWERS', 'POST_REACTION', 'COMMENT_REACTION',
   'POST_COMMENT', 'COMMENT_REPLY', 'MENTION', 'CONTENT_REMOVED', 'REVIEW_REMOVED'));
alter table notifications
  add column place_id   uuid,
  add column place_name text;
