-- Một dòng cho mỗi cặp, nên hai lời mời chéo không thể cùng tồn tại.
create table friendships (
  user_low     uuid        not null references users (user_id),
  user_high    uuid        not null references users (user_id),
  status       varchar(10) not null check (status in ('PENDING', 'ACCEPTED')),
  requested_by uuid        not null,
  request_id   uuid        not null,
  created_at   timestamptz not null,
  accepted_at  timestamptz,
  primary key (user_low, user_high),
  check (user_low < user_high),
  check (requested_by in (user_low, user_high)),
  check ((status = 'ACCEPTED') = (accepted_at is not null))
);
create index friendships_by_high on friendships (user_high);

-- Đếm lời mời trong 24 giờ; lời mời đã huỷ vẫn tính nên không đếm từ bảng trên được.
create table friend_request_log (
  sender_id uuid        not null references users (user_id),
  sent_at   timestamptz not null
);
create index friend_request_log_by_sender on friend_request_log (sender_id, sent_at desc);

create table user_follows (
  follower_id uuid        not null references users (user_id),
  followee_id uuid        not null references users (user_id),
  created_at  timestamptz not null,
  primary key (follower_id, followee_id),
  check (follower_id <> followee_id)
);
create index user_follows_by_followee on user_follows (followee_id, created_at desc);
