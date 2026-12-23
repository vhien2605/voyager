-- Sự kiện đọc từ Keycloak được đọc lại nhiều lần; khoá nguồn giữ cho mỗi việc chỉ có một dòng.
alter table activity_entries
  add column source_key varchar(120) unique;
