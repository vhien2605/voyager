-- Kết quả phải về đúng service đã xin; để trống là community-service, bản trước vẫn ghi được.
alter table outbox_events add column requester varchar(30);
