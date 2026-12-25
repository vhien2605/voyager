create table reactions (
  -- Bài hoặc bình luận; mỗi người tối đa một cảm xúc ở mỗi chỗ.
  target_id  uuid        not null,
  user_id    uuid        not null,
  -- Bài chứa chỗ đó, để xoá bài thì xoá hết trong một câu.
  post_id    uuid        not null,
  kind       varchar(5)  not null check (kind in ('LIKE', 'LOVE', 'HAHA', 'WOW', 'SAD', 'ANGRY')),
  created_at timestamptz not null,
  primary key (target_id, user_id)
);

-- Danh sách người bày tỏ, mới nhất trước.
create index reactions_newest on reactions (target_id, created_at desc, user_id desc);
create index reactions_post on reactions (post_id);
