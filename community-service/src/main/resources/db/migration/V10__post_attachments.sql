create table post_attachments (
  id                    uuid         primary key,
  owner_id              uuid         not null,
  -- Chưa đăng thì chưa thuộc đâu. File của bình luận có cả hai cột: post_id là bài chứa bình luận,
  -- để xoá bài và nhận kết quả chỉ cần khoá dòng bài. Không có khoá ngoại: code tự xoá file.
  post_id               uuid,
  comment_id            uuid,
  position              int,
  kind                  varchar(5)   not null check (kind in ('IMAGE', 'VIDEO')),
  status                varchar(10)  not null
    check (status in ('UPLOADING', 'PROCESSING', 'READY', 'FAILED')),
  object_key            varchar(100) not null,
  asset_id              uuid,
  width                 int,
  height                int,
  duration_ms           int,
  error_code            varchar(20),
  created_at            timestamptz  not null,
  processing_started_at timestamptz,
  check ((status = 'UPLOADING') = (post_id is null)),
  check ((post_id is null) = (position is null)),
  check (comment_id is null or post_id is not null)
);

-- File của một trang bài, và mọi file phải xoá cùng bài.
create index post_attachments_post on post_attachments (post_id, position) where post_id is not null;

create index post_attachments_comment on post_attachments (comment_id) where comment_id is not null;

-- Job hằng giờ: chỉ các dòng còn dở dang, tìm theo tuổi.
create index post_attachments_unfinished
  on post_attachments (status, created_at)
  where status in ('UPLOADING', 'PROCESSING');
