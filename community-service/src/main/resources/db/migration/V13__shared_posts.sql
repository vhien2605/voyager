-- Tin mang bài chỉ giữ mã bài gốc (ADR-009). Cột rỗng được, không mặc định, không ràng buộc nên không
-- viết lại và không quét bảng messages. Không khoá ngoại: bài bị xoá thì tin vẫn còn.
alter table messages add column shared_post_id uuid;
