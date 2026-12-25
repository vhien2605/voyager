-- File của tin nhắn: không có request_seq mà có attachment_id. Bản cũ không ghi kind nên mặc định AVATAR.
alter table media_assets
  add column kind          varchar(10) not null default 'AVATAR',
  add column attachment_id uuid unique,
  alter column request_seq drop not null,
  add constraint media_assets_kind_fields check (
    case when kind = 'AVATAR' then request_seq is not null else attachment_id is not null end);
