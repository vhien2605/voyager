create table post_comments (
  id                uuid        primary key,
  -- Không có khoá ngoại tới posts: xoá bài tự xoá bình luận trong cùng giao dịch.
  post_id           uuid        not null,
  -- Trống là bình luận gốc; chỉ có hai cấp.
  root_id           uuid,
  author_id         uuid        not null,
  client_comment_id uuid        not null,
  body              text        not null,
  version           bigint      not null default 1,
  created_at        timestamptz not null,
  edited_at         timestamptz,
  reply_count       int         not null default 0 check (reply_count >= 0),
  like_count        int         not null default 0 check (like_count >= 0),
  love_count        int         not null default 0 check (love_count >= 0),
  haha_count        int         not null default 0 check (haha_count >= 0),
  wow_count         int         not null default 0 check (wow_count >= 0),
  sad_count         int         not null default 0 check (sad_count >= 0),
  angry_count       int         not null default 0 check (angry_count >= 0),
  revision          bigint      not null default 0,
  -- Gửi lại cùng mã không tạo bình luận thứ hai.
  unique (author_id, client_comment_id)
);

-- Bình luận gốc của một bài, mới nhất trước.
create index post_comments_roots on post_comments (post_id, created_at desc, id desc)
  where root_id is null;

-- Câu trả lời của một nhánh, cũ trước.
create index post_comments_replies on post_comments (root_id, created_at, id)
  where root_id is not null;

-- Xoá bài: mọi dòng của bài.
create index post_comments_post on post_comments (post_id);
