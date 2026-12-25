create table posts (
  id             uuid        primary key,
  author_id      uuid        not null,
  client_post_id uuid        not null,
  -- Không giới hạn ở đây: chữ thô dài hơn 5.000 khi có mã nhắc tên; luật ở domain.
  body           text        not null,
  visibility     varchar(7)  not null check (visibility in ('PUBLIC', 'FRIENDS', 'ONLY_ME')),
  -- Không có khoá ngoại: bài gốc bị xoá thì bài chia sẻ vẫn còn.
  shared_post_id uuid,
  comments_open  boolean     not null default true,
  broken         boolean     not null default false,
  version        bigint      not null default 1,
  created_at     timestamptz not null,
  edited_at      timestamptz,
  like_count     int         not null default 0 check (like_count >= 0),
  love_count     int         not null default 0 check (love_count >= 0),
  haha_count     int         not null default 0 check (haha_count >= 0),
  wow_count      int         not null default 0 check (wow_count >= 0),
  sad_count      int         not null default 0 check (sad_count >= 0),
  angry_count    int         not null default 0 check (angry_count >= 0),
  comment_count  int         not null default 0 check (comment_count >= 0),
  share_count    int         not null default 0 check (share_count >= 0),
  revision       bigint      not null default 0,
  -- Gửi lại cùng mã không tạo bài thứ hai.
  unique (author_id, client_post_id)
);

-- Bảng tin bước 1: các bài mới nhất trước một mốc, lọc theo người đăng ngay trên chỉ mục.
create index posts_newest on posts (created_at desc, id desc) include (author_id, visibility, broken);

-- Bảng tin bước 2 và trang cá nhân: bài của từng người.
create index posts_by_author on posts (author_id, created_at desc, id desc);

-- Sổ lượt đăng cho giới hạn 50 bài một ngày; xoá bài không trả lại lượt.
create table post_sends (
  author_id uuid        not null,
  sent_at   timestamptz not null
);
create index post_sends_author on post_sends (author_id, sent_at);
