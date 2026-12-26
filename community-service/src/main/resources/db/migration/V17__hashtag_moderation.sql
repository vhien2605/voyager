-- Gỡ hashtag khỏi thịnh hành và gợi ý (FR-017): một dòng trạng thái mỗi thẻ, nhật ký chỉ thêm.
create table hashtag_moderations (
  tag    text    primary key,
  hidden boolean not null
);
create index hashtag_moderations_hidden on hashtag_moderations (tag) where hidden;

create table hashtag_decisions (
  id           uuid        primary key,
  tag          text        not null,
  moderator_id uuid        not null,
  hidden       boolean     not null,
  decided_at   timestamptz not null
);

-- Đếm số người theo trang thẻ, xếp theo byte (collate "C").
create index post_hashtags_bytes on post_hashtags (tag collate "C", post_id);

-- Bài chia sẻ của một bài: đếm số người tương tác.
create index posts_shared on posts (shared_post_id) where shared_post_id is not null;
