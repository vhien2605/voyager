-- Gom tín hiệu cho bảng tin: tương tác mới nhất của một người, đọc trên chỉ mục.
create index reactions_by_user on reactions (user_id, created_at desc) include (post_id)
  where target_id = post_id;
create index post_comments_by_author on post_comments (author_id, created_at desc) include (post_id);
create index posts_shares_by_author on posts (author_id, created_at desc) include (shared_post_id)
  where shared_post_id is not null;
