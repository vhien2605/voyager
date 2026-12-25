-- Thẻ của từng bài, đã bỏ hoa thường và dấu; created_at là giờ đăng của bài.
create table post_hashtags (
  tag        text        not null,
  post_id    uuid        not null,
  created_at timestamptz not null,
  primary key (tag, post_id)
);
-- Trang hashtag đọc mới nhất trước; chỉ mục thứ hai để xoá theo bài.
create index post_hashtags_newest on post_hashtags (tag, created_at desc, post_id desc);
create index post_hashtags_post on post_hashtags (post_id);

-- Người ứng với @[number]. source_id là bài hoặc bình luận, post_id là bài chứa nó.
create table mentions (
  source_id uuid not null,
  number    int  not null,
  user_id   uuid not null,
  post_id   uuid not null,
  primary key (source_id, number),
  unique (source_id, user_id)
);
create index mentions_post on mentions (post_id);
