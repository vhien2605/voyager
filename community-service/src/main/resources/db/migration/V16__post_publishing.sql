-- Đăng, chia sẻ, sửa bài chờ chỉ mục tìm kiếm (ADR-001, ADR-002). Giá trị mặc định là hằng số nên
-- PostgreSQL không viết lại bảng posts; mọi bài cũ là bài đã hiện.
alter table posts
  add column published     boolean not null default true,
  -- Tăng mỗi lần nội dung cần tìm đổi; chỉ mục từ chối số nhỏ hơn.
  add column index_version bigint  not null default 1;

-- Thêm published để câu đọc bảng tin vẫn chỉ đọc trên chỉ mục.
drop index posts_newest;
create index posts_newest on posts (created_at desc, id desc)
  include (author_id, visibility, broken, published);

create table post_publishings (
  post_id     uuid        primary key references posts (id) on delete cascade,
  kind        varchar(4)  not null check (kind in ('NEW', 'EDIT')),
  state       varchar(7)  not null check (state in ('WAITING', 'FAILED')),
  -- posts.index_version của lượt này; kết quả mang số khác thì bỏ qua.
  version     bigint      not null,
  deadline_at timestamptz not null,
  -- Bản sửa: {"text", "visibility", "attachmentIds", "mentions": [{"number", "userId"}]}.
  draft       jsonb,
  -- Người sẽ được báo là vừa được nhắc, chốt lúc bấm Đăng hoặc Lưu: mảng mã.
  notified    jsonb       not null default '[]',
  failed_at   timestamptz,
  check ((kind = 'EDIT') = (draft is not null)),
  check ((state = 'FAILED') = (failed_at is not null))
);
create index post_publishings_due on post_publishings (deadline_at) where state = 'WAITING';
create index post_publishings_old on post_publishings (failed_at) where state = 'FAILED';

-- File thêm trong bản sửa: đã gắn vào bài để được xử lý, chưa ai khác thấy.
alter table post_attachments add column draft boolean not null default false;

-- Để trả đúng lượt đăng khi bài bị huỷ.
alter table post_sends add column post_id uuid;
